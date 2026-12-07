package com.nextify.blog.common.properties;

import com.nextify.blog.enums.LlmProviderEnum;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Data
@Configuration
@ConfigurationProperties(prefix = "nextify.ai")
public class AiGatewayProperties {
    private String defaultProvider = "gemini";
    private String defaultModel = "gemini-3.5-flash-lite";
    private List<String> fallbackProviders = List.of(LlmProviderEnum.ALIYUN.getProviderName());
    private Map<String, String> routing = new HashMap<>();
    private EmbeddingConfig embedding = new EmbeddingConfig();
    private Map<String, ProviderConfig> providers = new HashMap<>();
    @Data
    public static class ProviderConfig {
        private boolean enabled = true;
        private String apiKey;
        private String baseUrl;
        private String defaultModel;
        private int connectTimeoutMs = 8000;
        private int readTimeoutMs = 35000;
        private String proxyHost;
        private int proxyPort;
    }
    @Data
    public static class EmbeddingConfig {
        private String provider = "aliyun";
        private String model = "qwen3.7-text-embedding";
        private int dimension = 1536;
    }
}
