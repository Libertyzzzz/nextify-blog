package com.nextify.blog.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;

@Getter
public enum LlmModelEnum {

    QWEN_PLUS("qwen-plus"),
    QWEN_TURBO("qwen-turbo"),
    GPT_4_O("gpt-4o"),
    DEEPSEEK_CHAT("deepseek-chat"),
    GEMINI_2_5_FLASH("gemini-2.5-flash"),
    GEMINI_2_5_PRO("gemini-2.5-pro");
    @JsonValue
    private final String modelName;

    LlmModelEnum(String modelName) {
        this.modelName = modelName;
    }
}