package com.nextify.blog.vo;

import lombok.Data;

@Data
public class KitchenSettingsVO {
    private String shopName;
    private String shopNotice;
    private Boolean isOpen;
    private String barkUrl;
    private Boolean barkConfigured;
    private String partnerBarkUrl;
    private Boolean partnerBarkConfigured;
    private String accessCode;
}
