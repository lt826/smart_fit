package com.smartfit.service.rag;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.entity.KbChunk;
import com.smartfit.entity.KbDocument;
import com.smartfit.entity.Member;
import com.smartfit.entity.QaLog;
import com.smartfit.mapper.KbChunkMapper;
import com.smartfit.mapper.KbDocumentMapper;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.QaLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RAG检索与问答:查询向量化→内存余弦检索top-k→组装增强prompt→调LLM→引用溯源/拒答
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RagService {

    private final KbChunkMapper kbChunkMapper;
    private final KbDocumentMapper kbDocumentMapper;
    private final ZhipuClient zhipuClient;
    private final QaLogMapper qaLogMapper;
    private final MemberMapper memberMapper;
    private final com.smartfit.service.StatsService statsService;

    /** 检索top-k */
    private static final int TOP_K = 5;
    /** 相似度阈值:低于此值不作为依据 */
    private static final double SIM_THRESHOLD = 0.38;
    /** 拒答阈值:最高分低于此值直接拒答 */
    private static final java.util.regex.Pattern STATS_SUBJECT =
            java.util.regex.Pattern.compile("(用户|会员|教练|课程|场地|资源|预约|订单|爽约|核销|知识库|文档|系统|数据库|运营|平台)");
    private static final java.util.regex.Pattern STATS_QUANT =
            java.util.regex.Pattern.compile("(多少|几[个位条单门课块张人]|总数|数量|统计|概览|营收|收入|流水|情况|名录|清单|列表)");
    private static final double REFUSE_THRESHOLD = 0.32;

    /**
     * RAG问答主流程
     * 返回: {answer, citations:[{docTitle,chunkIndex,score,snapshot}], isRefused, hitDetail}
     */
    public Map<String, Object> ask(String question, Long userId) {
        return ask(question, userId, false);
    }

    public Map<String, Object> ask(String question, Long userId, boolean admin) {
        long start = System.currentTimeMillis();

        // 管理员专属:实时运营快照(现查数据库)+数据类问题识别(此类问题豁免知识库拒答)
        Map<String, Object> stats = admin ? statsService.ragSnapshot() : null;
        boolean statsQuestion = admin
                && STATS_SUBJECT.matcher(question).find()
                && STATS_QUANT.matcher(question).find();

        // 1.查询向量化
        float[] queryVec = zhipuClient.embed(question);

        // 2.检索top-k(载入全部chunk算余弦,课设数据量够用)
        List<Map<String, Object>> hits = retrieve(queryVec, TOP_K);

        // 3.判断拒答(管理员的数据类问题由实时快照兜底,不拒答)
        double topScore = hits.isEmpty() ? 0 : (double) hits.get(0).get("score");
        boolean refused = topScore < REFUSE_THRESHOLD && !statsQuestion;

        String answer;
        if (refused) {
            answer = "抱歉，知识库中暂无与您问题相关的依据，为避免提供不准确的信息，我无法回答该问题。建议您咨询场馆前台工作人员。";
        } else {
            // 4.组装增强prompt(管理员附带实时运营数据)
            String context = buildContext(hits);
            String systemPrompt = buildSystemPrompt(context, stats);
            answer = zhipuClient.chat(question, systemPrompt, null);
            // 兜底清理:模型偶发不听指令仍输出引用,一律抹掉(引用由前端面板单独展示)
            answer = answer.replaceAll("\\[来源\\d+\\]\\s*[《【]?[^\\n\\s]{0,30}[》】]?", "");
            answer = answer.replaceAll("\\[来源\\d+\\]", "");
            answer = answer.replaceAll("(?m)^\\s*(来源|参考|引用|出处|参考资料|引用来源)\\s*[:：].{0,45}$", "");
            if (stats != null) {
                // 清理模型误把实时数据块当引用列出的行(弱模型偶发不听指令)
                answer = answer.replaceAll("(?m)^\\s*\\[来源\\d+]\\s*[《【]?实时运营数据[》】]?\\s*$", "");
                answer = answer.replace("【实时运营数据】", "实时运营数据");
            }
        }

        // 5.写问答日志
        long elapsed = System.currentTimeMillis() - start;
        saveQaLog(userId, question, answer, hits, refused, elapsed);

        // 6.组装返回
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("answer", answer);
        result.put("isRefused", refused);
        result.put("citations", buildCitations(hits));
        result.put("hitDetail", buildHitDetail(hits));
        result.put("elapsedMs", elapsed);
        return result;
    }

    /**
     * AI健身计划(VIP):检索训练知识→生成周计划→每条建议附引用
     */
    public Map<String, Object> generatePlan(Long memberId, String goal, int weeklyDays) {
        String query = "健身训练计划 " + goal + " 每周" + weeklyDays + "天";
        float[] queryVec = zhipuClient.embed(query);
        List<Map<String, Object>> hits = retrieve(queryVec, TOP_K);
        String context = buildContext(hits);

        String systemPrompt = """
                你是专业健身教练AI助手。根据以下知识库中的训练知识,为会员制定一周训练计划。

                要求:
                1. 目标: %s,每周可训练%d天
                2. 每天列出: 训练部位/推荐动作/组数次数/注意事项
                3. 每条建议后标注[来源N]引用编号
                4. 如果知识库中没有足够依据给出具体数值,标注"建议咨询教练"
                5. 末尾附免责声明: 本计划由AI生成,仅供参考,不构成医疗建议

                知识库内容:
                %s
                """.formatted(goal, weeklyDays, context);

        String plan = zhipuClient.chat("请为我制定一周训练计划", systemPrompt, null);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("plan", plan);
        result.put("citations", buildCitations(hits));
        result.put("goal", goal);
        result.put("weeklyDays", weeklyDays);
        return result;
    }

    /**
     * 检索测试接口:返回全部召回的得分排序(题目考核点)
     */
    public Map<String, Object> searchTest(String question) {
        float[] queryVec = zhipuClient.embed(question);
        List<Map<String, Object>> hits = retrieve(queryVec, 20); // 测试时取更多

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("question", question);
        result.put("hits", buildHitDetail(hits));
        result.put("totalChunks", kbChunkMapper.selectCount(null));
        result.put("threshold", SIM_THRESHOLD);
        result.put("refuseThreshold", REFUSE_THRESHOLD);
        return result;
    }

    /* ==================== 内部方法 ==================== */

    /** 余弦相似度检索:载入全部chunk,计算相似度,取top-k */
    List<Map<String, Object>> retrieve(float[] queryVec, int topK) {
        List<KbChunk> chunks = kbChunkMapper.selectList(null);
        if (chunks.isEmpty()) return List.of();

        // 预加载文档标题
        Map<Long, String> docTitles = new LinkedHashMap<>();
        kbDocumentMapper.selectList(null).forEach(d -> docTitles.put(d.getId(), d.getTitle()));

        List<Map<String, Object>> scored = new ArrayList<>();
        for (KbChunk chunk : chunks) {
            float[] vec = parseVector(chunk.getVectorData());
            if (vec == null) continue;
            double score = cosineSimilarity(queryVec, vec);
            Map<String, Object> hit = new LinkedHashMap<>();
            hit.put("chunkId", chunk.getId());
            hit.put("documentId", chunk.getDocumentId());
            hit.put("docTitle", docTitles.getOrDefault(chunk.getDocumentId(), "未知文档"));
            hit.put("chunkIndex", chunk.getChunkIndex());
            hit.put("content", chunk.getContent());
            hit.put("score", Math.round(score * 10000) / 10000.0);
            scored.add(hit);
        }

        scored.sort(Comparator.comparingDouble(h -> -((double) h.get("score"))));
        return scored.subList(0, Math.min(topK, scored.size()));
    }

    /** 构建增强prompt的上下文 */
    String buildContext(List<Map<String, Object>> hits) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < hits.size(); i++) {
            Map<String, Object> hit = hits.get(i);
            double score = (double) hit.get("score");
            if (score < SIM_THRESHOLD) continue; // 低于阈值的不用
            sb.append(String.format("[来源%d] 《%s》:\n%s\n\n",
                    i + 1, hit.get("docTitle"), hit.get("content")));
        }
        return sb.toString();
    }

    String buildSystemPrompt(String context) {
        return buildSystemPrompt(context, null);
    }

    String buildSystemPrompt(String context, Map<String, Object> stats) {
        String statsBlock = "";
        String statsRules = "";
        if (stats != null && !stats.isEmpty()) {
            StringBuilder sb = new StringBuilder("\n【实时运营数据】(来自数据库实时查询,仅管理员可见)\n");
            stats.forEach((k, v) -> sb.append("- ").append(k).append(": ").append(v).append("\n"));
            statsBlock = sb.toString();
            statsRules = """
                    5. 涉及用户数/课程数/场地数/预约量等运营数据的问题,只能依据【实时运营数据】回答,数字原样引用并在末尾注明"(实时数据)"
                    6. 【实时运营数据】来自数据库实时查询,不是知识库文档,绝不能以来源/引用形式出现在回答中
                    """;
        }
        return """
                你是智练健身房的智能问答助手。请根据以下知识库内容回答用户问题。

                规则:
                1. 只根据知识库内容回答,不要编造信息
                2. 回答中不要出现任何引用编号(如[来源1])、来源文档名或"来源/参考"字样,引用信息由系统单独展示
                3. 如果知识库内容不足以回答问题,明确说"知识库中暂无相关依据"并建议咨询场馆前台
                4. 回答要简洁专业,使用中文
                %s
                知识库内容:
                %s%s
                """.formatted(statsRules, context, statsBlock);
    }

    /** 组装引用列表(返回给前端展示) */
    List<Map<String, Object>> buildCitations(List<Map<String, Object>> hits) {
        List<Map<String, Object>> citations = new ArrayList<>();
        for (int i = 0; i < hits.size(); i++) {
            Map<String, Object> hit = hits.get(i);
            double score = (double) hit.get("score");
            if (score < SIM_THRESHOLD) continue;
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("index", i + 1);
            c.put("docTitle", hit.get("docTitle"));
            c.put("chunkIndex", hit.get("chunkIndex"));
            c.put("score", score);
            c.put("snapshot", truncate((String) hit.get("content"), 100));
            citations.add(c);
        }
        return citations;
    }

    /** 组装命中详情(检索测试用,含全部召回) */
    List<Map<String, Object>> buildHitDetail(List<Map<String, Object>> hits) {
        List<Map<String, Object>> detail = new ArrayList<>();
        for (Map<String, Object> hit : hits) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("docTitle", hit.get("docTitle"));
            d.put("chunkIndex", hit.get("chunkIndex"));
            d.put("score", hit.get("score"));
            d.put("content", truncate((String) hit.get("content"), 200));
            d.put("passThreshold", (double) hit.get("score") >= SIM_THRESHOLD);
            detail.add(d);
        }
        return detail;
    }

    /** 解析JSON格式的向量 */
    float[] parseVector(String json) {
        if (json == null || !json.startsWith("[")) return null;
        try {
            JSONArray arr = JSON.parseArray(json);
            float[] vec = new float[arr.size()];
            for (int i = 0; i < arr.size(); i++) {
                vec[i] = arr.getFloatValue(i);
            }
            return vec;
        } catch (Exception e) {
            return null;
        }
    }

    /** 余弦相似度 */
    double cosineSimilarity(float[] a, float[] b) {
        if (a.length != b.length) return 0;
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0 || normB == 0) return 0;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    void saveQaLog(Long userId, String question, String answer,
                   List<Map<String, Object>> hits, boolean refused, long elapsed) {
        try {
            QaLog qaLog = new QaLog();
            qaLog.setUserId(userId);
            qaLog.setQuestion(question);
            qaLog.setAnswer(answer);
            qaLog.setCitations(JSON.toJSONString(buildCitations(hits)));
            qaLog.setHitDetail(JSON.toJSONString(buildHitDetail(hits)));
            qaLog.setIsRefused(refused ? 1 : 0);
            qaLogMapper.insert(qaLog);
        } catch (Exception e) {
            log.warn("问答日志写入失败", e);
        }
    }

    String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) + "..." : s;
    }
}
