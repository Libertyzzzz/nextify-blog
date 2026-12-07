package com.nextify.blog.service;

import java.util.List;

public interface EmbeddingProvider {
    String getProviderName();
    int getMaxBatchSize();
    List<List<Float>> embedBatch(List<String> texts, String model, int dimension);
}
