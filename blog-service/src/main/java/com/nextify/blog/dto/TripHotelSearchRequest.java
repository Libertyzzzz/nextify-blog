package com.nextify.blog.dto;

import lombok.Data;

@Data
public class TripHotelSearchRequest {
    /** 目的地城市/地区（必填） */
    private String destination;

    /** 出行日期 YYYY-MM-DD（用于淡旺季与节假日房价预测） */
    private String startDate;

    /** 出行天数（1..7 天，默认 3） */
    private Integer days = 3;

    /** 酒店档位：economy | comfort | luxury */
    private String hotelTier = "comfort";

    /** 可选：用户指定的酒店关键词或已预订酒店名称 */
    private String hotelKeyword;
}
