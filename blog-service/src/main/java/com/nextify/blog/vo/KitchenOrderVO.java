package com.nextify.blog.vo;

import lombok.Data;

import java.util.List;

@Data
public class KitchenOrderVO {
    private Long id;
    private String orderNo;
    private String guestName;
    private String mealTime;
    private List<String> tasteTags;
    private String wishDish;
    private String remark;
    private List<OrderItemVO> items;
    private Integer totalCount;
    private Integer status;
    private String statusLabel;
    private Integer barkNotified;
    private String chefReply;
    private Integer guestRating;
    private String guestFeedback;
    private String createTime;

    @Data
    public static class OrderItemVO {
        private Long dishId;
        private String name;
        private Integer quantity;
        private String note;
    }
}
