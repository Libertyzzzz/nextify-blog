package com.nextify.blog.service.impl;

import com.nextify.blog.common.context.UserContextHolder;
import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.common.third.AliCloudComponent;
import com.nextify.blog.dto.AIChatDto;
import com.nextify.blog.dto.LlmMessage;
import com.nextify.blog.dto.LlmRequest;
import com.nextify.blog.service.AgentChatService;
import com.nextify.blog.service.LlmGatewayService;
import com.nextify.blog.service.QuotaService;
import com.nextify.blog.vo.AIChatVo;
import com.nextify.blog.vo.LlmResponse;
import com.nextify.blog.vo.UsageVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@Slf4j
public class AgentChatServiceImpl implements AgentChatService {
    @Resource
    private LlmGatewayService llmGatewayService;
    @Resource
    private QuotaService quotaService;
    @Override
    public AIChatVo chat(String conversationId, AIChatDto request) {
        Long userId = UserContextHolder.getUserId();
        // 预检
        if (!quotaService.hasAvailableQuota(userId))
            throw new BusinessException("You have ran out of your usage,please recharge");
        LlmRequest llmrequest = new LlmRequest();
        llmrequest.setAction(request.getAction());
        List<LlmMessage> messages = new ArrayList<>();
        LlmMessage message = new LlmMessage();
        message.setContent(request.getMessage());
        message.setRole("user");
        messages.add(message);
        llmrequest.setMessages(messages);
        LlmResponse resp = llmGatewayService.chat(llmrequest);
        // token 扣减
        UsageVo usageVo = normalizeUsage(resp.getUsage());
        quotaService.consumeTokens(userId, usageVo.getTotalTokens());
        return AIChatVo.builder()
            .content(resp.getContent())
            .candidates(resp.getCandidates())
            .action(request.getAction())
            .build();
    }

    private UsageVo normalizeUsage(UsageVo raw) {
        UsageVo normalized = new UsageVo();
        if (raw == null) {
            normalized.setPromptTokens(0);
            normalized.setCompletionTokens(0);
            normalized.setTotalTokens(0);
            return normalized;
        }

        int prompt = raw.getPromptTokens() != null ? Math.max(0, raw.getPromptTokens()) : 0;
        int completion = raw.getCompletionTokens() != null ? Math.max(0, raw.getCompletionTokens()) : 0;
        int total = (raw.getTotalTokens() != null && raw.getTotalTokens() > 0)
            ? raw.getTotalTokens()
            : (prompt + completion);

        normalized.setPromptTokens(prompt);
        normalized.setCompletionTokens(completion);
        normalized.setTotalTokens(total);
        return normalized;
    }
}
