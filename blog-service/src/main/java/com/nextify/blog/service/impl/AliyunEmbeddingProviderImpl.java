package com.nextify.blog.service.impl;

import com.alibaba.dashscope.embeddings.*;
import com.alibaba.dashscope.exception.ApiException;
import com.alibaba.dashscope.exception.NoApiKeyException;
import com.nextify.blog.common.ResultCode;
import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.common.properties.AiGatewayProperties;
import com.nextify.blog.service.EmbeddingProvider;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Service
@Slf4j
public class AliyunEmbeddingProviderImpl implements EmbeddingProvider {

    @Resource
    private AiGatewayProperties aiGatewayProperties;
    @Override
    public int getMaxBatchSize() {
        return 25;
    }

    @Override
    public String getProviderName() {
        return "aliyun";
    }

    @Override
    public List<List<Float>> embedBatch(List<String> texts, String model, int dimension) {
        int batchSize = getMaxBatchSize();
        List<List<Float>> res = new ArrayList<>(texts.size());

        for (int i = 0; i < texts.size(); i += batchSize) {
            int end = Math.min(i + batchSize, texts.size());
            List<String> batch = texts.subList(i, end);
            List<TextEmbeddingResultItem> items =  textToEmbeddingBatch(texts);
            if (CollectionUtils.isEmpty(items)) {
                log.warn("Text to Embedding batch failed for size={}", batch.size());
                for (int k = 0; k < batch.size(); k++) {
                    res.add(Collections.emptyList());
                }
                continue;
            }

            for (TextEmbeddingResultItem item : items) {
                List<Double> doubleList = item.getEmbedding();
                if (CollectionUtils.isEmpty(doubleList)) {
                    res.add(Collections.emptyList());
                } else {
                    res.add(doubleList.stream().map(Double::floatValue).toList());
                }
            }
        }
        return res;
    }

    public List<TextEmbeddingResultItem> textToEmbedding(String text) {
        if (!StringUtils.hasText(text)) {
            return Collections.emptyList();
        }
        return textToEmbeddingBatch(Collections.singletonList(text));
    }

    public List<TextEmbeddingResultItem> textToEmbeddingBatch(List<String> texts) {
        if (CollectionUtils.isEmpty(texts)) {
            return Collections.emptyList();
        }
        try {
            TextEmbeddingParam.TextEmbeddingParamBuilder<?, ?> builder = TextEmbeddingParam.builder()
                .model(aiGatewayProperties.getEmbedding().getModel())
                .texts(texts);

            if (StringUtils.hasText(aiGatewayProperties.getProviders().get(getProviderName()).getApiKey())) {
                builder.apiKey(aiGatewayProperties.getProviders().get(getProviderName()).getApiKey());
            }

            TextEmbedding textEmbedding = new TextEmbedding();
            TextEmbeddingResult textEmbeddingResult = textEmbedding.call(builder.build());

            return Optional.ofNullable(textEmbeddingResult)
                .map(TextEmbeddingResult::getOutput)
                .map(TextEmbeddingOutput::getEmbeddings)
                .orElse(Collections.emptyList());

        } catch (NoApiKeyException e) {
            log.error("AliCloud No API Key Exception: {}", e.getMessage());
            throw new BusinessException(ResultCode.ALIClOUD_NO_API.getCode(), ResultCode.ALIClOUD_NO_API.getMessage());
        } catch (ApiException e) {
            log.error("Api exception: {}", e.getMessage(), e);
            throw new BusinessException(ResultCode.ALIClOUD_API_EXCEPTION.getCode(), ResultCode.ALIClOUD_API_EXCEPTION.getMessage());
        }
    }
}
