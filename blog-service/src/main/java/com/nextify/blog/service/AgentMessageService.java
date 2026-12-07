package com.nextify.blog.service;

import com.nextify.blog.dto.AgentChatRequest;
import com.nextify.blog.entity.AgentMessage;
import com.nextify.blog.vo.LlmResponse;
import com.nextify.blog.vo.UsageVo;

public interface AgentMessageService {

    /**
     * 通用写入会话聊天消息（自动补全 messageId、userId、status 等默认值）
     *
     * @param message 消息实体
     * @return 落库后的消息实体
     */
    AgentMessage insertMessage(AgentMessage message);

    /**
     * 写入用户消息
     *
     * @param conversationId 会话ID
     * @param userId         用户ID
     * @param request        会话请求
     * @return 落库后的用户消息
     */
    AgentMessage insertUserMessage(String conversationId, Long userId, AgentChatRequest request);

    /**
     * 写入助手消息
     *
     * @param conversationId 会话ID
     * @param userId         用户ID
     * @param request        会话请求
     * @param llmResponse    LLM 响应
     * @param llmUsage       Token 用量
     * @param latencyMs      本地计算的耗时（毫秒）
     * @return 落库后的助手消息
     */
    AgentMessage insertAssistantMessage(String conversationId, Long userId, AgentChatRequest request,
                                        LlmResponse llmResponse, UsageVo llmUsage, Integer latencyMs);
}
