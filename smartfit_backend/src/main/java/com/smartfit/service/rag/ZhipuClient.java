package com.smartfit.service.rag;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.List;

/**
 * 智谱GLM API客户端:对话(glm-4-flash) + 嵌入(embedding-3)
 */
@Slf4j
@Service
public class ZhipuClient {

    @Value("${zhipu.api-key}")
    private String apiKey;

    @Value("${zhipu.base-url}")
    private String baseUrl;

    @Value("${zhipu.chat-model}")
    private String chatModel;

    @Value("${zhipu.embedding-model}")
    private String embeddingModel;

    private final RestTemplate rest;

    public ZhipuClient(
            @Value("${zhipu.api-key}") String apiKey,
            @Value("${zhipu.base-url}") String baseUrl,
            @Value("${zhipu.chat-model}") String chatModel,
            @Value("${zhipu.embedding-model}") String embeddingModel) {
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.chatModel = chatModel;
        this.embeddingModel = embeddingModel;
        // 必须设超时:默认无限等待,智谱网络抖动挂起会长期占用DB连接(事务内调用时)拖死连接池
        org.springframework.http.client.SimpleClientHttpRequestFactory f =
                new org.springframework.http.client.SimpleClientHttpRequestFactory();
        f.setConnectTimeout(5000);
        f.setReadTimeout(90000);
        this.rest = new RestTemplate(f);
    }

    /**
     * 对话补全
     * systemPrompt 可null; history 为历史对话[{role,content}] 可null
     */
    public String chat(String userMessage, String systemPrompt, List<JSONObject> history) {
        JSONObject body = new JSONObject();
        body.put("model", chatModel);
        body.put("temperature", 0.3);
        body.put("max_tokens", 2048);

        JSONArray messages = new JSONArray();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            JSONObject sys = new JSONObject();
            sys.put("role", "system");
            sys.put("content", systemPrompt);
            messages.add(sys);
        }
        if (history != null) {
            history.forEach(messages::add);
        }
        JSONObject user = new JSONObject();
        user.put("role", "user");
        user.put("content", userMessage);
        messages.add(user);
        body.put("messages", messages);

        JSONObject resp = post("/chat/completions", body);
        return resp.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content");
    }

    /**
     * 文本向量化(单条)
     */
    public float[] embed(String text) {
        float[][] batch = embedBatch(List.of(text));
        return batch[0];
    }

    /**
     * 批量向量化(智谱API单次最多64条)
     */
    public float[][] embedBatch(List<String> texts) {
        JSONObject body = new JSONObject();
        body.put("model", embeddingModel);
        body.put("input", texts);

        JSONObject resp = post("/embeddings", body);
        JSONArray data = resp.getJSONArray("data");
        float[][] result = new float[texts.size()][];
        for (int i = 0; i < data.size(); i++) {
            JSONObject item = data.getJSONObject(i);
            int idx = item.getIntValue("index");
            JSONArray emb = item.getJSONArray("embedding");
            float[] vec = new float[emb.size()];
            for (int j = 0; j < emb.size(); j++) {
                vec[j] = emb.getFloatValue(j);
            }
            result[idx] = vec;
        }
        return result;
    }

    private JSONObject post(String path, JSONObject body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);

        try {
            String resp = rest.postForObject(baseUrl + path, new HttpEntity<>(body.toJSONString(), headers), String.class);
            return JSONObject.parseObject(resp);
        } catch (Exception e) {
            log.error("智谱API调用失败 path={}", path, e);
            throw new RuntimeException("AI服务暂不可用: " + e.getMessage(), e);
        }
    }
}
