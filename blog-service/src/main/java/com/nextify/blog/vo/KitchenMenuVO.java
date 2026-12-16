package com.nextify.blog.vo;

import com.nextify.blog.entity.KitchenDish;
import lombok.Data;

import java.util.List;

@Data
public class KitchenMenuVO {
    private String shopName;
    private String shopNotice;
    private Boolean isOpen;
    private Boolean requiresAccessCode;
    private Boolean unlocked;
    private Boolean isChef;
    private List<String> categories;
    private List<KitchenDish> dishes;
}
