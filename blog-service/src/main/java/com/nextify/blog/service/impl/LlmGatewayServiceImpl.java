package com.nextify.blog.service.impl;

import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.common.properties.AiGatewayProperties;
import com.nextify.blog.dto.LlmRequest;
import com.nextify.blog.dto.LlmRouteTarget;
import com.nextify.blog.service.LlmGatewayService;
import com.nextify.blog.service.LlmProvider;
import com.nextify.blog.service.LlmRouterService;
import com.nextify.blog.vo.LlmResponse;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.ObjectUtils;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class LlmGatewayServiceImpl implements LlmGatewayService {

    @Resource
    private LlmRouterService llmRouterService;
    @Resource
    private Map<String, LlmProvider> llmProviderMap;

    @Override
    public LlmResponse chat(LlmRequest request) {
        List<LlmRouteTarget> llmRouteTargets = llmRouterService.resolveRouteChain(request.getAction());
        for(LlmRouteTarget routeTarget : llmRouteTargets){
            if(!llmProviderMap.containsKey(routeTarget.getProvider()))
                continue;
            try{
                request.setModel(routeTarget.getModel());
                LlmProvider provider = llmProviderMap.get(routeTarget.getProvider());
                LlmResponse res = provider.chat(request);
                if(ObjectUtils.isEmpty(res) || !StringUtils.hasText(res.getContent()))
                    continue;
                return res;
            }catch (Exception e){
                log.warn("LLM provider [{}] model [{}] failed, try fallback: {}",
                    routeTarget.getProvider(), routeTarget.getModel(), e.getMessage());
            }

        }
        throw  new BusinessException("the network is busy, please try again");
    }
}
