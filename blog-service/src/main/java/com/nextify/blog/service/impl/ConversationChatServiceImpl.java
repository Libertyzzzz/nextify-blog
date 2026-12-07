package com.nextify.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.conditions.update.LambdaUpdateChainWrapper;
import com.baomidou.mybatisplus.extension.conditions.update.UpdateChainWrapper;
import com.nextify.blog.common.context.UserContextHolder;
import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.dto.AgentChatRequest;
import com.nextify.blog.dto.AgentUsageLogDto;
import com.nextify.blog.dto.LlmMessage;
import com.nextify.blog.dto.LlmRequest; // 导入 LlmRequest
import com.nextify.blog.dto.LlmRouteTarget;
import com.nextify.blog.entity.AgentConversation;
import com.nextify.blog.entity.AgentMessage;
import com.nextify.blog.entity.AgentQuota;
import com.nextify.blog.mapper.AgentConversationMapper;
import com.nextify.blog.mapper.AgentMessageMapper;
import com.nextify.blog.service.*;
import com.nextify.blog.vo.AgentChatResponseVo;
import com.nextify.blog.vo.AgentMessageVo;
import com.nextify.blog.vo.LlmResponse; // 导入 LlmResponse
import com.nextify.blog.vo.UsageVo;
import jakarta.annotation.Resource;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map; // 导入 Map
import java.util.stream.Collectors;

@Service
public class ConversationChatServiceImpl implements ConversationChatService {

    @Resource
    private AgentConversationMapper agentConversationMapper;

    @Resource
    private AgentMessageMapper agentMessageMapper;

    @Resource
    private AgentUsageLogService agentUsageLogService;

    @Resource
    private QuotaService quotaService;

    @Resource
    private PromptBuilderService promptBuilderService;

    @Resource
    private AgentMessageService agentMessageService;

    @Resource
    private LlmGatewayService llmGatewayService;

    @Resource
    private TransactionTemplate transactionTemplate;

    @Override
    public AgentChatResponseVo chat(String conversationId, AgentChatRequest request) {

        Long userId = UserContextHolder.getUserId();

        AgentConversation conversation = agentConversationMapper.selectOne(
                new QueryWrapper<AgentConversation>().eq("conversation_id", conversationId).eq("user_id", userId)
        );

        if (conversation == null) {

            throw new BusinessException("Conversation not found.");
        }
        if(!quotaService.hasAvailableQuota(userId)){
            throw new BusinessException("You have ran out of your quota, please recharge");
        }
        // 拼装 Prompt
        List<LlmMessage> llmMessages = promptBuilderService.buildPromptMessages(userId, conversationId, request);


        // 调用 LLM
        LlmRequest llmRequest = new LlmRequest();
        llmRequest.setMessages(llmMessages);
        llmRequest.setAction(request.getAction());
        // TODO: 设置 temperature, maxTokens 等参数

        long startTime = System.currentTimeMillis();
        LlmResponse llmResponse = llmGatewayService.chat(llmRequest);
        Integer latencyMs = (int) (System.currentTimeMillis() - startTime);

        // 使用 LLM 实际返回的 usage
        UsageVo llmUsage = normalizeUsage(llmResponse.getUsage());

        int totalTokens = llmUsage.getTotalTokens();
        // 短事务原子落库

        AgentMessage assistantMessage = transactionTemplate.execute(status -> {
            // 消耗配额
            quotaService.consumeTokens(userId, totalTokens);
            // LLM Response 已经包含了 content 和 candidates


            // 写入用户消息
            agentMessageService.insertUserMessage(conversationId, userId, request);

            // 写入助手消息
            AgentMessage aiMessage = agentMessageService.insertAssistantMessage(
                conversationId, userId, request, llmResponse, llmUsage, latencyMs);
            // 写入用量审计日志
            AgentUsageLogDto usageLogDto = AgentUsageLogDto.builder()
                .userId(userId)
                .conversationId(conversationId)
                .messageId(aiMessage.getMessageId())
                .action(request.getAction())
                .contextKey(request.getContext() != null ? request.getContext().getKey() : null)
                .model(llmResponse.getModel())
                .provider(llmResponse.getProvider())
                .promptTokens(llmUsage.getPromptTokens())
                .completionTokens(llmUsage.getCompletionTokens())
                .totalTokens(llmUsage.getTotalTokens())
                .latencyMs(llmResponse.getLatencyMs() != null ? llmResponse.getLatencyMs() : latencyMs)
                .status(llmResponse.getContent() != null && !llmResponse.getContent().isEmpty() ? 1 : -1) // 根据是否有内容判断成功或失败
                .build();
            agentUsageLogService.recordUsageLog(usageLogDto);

            // 更新会话信息
            conversation.setMessageCount(conversation.getMessageCount() == null ? 0 : conversation.getMessageCount() + 2); // 用户消息 + 助手消息
            conversation.setLastMessagePreview(llmResponse.getContent() != null && llmResponse.getContent().length() > 200 ? llmResponse.getContent().substring(0, 200) + "..." : llmResponse.getContent());

            agentConversationMapper.updateById(conversation);
            return aiMessage;
        });

        // 后处理 (TODO: 内容安全扫描、candidates 字段切分)

        // 返回前端
        AgentChatResponseVo responseVo = new AgentChatResponseVo();
        responseVo.setMessageId(assistantMessage.getMessageId());
        responseVo.setRole("assistant");
        responseVo.setContent(assistantMessage.getContent());
        responseVo.setCandidates(llmResponse.getCandidates());
        responseVo.setAction(request.getAction());
        responseVo.setUsage(llmUsage);
        responseVo.setCreatedAt(assistantMessage.getCreateTime());

        return responseVo;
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

    @Override
    public List<AgentMessageVo> load(String conversationID) {
        Long userId = UserContextHolder.getUserId();
        LambdaQueryWrapper<AgentMessage> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AgentMessage::getConversationId, conversationID)
            .eq(AgentMessage::getUserId, userId)
            .orderBy( true, true, AgentMessage::getCreateTime);
        List<AgentMessage> messages =  agentMessageMapper.selectList(wrapper);
        return  messages.stream().map(item -> {
            AgentMessageVo curr = new AgentMessageVo();
            BeanUtils.copyProperties(item, curr);
            return curr;
        }).toList();

    }

    @Override
    public Boolean delete(String conversationID) {
        Long userId = UserContextHolder.getUserId();

        // 删除会话表
        LambdaUpdateWrapper<AgentConversation> conversationLambdaQueryWrapper = new LambdaUpdateWrapper<>();
        conversationLambdaQueryWrapper.eq(AgentConversation::getConversationId, conversationID)
            .eq(AgentConversation::getUserId, userId)
            .eq(AgentConversation::getStatus, 1);
        LambdaUpdateWrapper<AgentMessage> messageLambdaUpdateWrapper = new LambdaUpdateWrapper<>();
        messageLambdaUpdateWrapper.eq(AgentMessage::getConversationId, conversationID)
            .eq(AgentMessage::getUserId, userId);
        return agentConversationMapper.delete(conversationLambdaQueryWrapper) > 0
            && agentMessageMapper.delete(messageLambdaUpdateWrapper) >= 0;


    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public Boolean update(String conversationID, String title) {
        Long userId = UserContextHolder.getUserId();
        LambdaUpdateWrapper<AgentConversation> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(AgentConversation::getConversationId, conversationID)
            .eq(AgentConversation::getUserId, userId)
            .eq(AgentConversation::getStatus, 1)
            .set(AgentConversation::getTitle, title);

        return agentConversationMapper.update(wrapper) > 0;
    }
}
