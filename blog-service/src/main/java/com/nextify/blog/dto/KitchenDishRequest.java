package com.nextify.blog.dto;

import lombok.Data;

@Data
public class KitchenDishRequest {
    private String name;
    private String category;
    private String description;
    private String imageUrl;
    private String tags;
    private Integer spiceLevel;
    private Integer prepMinutes;
    private Integer isSoldOut;
    private Integer isFeatured;
    private Integer sortOrder;
}
