package com.nextify.blog.service.impl;

import cn.hutool.core.lang.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.common.properties.AiGatewayProperties;
import com.nextify.blog.config.LlmRestClientRegistry;
import com.nextify.blog.dto.LlmMessage;
import com.nextify.blog.dto.LlmRequest;
import com.nextify.blog.enums.AgentRoleEnum;
import com.nextify.blog.service.LlmProvider;
import com.nextify.blog.vo.LlmResponse;
import com.nextify.blog.vo.UsageVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service(value = "gemini")
@Slf4j
public class GeminiProviderImpl implements LlmProvider {

    private static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com";

    @Resource
    private AiGatewayProperties aiGatewayProperties;
    @Resource
    private LlmRestClientRegistry restClientRegistry;
    @Resource
    private ObjectMapper objectMapper;

    @Override
    public String getProviderName() {
        return "gemini";
    }

    @Override
    public LlmResponse chat(LlmRequest request) {
        AiGatewayProperties.ProviderConfig config = aiGatewayProperties.getProviders() != null
                ? aiGatewayProperties.getProviders().get(getProviderName())
                : null;
        if(config == null || !StringUtils.hasText(config.getApiKey()))
            throw new BusinessException(500, "Gemini API key is not configured ");
        String model = StringUtils.hasText(request.getModel())
                ? request.getModel()
                : (StringUtils.hasText(config.getDefaultModel()) ? config.getDefaultModel() : "gemini-3.5-flash-lite") ;
        String baseUrl = StringUtils.hasText(config.getBaseUrl()) ? config.getBaseUrl().replaceAll("/+$", "") : DEFAULT_BASE_URL;
        String endpoint = baseUrl + "/v1beta/models/" + model + ":generateContent";
        long startTime = System.currentTimeMillis();
        RestClient geminiRestClient = restClientRegistry.getClient(getProviderName());
        Map<String, Object> body = buildRequestBody(request);
        try {
            String rawJson = geminiRestClient.post()
                .uri(endpoint)
                .contentType(MediaType.APPLICATION_JSON)
                .header("x-goog-api-key", config.getApiKey())
                .body(body)
                .retrieve()
                .body(String.class);
            log.debug("The raw json data:{}", rawJson);
            int latencyMs = (int) (System.currentTimeMillis() - startTime);
            return parseResponse(rawJson, model, latencyMs);

        } catch (RestClientResponseException e) {
            log.error("Gemini API HTTP error: status={}, model={}, body={}",
                e.getStatusCode().value(), model, e.getResponseBodyAsString());
            throw new BusinessException(e.getStatusCode().value(), "Gemini API 调用失败: " + e.getStatusCode());
        } catch (Exception e) {
            log.error("Gemini API request failed: model={}, error={}", model, e.getMessage(), e);
            throw new BusinessException(500, "Gemini API 请求异常: " + e.getMessage());
        }

    }

    @Override
    public Flux<String> chatStream(LlmRequest request) {
        return Flux.empty();
    }

    /**
     * 将通用 LlmRequest 转换为 Gemini 原生 generateContent 请求体
     */
    private Map<String, Object> buildRequestBody(LlmRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();

        List<String> systemParts = new ArrayList<>();
        List<Map<String, Object>> contents = new ArrayList<>();

        if (request.getMessages() != null) {
            for (LlmMessage msg : request.getMessages()) {
                if (msg == null || !StringUtils.hasText(msg.getContent())) {
                    continue;
                }
                if (AgentRoleEnum.SYSTEM.getValue().equalsIgnoreCase(msg.getRole())) {
                    systemParts.add(msg.getContent());
                    continue;
                }

                // Gemini 只接受 "user" 和 "model"
                String geminiRole = AgentRoleEnum.ASSISTANT.getValue().equalsIgnoreCase(msg.getRole())
                    ? "model"
                    : "user";

                // 合并相邻同角色消息，避免触发 Gemini 严格交替校验报错
                if (!contents.isEmpty() && geminiRole.equals(contents.get(contents.size() - 1).get("role"))) {
                    @SuppressWarnings("unchecked")
                    List<Map<String, String>> prevParts =
                        (List<Map<String, String>>) contents.get(contents.size() - 1).get("parts");
                    prevParts.add(Map.of("text", msg.getContent()));
                } else {
                    List<Map<String, String>> parts = new ArrayList<>();
                    parts.add(Map.of("text", msg.getContent()));
                    Map<String, Object> contentItem = new LinkedHashMap<>();
                    contentItem.put("role", geminiRole);
                    contentItem.put("parts", parts);
                    contents.add(contentItem);
                }
            }
        }

        // 1. 独立 systemInstruction
        if (!systemParts.isEmpty()) {
            String mergedSystem = String.join("\n\n", systemParts);
            body.put("systemInstruction", Map.of(
                "parts", List.of(Map.of("text", mergedSystem))
            ));
        }

        // 2. 对话内容
        body.put("contents", contents);

        // 3. 生成参数
        Map<String, Object> generationConfig = new LinkedHashMap<>();
        if (request.getTemperature() != null) {
            generationConfig.put("temperature", request.getTemperature());
        }
        if (request.getMaxTokens() != null) {
            generationConfig.put("maxOutputTokens", request.getMaxTokens());
        }
        if (!generationConfig.isEmpty()) {
            body.put("generationConfig", generationConfig);
        }

        return body;
    }

    /**
     * 解析 Gemini 原生 JSON 响应，兼容 2.5 思考模型（自动跳过 thought: true 块）
     */
    private LlmResponse parseResponse(String rawJson, String model, int latencyMs) throws Exception {
        JsonNode root = objectMapper.readTree(rawJson);

        LlmResponse response = new LlmResponse();
        response.setProvider(getProviderName());
        response.setModel(model);
        response.setLatencyMs(latencyMs);
        response.setMessageId("msg_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));

        JsonNode candidates = root.path("candidates");
        if (candidates.isArray() && !candidates.isEmpty()) {
            JsonNode first = candidates.get(0);
            response.setFinishReason(first.path("finishReason").asText("STOP"));

            StringBuilder textBuilder = new StringBuilder();
            JsonNode parts = first.path("content").path("parts");
            if (parts.isArray()) {
                for (JsonNode part : parts) {
                    // 跳过 Gemini 2.5 思考模型的内部思考过程块
                    if (part.path("thought").asBoolean(false)) {
                        continue;
                    }
                    String text = part.path("text").asText(null);
                    if (text != null) {
                        textBuilder.append(text);
                    }
                }
            }
            response.setContent(textBuilder.toString());
        } else {
            String blockReason = root.path("promptFeedback").path("blockReason").asText("");
            log.warn("Gemini returned empty candidates, blockReason={}, raw={}", blockReason, rawJson);
            response.setFinishReason(StringUtils.hasText(blockReason) ? blockReason : "EMPTY");
            response.setContent("");
        }

        JsonNode usageNode = root.path("usageMetadata");
        if (!usageNode.isMissingNode() && !usageNode.isNull()) {
            UsageVo usage = new UsageVo();
            usage.setPromptTokens(usageNode.path("promptTokenCount").asInt(0));
            usage.setCompletionTokens(usageNode.path("candidatesTokenCount").asInt(0));
            usage.setTotalTokens(usageNode.path("totalTokenCount").asInt(0));
            response.setUsage(usage);
        }

        return response;
    }


}
