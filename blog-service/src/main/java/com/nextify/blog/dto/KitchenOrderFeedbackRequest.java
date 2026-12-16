package com.nextify.blog.dto;

import lombok.Data;

@Data
public class KitchenOrderFeedbackRequest {
    private Integer rating;
    private String feedback;
}
