package com.nextify.blog.dto;

import lombok.Data;

@Data
public class KitchenSettingsRequest {
    private String shopName;
    private String shopNotice;
    private Boolean isOpen;
    private String barkUrl;
    private String partnerBarkUrl;
    private String accessCode;
}
