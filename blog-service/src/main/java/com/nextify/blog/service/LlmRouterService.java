package com.nextify.blog.service;

import com.nextify.blog.dto.LlmRouteTarget;

import java.util.List;

public interface LlmRouterService {
    String resolveModel(String action);
    String resolveProvider(String model);

    /**
     * 解析某业务action的路由链(主模型+备用模型)
     * @param action
     * @return
     */
    List<LlmRouteTarget> resolveRouteChain(String action);
}
