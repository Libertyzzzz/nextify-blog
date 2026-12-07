package com.nextify.blog.service.impl;

import com.nextify.blog.common.context.UserContextHolder;
import com.nextify.blog.dto.AgentChatRequest;
import com.nextify.blog.entity.AgentMessage;
import com.nextify.blog.enums.AgentRoleEnum;
import com.nextify.blog.mapper.AgentMessageMapper;
import com.nextify.blog.service.AgentMessageService;
import com.nextify.blog.vo.LlmResponse;
import com.nextify.blog.vo.UsageVo;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.UUID;

@Service
public class AgentMessageServiceImpl implements AgentMessageService {

    @Resource
    private AgentMessageMapper agentMessageMapper;

    @Override
    public AgentMessage insertMessage(AgentMessage message) {
        if (!StringUtils.hasText(message.getMessageId())) {
            message.setMessageId("msg_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        }
        if (message.getUserId() == null) {
            message.setUserId(UserContextHolder.getUserId());
        }
        if (message.getStatus() == null) {
            message.setStatus(1);
        }
        agentMessageMapper.insert(message);
        return message;
    }

    @Override
    public AgentMessage insertUserMessage(String conversationId, Long userId, AgentChatRequest request) {
        AgentMessage userMessage = new AgentMessage();
        userMessage.setConversationId(conversationId);
        userMessage.setUserId(userId);
        userMessage.setRole(AgentRoleEnum.USER.getValue());
        userMessage.setAction(request.getAction());
        userMessage.setContent(request.getMessage());
        userMessage.setContextPayload(request.getContext() != null && request.getContext().getPayload() != null
                ? request.getContext().getPayload().toString()
                : null); // 简单转换为字符串
        // TODO: IP地址和UserAgent
        return insertMessage(userMessage);
    }

    @Override
    public AgentMessage insertAssistantMessage(String conversationId, Long userId, AgentChatRequest request,
                                               LlmResponse llmResponse, UsageVo llmUsage, Integer latencyMs) {
        AgentMessage assistantMessage = new AgentMessage();
        assistantMessage.setMessageId(llmResponse.getMessageId());
        assistantMessage.setConversationId(conversationId);
        assistantMessage.setUserId(userId);
        assistantMessage.setRole(AgentRoleEnum.ASSISTANT.getValue());
        assistantMessage.setAction(request.getAction());
        assistantMessage.setContent(llmResponse.getContent());
        assistantMessage.setCandidates(llmResponse.getCandidates() != null
                ? String.join(",", llmResponse.getCandidates())
                : null); // 将 List<String> 转换为逗号分隔的字符串
        if (llmUsage != null) {
            assistantMessage.setPromptTokens(llmUsage.getPromptTokens());
            assistantMessage.setCompletionTokens(llmUsage.getCompletionTokens());
            assistantMessage.setTotalTokens(llmUsage.getTotalTokens());
        }
        assistantMessage.setModel(llmResponse.getModel());
        assistantMessage.setLatencyMs(llmResponse.getLatencyMs() != null ? llmResponse.getLatencyMs() : latencyMs); // 优先使用 LLM 返回的延迟
        // TODO: error_reason, IP地址和UserAgent
        return insertMessage(assistantMessage);
    }
}
