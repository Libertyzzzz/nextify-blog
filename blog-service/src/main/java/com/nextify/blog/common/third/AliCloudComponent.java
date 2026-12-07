package com.nextify.blog.common.third;

import com.alibaba.dashscope.aigc.generation.Generation;
import com.alibaba.dashscope.aigc.generation.GenerationOutput;
import com.alibaba.dashscope.aigc.generation.GenerationParam;
import com.alibaba.dashscope.aigc.generation.GenerationResult;
import com.alibaba.dashscope.common.Message;
import com.alibaba.dashscope.common.Role;
import com.alibaba.dashscope.embeddings.*;
import com.alibaba.dashscope.exception.ApiException;
import com.alibaba.dashscope.exception.InputRequiredException;
import com.alibaba.dashscope.exception.NoApiKeyException;
import com.alibaba.dashscope.protocol.Protocol;
import com.alibaba.dashscope.utils.Constants;
import com.nextify.blog.common.ResultCode;
import com.nextify.blog.common.exception.BusinessException;
import com.nextify.blog.common.properties.AIAssistantProperty;
import com.nextify.blog.common.properties.AiGatewayProperties;
import com.nextify.blog.dto.AIChatDto;
import com.nextify.blog.enums.LlmProviderEnum;
import com.nextify.blog.vo.AIChatVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Component
@Slf4j
public class AliCloudComponent {

    @Resource
    private AiGatewayProperties aiGatewayProperties;



    private static final String PROVIDER = LlmProviderEnum.ALIYUN.getProviderName();


    public AIChatVo callWithMessage(AIChatDto request){
        GenerationResult response;

        try {
            Generation gen = new Generation(Protocol.HTTP.getValue(), aiGatewayProperties.getProviders().get(PROVIDER).getBaseUrl());

            Message systemMsg = Message.builder()
                .role(Role.SYSTEM.getValue())
                .content("你是一个创作高手")
                .build();
            Message userMsg = Message.builder()
                .role(Role.USER.getValue())
                .content(request.getMessage())
                .build();
            GenerationParam param = GenerationParam.builder()
                // 若没有配置环境变量，请用阿里云百炼API Key将下行替换为：.apiKey("sk-xxx")
                .apiKey(aiGatewayProperties.getProviders().get(PROVIDER).getApiKey())
                // 模型列表：https://help.aliyun.com/model-studio/getting-started/models
                .model(aiGatewayProperties.getProviders().get(PROVIDER).getDefaultModel())
                .messages(Arrays.asList(systemMsg, userMsg))
                .resultFormat(GenerationParam.ResultFormat.MESSAGE)
                .build();

                response = gen.call(param);

                if(response.getStatusCode() != 200 || response == null || response.getOutput() == null){
                    log.info("Response error for AI chat");
                    return AIChatVo.builder().build();
                }
                String content = Optional.ofNullable(response.getOutput().getChoices())
                    .filter(choices -> !choices.isEmpty())
                    .map(choices -> choices.get(0))
                    .map(GenerationOutput.Choice::getMessage)
                    .map(Message::getContent)
                    .orElse(null);

                return  AIChatVo.builder().content(content).action("聊天").build();

        }catch (ApiException e){
            log.info("e =", e);
            throw new BusinessException(ResultCode.ALIClOUD_API_EXCEPTION.getCode(), ResultCode.ALIClOUD_API_EXCEPTION.getMessage());
        }catch (NoApiKeyException e) {
            throw new BusinessException(ResultCode.ALIClOUD_NO_API.getCode(), ResultCode.ALIClOUD_NO_API.getMessage());
        } catch (InputRequiredException e){
            throw new BusinessException(ResultCode.ALIClOUD_API_INPUT_EXCEPTION.getCode(), ResultCode.ALIClOUD_API_INPUT_EXCEPTION.getMessage());
        }
    }

    /**
     * 通用方法，用于接收 Dashscope 消息列表并调用通义千问
     * @param dashscopeMessages 格式化后的 Dashscope 消息列表
     * @param modelToUse 使用的模型名称
     * @return GenerationResult 原始响应结果
     */
    public GenerationResult callWithDashscopeMessages(List<Message> dashscopeMessages, String modelToUse) {
        try {
            Generation gen = new Generation(Protocol.HTTP.getValue(), aiGatewayProperties.getProviders().get(PROVIDER).getBaseUrl());
            GenerationParam param = GenerationParam.builder()
                .apiKey(aiGatewayProperties.getProviders().get(PROVIDER).getApiKey())
                .model(modelToUse)
                .messages(dashscopeMessages)
                .resultFormat(GenerationParam.ResultFormat.MESSAGE)
                .build();

            GenerationResult response = gen.call(param);

            if (response.getStatusCode() != 200) {
                log.error("AliCloud API returned non-200 status: {}", response.getStatusCode());
                throw new BusinessException(ResultCode.ALIClOUD_API_EXCEPTION.getCode(), "AliCloud API error: " + response.getStatusCode());
            }
            return response;

        } catch (ApiException e) {
            log.error("AliCloud API Exception: {}", e.getMessage(), e);
            throw new BusinessException(ResultCode.ALIClOUD_API_EXCEPTION.getCode(), ResultCode.ALIClOUD_API_EXCEPTION.getMessage() + ": " + e.getMessage());
        } catch (NoApiKeyException e) {
            log.error("AliCloud No API Key Exception: {}", e.getMessage(), e);
            throw new BusinessException(ResultCode.ALIClOUD_NO_API.getCode(), ResultCode.ALIClOUD_NO_API.getMessage());
        } catch (InputRequiredException e) {
            log.error("AliCloud Input Required Exception: {}", e.getMessage(), e);
            throw new BusinessException(ResultCode.ALIClOUD_API_INPUT_EXCEPTION.getCode(), ResultCode.ALIClOUD_API_INPUT_EXCEPTION.getMessage() + ": " + e.getMessage());
        }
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

            if (StringUtils.hasText(aiGatewayProperties.getProviders().get(PROVIDER).getApiKey())) {
                builder.apiKey(aiGatewayProperties.getProviders().get(PROVIDER).getApiKey());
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