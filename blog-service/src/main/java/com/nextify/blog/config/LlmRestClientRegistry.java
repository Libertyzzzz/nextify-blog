package com.nextify.blog.config;

import com.nextify.blog.common.properties.AiGatewayProperties;
import jakarta.annotation.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class LlmRestClientRegistry {
    @Resource
    private AiGatewayProperties properties;

    private final Map<String, RestClient> clientCache = new ConcurrentHashMap<>();

    public RestClient getClient(String providerName){
        return  clientCache.computeIfAbsent(providerName, this::createClient);
    }

    private RestClient createClient(String providerName) {
        AiGatewayProperties.ProviderConfig cfg = properties.getProviders() != null
            ? properties.getProviders().get(providerName)
            : null;

        int connectTimeoutMs = (cfg != null && cfg.getConnectTimeoutMs() > 0) ? cfg.getConnectTimeoutMs() : 8000;
        int readTimeoutMs = (cfg != null && cfg.getReadTimeoutMs() > 0) ? cfg.getReadTimeoutMs() : 35000;

        HttpClient.Builder httpBuilder = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(connectTimeoutMs));

        if (cfg != null && StringUtils.hasText(cfg.getProxyHost()) && cfg.getProxyPort() > 0) {
            httpBuilder.proxy(ProxySelector.of(new InetSocketAddress(cfg.getProxyHost(), cfg.getProxyPort())));
        }

        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpBuilder.build());
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        RestClient.Builder builder = RestClient.builder()
            .requestFactory(factory)
            .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);

        if (cfg != null && StringUtils.hasText(cfg.getBaseUrl())) {
            builder.baseUrl(cfg.getBaseUrl().replaceAll("/+$", ""));
        }
        return builder.build();
    }

}
