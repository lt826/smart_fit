package com.smartfit.service.rag;

import com.alibaba.fastjson.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.entity.KbChunk;
import com.smartfit.entity.KbDocument;
import com.smartfit.mapper.KbChunkMapper;
import com.smartfit.mapper.KbDocumentMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 知识库管线:文档上传→文本清洗→切分→向量化→入库
 * 简化方案:向量以JSON存MySQL kb_chunk表,检索时载入内存算余弦(课设数据量几百chunk够用)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbService {

    private final KbDocumentMapper kbDocumentMapper;
    private final KbChunkMapper kbChunkMapper;
    private final ZhipuClient zhipuClient;

    /** 切分参数:目标500字/滑窗切分,相邻块重叠100字 */
    private static final int CHUNK_SIZE = 300;
    private static final int CHUNK_OVERLAP = 60;
    private static final int EMBED_BATCH_SIZE = 32;

    /**
     * 管线入口:创建文档→清洗→切分→向量化→入库(全流程)
     * 不加事务:embedding远程调用耗时长,包在事务里会长期占用DB连接拖垮连接池;
     * 各步骤逐条落库自动提交,中途失败文档标status=4,删除重传即可
     */
    public KbDocument processDocument(String title, String content, String source, String sourceType, Long uploadedBy) {
        // 1.建文档记录
        KbDocument doc = new KbDocument();
        doc.setTitle(title);
        doc.setSource(source);
        doc.setSourceType(sourceType);
        doc.setStatus(0);
        doc.setUploadedBy(uploadedBy);
        kbDocumentMapper.insert(doc);

        try {
            // 2.清洗
            String cleaned = clean(content);
            doc.setStatus(1);
            kbDocumentMapper.updateById(doc);

            // 3.切分
            List<String> chunks = split(cleaned);
            doc.setStatus(2);
            kbDocumentMapper.updateById(doc);

            // 4.逐批向量化+入库
            for (int i = 0; i < chunks.size(); i += EMBED_BATCH_SIZE) {
                List<String> batch = chunks.subList(i, Math.min(i + EMBED_BATCH_SIZE, chunks.size()));
                float[][] vectors = zhipuClient.embedBatch(batch);
                for (int j = 0; j < batch.size(); j++) {
                    KbChunk chunk = new KbChunk();
                    chunk.setDocumentId(doc.getId());
                    chunk.setChunkIndex(i + j);
                    chunk.setContent(batch.get(j));
                    chunk.setTokenCount(batch.get(j).length() / 2); // 粗估
                    chunk.setVectorId(String.valueOf(doc.getId()) + "-" + (i + j));
                    chunk.setEmbeddingModel("embedding-3");
                    // 向量序列化存vector_data TEXT字段(简化方案,不用外部向量库)
                    float[] vec = vectors[j];
                    StringBuilder sb = new StringBuilder("[");
                    for (int k = 0; k < vec.length; k++) {
                        if (k > 0) sb.append(",");
                        sb.append(vec[k]);
                    }
                    sb.append("]");
                    chunk.setVectorData(sb.toString());
                    kbChunkMapper.insert(chunk);
                }
            }

            // 5.完成
            doc.setStatus(3);
            kbDocumentMapper.updateById(doc);
            log.info("知识库文档处理完成: {} → {} chunks", title, chunks.size());
            return doc;
        } catch (Exception e) {
            doc.setStatus(4);
            kbDocumentMapper.updateById(doc);
            log.error("知识库文档处理失败: {}", title, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "文档向量化失败: " + e.getMessage());
        }
    }

    /**
     * 文本清洗:去多余空行/HTML标签/特殊空白
     */
    String clean(String raw) {
        if (raw == null || raw.isBlank()) return "";
        return raw
                .replaceAll("<[^>]+>", "")           // HTML标签
                .replaceAll("\\r\\n", "\n")           // 统一换行
                .replaceAll("\\n{3,}", "\n\n")        // 最多2连续换行
                .replaceAll("[ \\t]+", " ")           // 连续空格
                .replaceAll(" ?\\n ?", "\n")          // 行前后空格
                .trim();
    }

    /**
     * 滑窗切分:目标CHUNK_SIZE字,重叠CHUNK_OVERLAP字
     */
    List<String> split(String text) {
        List<String> chunks = new ArrayList<>();
        if (text.length() <= CHUNK_SIZE) {
            if (!text.isBlank()) chunks.add(text);
            return chunks;
        }
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + CHUNK_SIZE, text.length());
            // 如果不是最后一块,尽量在句号/换行处断
            if (end < text.length()) {
                int lastSentence = Math.max(
                    text.lastIndexOf("。", end),
                    Math.max(text.lastIndexOf("！", end), Math.max(text.lastIndexOf("？", end),
                    text.lastIndexOf("\n", end)))
                );
                if (lastSentence > start + CHUNK_SIZE / 2) {
                    end = lastSentence + 1;
                }
            }
            chunks.add(text.substring(start, end).trim());
            int next = end - CHUNK_OVERLAP;
            // 兜底:尾块长度<=重叠窗口时 next 不再前进,必须放弃重叠直接推进,否则死循环OOM
            if (CHUNK_OVERLAP >= CHUNK_SIZE || next <= start) {
                next = end;
            }
            start = Math.max(next, 0);
        }
        return chunks;
    }

    /** 文档列表 */
    public List<KbDocument> listDocuments() {
        return kbDocumentMapper.selectList(
                new LambdaQueryWrapper<KbDocument>().orderByDesc(KbDocument::getId));
    }

    /** 文档的分块内容(管理员查看用,排除向量大字段,按块序号排序) */
    public List<KbChunk> listChunks(Long documentId) {
        return kbChunkMapper.selectList(new LambdaQueryWrapper<KbChunk>()
                .select(KbChunk::getId, KbChunk::getDocumentId, KbChunk::getChunkIndex,
                        KbChunk::getContent, KbChunk::getTokenCount, KbChunk::getEmbeddingModel)
                .eq(KbChunk::getDocumentId, documentId)
                .orderByAsc(KbChunk::getChunkIndex));
    }

    /** 删除文档及其分块 */
    @Transactional
    public void deleteDocument(Long id) {
        kbChunkMapper.delete(new LambdaQueryWrapper<KbChunk>().eq(KbChunk::getDocumentId, id));
        kbDocumentMapper.deleteById(id);
    }
}
