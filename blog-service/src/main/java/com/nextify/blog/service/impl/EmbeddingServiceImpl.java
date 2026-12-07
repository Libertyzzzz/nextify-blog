package com.nextify.blog.service.impl;

import cn.hutool.extra.template.engine.wit.WitTemplate;
import com.alibaba.dashscope.embeddings.TextEmbeddingResultItem;
import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.common.properties.AIAssistantProperty;
import com.nextify.blog.common.properties.AiGatewayProperties;
import com.nextify.blog.common.third.AliCloudComponent;
import com.nextify.blog.service.EmbeddingProvider;
import com.nextify.blog.service.EmbeddingService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 阿里云 Dashscope Embedding 实现
 * 使用 text-embedding-v2 模型（1536 维）
 */
@Service
@Slf4j
public class EmbeddingServiceImpl implements EmbeddingService {

    private final Map<String, EmbeddingProvider> embeddingProviderMap;
    private final AiGatewayProperties aiGatewayProperties;
    public EmbeddingServiceImpl(List<EmbeddingProvider> providers,
                                AiGatewayProperties aiGatewayProperties){
        this.embeddingProviderMap = providers.stream()
            .collect(Collectors.toMap(
                item -> item.getProviderName().toLowerCase(),
                item -> item
            ));

        this.aiGatewayProperties = aiGatewayProperties;
    }


    @Override
    public List<Float> embed(String text) {
        List<List<Float>> batchRes = embedBatch(Collections.singletonList(text));
        if (!CollectionUtils.isEmpty(batchRes)) {
            return batchRes.get(0);
        }
        return List.of();
    }

    @Override
    public List<List<Float>> embedBatch(List<String> texts) {
        if (CollectionUtils.isEmpty(texts)) {
            return Collections.emptyList();
        }
        AiGatewayProperties.EmbeddingConfig embeddingConfig = aiGatewayProperties.getEmbedding();
        EmbeddingProvider embeddingProvider = embeddingProviderMap.get(embeddingConfig.getProvider());
        if(embeddingProvider == null)
            throw new BusinessException("Unsupported embedding provider: Gemini embedding");
        int batchSize = Math.max(1, embeddingProvider.getMaxBatchSize()) ;
        List<List<Float>> res = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += batchSize) {
            List<String> batch = texts.subList(i, Math.min(i + batchSize, texts.size()));
            res.addAll(embeddingProvider.embedBatch(batch, embeddingConfig.getModel(), embeddingConfig.getDimension()));
        }

        log.info("Embedding 向量化完成: 输入 {} 条文本，产出 {} 条向量", texts.size(), res.size());
        return res;
    }
}
