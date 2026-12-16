package com.nextify.blog.dto;

import lombok.Data;

import java.util.List;

@Data
public class KitchenOrderRequest {
    private String guestName;
    private String mealTime;
    private List<String> tasteTags;
    private String wishDish;
    private String remark;
    private String guestBarkUrl;
    private String targetBarkUrl;
    private List<OrderItemInput> items;

    @Data
    public static class OrderItemInput {
        private Long dishId;
        private String name;
        private Integer quantity;
        private String note;
    }
}
