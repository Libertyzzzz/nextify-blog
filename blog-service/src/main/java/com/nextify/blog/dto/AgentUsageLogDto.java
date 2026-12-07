package com.nextify.blog.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentUsageLogDto {

    private Long userId;

    private String conversationId;

    private String messageId;

    private String action;

    private String contextKey;

    private String model;

    private String provider;

    private Integer promptTokens;

    private Integer completionTokens;

    private Integer totalTokens;

    private Integer latencyMs;

    private Integer status;

    private String errorCode;

    private LocalDateTime requestAt;
}
