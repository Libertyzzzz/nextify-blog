package com.nextify.blog.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.common.properties.AIAssistantProperty;
import com.nextify.blog.common.properties.AiGatewayProperties;
import com.nextify.blog.config.LlmRestClientRegistry;
import com.nextify.blog.service.EmbeddingProvider;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.*;

@Service
@Slf4j
public class GeminiEmbeddingProviderImpl implements EmbeddingProvider {

    @Resource
    private LlmRestClientRegistry restClientRegistry;

    @Resource
    private AiGatewayProperties aiGatewayProperties;

    @Resource
    private ObjectMapper objectMapper;

    @Override
    public String getProviderName() {
        return "gemini";
    }

    @Override
    public int getMaxBatchSize() {
        return 100;
    }

    @Override
    public List<List<Float>> embedBatch(List<String> texts, String model, int dimension) {
        if (CollectionUtils.isEmpty(texts)) {
            return Collections.emptyList();
        }

        RestClient geminiRestClient = restClientRegistry.getClient(getProviderName());
        Map<String, AiGatewayProperties.ProviderConfig> providers = aiGatewayProperties.getProviders();
        AiGatewayProperties.ProviderConfig providerConfig = providers.get(getProviderName());
        if(providerConfig == null || !providerConfig.isEnabled() || !StringUtils.hasText(providerConfig.getBaseUrl()))
            throw new BusinessException("Gemini Embedding Api config error");
        // 统一去掉可能自带的 "models/" 前缀，避免 URL 拼成 models/models/xxx
        String cleanModel = StringUtils.hasText(model) ? model.replaceFirst("^models/", "") : "gemini-embedding-001";
        String baseUrl = StringUtils.hasText(providerConfig.getBaseUrl())
            ? providerConfig.getBaseUrl().replaceAll("/+$", "")
            : "https://generativelanguage.googleapis.com";
        String endpoint = baseUrl + "/v1beta/models/" + cleanModel + ":batchEmbedContents";
        Map<String, Object> body = buildRequestBody(texts, cleanModel, dimension);

        try {
            String rawJson = geminiRestClient.post()
                .uri(endpoint)
                .contentType(MediaType.APPLICATION_JSON)
                .header("x-goog-api-key", providerConfig.getApiKey())
                .body(body)
                .retrieve()
                .body(String.class);
            log.debug("The raw json data:{}", rawJson);
            return parseResponse(rawJson, texts.size());

        }catch (RestClientResponseException e) {
            log.error("Gemini Embedding HTTP error: status={}, model={}, body={}",
                e.getStatusCode().value(), cleanModel, e.getResponseBodyAsString());
            throw new BusinessException(e.getStatusCode().value(), "Gemini Embedding 调用失败: " + e.getStatusCode());
        } catch (Exception e) {
            log.error("Gemini Embedding request failed: model={}, error={}", cleanModel, e.getMessage(), e);
            throw new BusinessException(500, "Gemini Embedding 请求异常: " + e.getMessage());
        }

    }

    /**
     * 封装 Gemini batchEmbedContents 请求体
     * 官方格式:
     * {
     *   "requests": [
     *     {
     *       "model": "models/gemini-embedding-001",
     *       "content": { "parts": [{ "text": "..." }] },
     *       "outputDimensionality": 1536
     *     }
     *   ]
     * }
     */
    private Map<String, Object> buildRequestBody(List<String> texts, String cleanModel, int dimension) {
        String fullModelName = "models/" + cleanModel;
        List<Map<String, Object>> requests = new ArrayList<>(texts.size());

        for (String text : texts) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("model", fullModelName);
            item.put("content", Map.of(
                "parts", List.of(Map.of("text", text != null ? text : ""))
            ));
            if (dimension > 0) {
                item.put("outputDimensionality", dimension);
            }
            requests.add(item);
        }

        return Map.of("requests", requests);
    }

    /**
     * 解析 Gemini batchEmbedContents 响应
     * 官方格式:
     * {
     *   "embeddings": [
     *     { "values": [0.0123, -0.0456, ...] }
     *   ]
     * }
     */
    private List<List<Float>> parseResponse(String rawJson, int expectedSize) throws Exception {
        if (!StringUtils.hasText(rawJson)) {
            return Collections.emptyList();
        }

        JsonNode root = objectMapper.readTree(rawJson);
        JsonNode embeddingsNode = root.path("embeddings");
        if (!embeddingsNode.isArray()) {
            log.warn("Gemini Embedding 响应缺少 embeddings 数组: {}", rawJson);
            return Collections.emptyList();
        }

        List<List<Float>> results = new ArrayList<>(embeddingsNode.size());
        for (JsonNode embNode : embeddingsNode) {
            JsonNode valuesNode = embNode.path("values");
            if (!valuesNode.isArray() || valuesNode.isEmpty()) {
                results.add(Collections.emptyList());
                continue;
            }
            List<Float> vector = new ArrayList<>(valuesNode.size());
            for (JsonNode val : valuesNode) {
                vector.add((float) val.asDouble());
            }
            results.add(vector);
        }

        if (results.size() != expectedSize) {
            log.warn("Gemini Embedding 返回数量与输入不一致: expected={}, actual={}", expectedSize, results.size());
        }
        return results;
    }

}
