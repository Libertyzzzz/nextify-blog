package com.nextify.blog.vo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TripShareVO {
    private String shareId;
    private String shareUrl;
    private String sharedAt;
    private Integer expiresInDays;
    private TripPlanVO plan;
}
