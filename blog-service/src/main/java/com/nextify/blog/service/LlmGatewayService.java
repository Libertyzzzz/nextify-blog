package com.nextify.blog.service;

import com.nextify.blog.dto.LlmRequest;
import com.nextify.blog.vo.LlmResponse;

public interface LlmGatewayService {
    LlmResponse chat(LlmRequest request);
}
