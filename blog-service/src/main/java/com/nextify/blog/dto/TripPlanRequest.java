package com.nextify.blog.dto;

import lombok.Data;

import java.util.List;

@Data
public class TripPlanRequest {
    /** 目的地城市/地区（必填，最多 40 字符） */
    private String destination;

    /** 出发日期 YYYY-MM-DD（选填） */
    private String startDate;

    /** 出行天数（1..7 天，默认 3） */
    private Integer days = 3;

    /** 同行人群：solo | couple | friends | parents | family */
    private String companions = "couple";

    /** 人均预算档位：budget | comfort | luxury | unlimited */
    private String budgetLevel = "comfort";

    /** 酒店档位：economy | comfort | luxury */
    private String hotelTier = "comfort";

    /** 锚定酒店名称 */
    private String hotelName;

    /** 锚定酒店所在商圈/区域 */
    private String hotelArea;

    /** 锚定酒店经纬度 lng,lat */
    private String hotelLocation;

    /** 预测或实际酒店每晚价格（元） */
    private Integer hotelNightlyPrice;

    /** 游玩节奏：relaxed | balanced | packed */
    private String pace = "balanced";

    /** 兴趣偏好标签（最多 4 个）：food | nature | citywalk | history | hidden | shopping */
    private List<String> interests;

    /** 用户额外备注（选填，最多 160 字符） */
    private String notes;
}
