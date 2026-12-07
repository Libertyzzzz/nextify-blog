package com.nextify.blog.service.impl;

import com.nextify.blog.common.properties.AIAssistantProperty;
import com.nextify.blog.common.properties.AiGatewayProperties;
import com.nextify.blog.dto.LlmRouteTarget;
import com.nextify.blog.enums.LlmModelEnum;
import com.nextify.blog.enums.LlmProviderEnum;
import com.nextify.blog.service.LlmRouterService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * LLM 路由服务实现类。
 * 负责根据业务动作 (action) 决定使用哪个 LLM 模型，以及该模型由哪个 Provider 提供。
 *
 * 变更说明：
 * 1. `resolveModel` 方法：
 *    - 对于 "generate_title" 动作，现在路由到 "qwen-plus" 模型。理由是写作工具类任务通常需要更高质量的生成能力。
 *    - 对于 "chat" 动作（以及默认情况），现在路由到 "qwen-turbo" 模型。理由是纯聊天任务对成本和响应速度更敏感，经济型模型更合适。
 * 2. `resolveProvider` 方法：
 *    - 新增了对以 "qwen" 开头的模型的判断，将其路由到 "aliyun" Provider。这是为了集成新创建的 `AliCloudProviderImpl`。
 *    - 默认 Provider 也改为了 "aliyun"，以优先使用阿里云通义千问服务。
 */
@Service
public class LlmRouterServiceImpl implements LlmRouterService {

    @Resource
    private AiGatewayProperties properties;

    @Override
    public String resolveModel(String action) {
        List<LlmRouteTarget> chain = resolveRouteChain(action);

        return !chain.isEmpty() ? chain.get(0).getModel() : properties.getDefaultModel(); // 默认模型
    }

    @Override
    public String  resolveProvider(String modelName) {


        if (modelName.startsWith("gpt")) {
            return LlmProviderEnum.OPENAI.getProviderName();
        } else if (modelName.startsWith("deepseek")) {
            return LlmProviderEnum.DEEPSEEK.getProviderName();
        } else if (modelName.startsWith("qwen")) { // 通义千问模型
            return LlmProviderEnum.ALIYUN.getProviderName();
        }
        return properties.getDefaultProvider(); // 默认 Provider
    }

    @Override
    public List<LlmRouteTarget> resolveRouteChain(String action) {
        List<LlmRouteTarget> chain = new ArrayList<>();
        Set<String> seenProviders = new LinkedHashSet<>();
        LlmRouteTarget primary = parsePrimary(action);
        if(isProviderAvailable(primary.getProvider())){
            chain.add(primary);
            seenProviders.add(primary.getProvider());
        }

        // 追加配置的降级备选链
        if(properties.getFallbackProviders() != null){
            for(String fallbackProvider : properties.getFallbackProviders()){
                if(!StringUtils.hasText((fallbackProvider)) || seenProviders.contains(fallbackProvider))
                    continue;
                if(isProviderAvailable(fallbackProvider)){
                    AiGatewayProperties.ProviderConfig config = properties.getProviders().get(fallbackProvider);
                    String fallbackModel = StringUtils.hasText(config.getDefaultModel())
                            ? config.getDefaultModel()
                            : properties.getDefaultModel();
                    chain.add(new LlmRouteTarget(fallbackProvider, fallbackModel));
                    seenProviders.add(fallbackProvider);
                }
            }
        }
        return chain;
    }

    private LlmRouteTarget parsePrimary(String action){
        String rule = (StringUtils.hasText(action) && properties.getRouting() != null)
            ? properties.getRouting().get(action)
            : null;
        if(StringUtils.hasText(rule) && rule.contains(":")) {
            String[] parts = rule.split(":", 2);
            if (StringUtils.hasText(parts[0]) && StringUtils.hasText(parts[1])) {
                return new LlmRouteTarget(parts[0], parts[1]);
            }
        }
        return new LlmRouteTarget(properties.getDefaultProvider(), properties.getDefaultModel());



    }

    private boolean isProviderAvailable(String providerName){
        if(!StringUtils.hasText(providerName) || properties.getProviders() == null)
            return false;
        AiGatewayProperties.ProviderConfig config = properties.getProviders().get(providerName);
        return config != null && config.isEnabled() && StringUtils.hasText(config.getApiKey());
    }

}