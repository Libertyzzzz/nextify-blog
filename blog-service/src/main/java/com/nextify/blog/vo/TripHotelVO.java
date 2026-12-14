package com.nextify.blog.vo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TripHotelVO {
    private String id;
    private String name;
    private String area;
    private String address;
    private String location;
    private String rating;
    private Integer basePricePerNight;
    private Integer predictedPricePerNight;
    private Integer nights;
    private Integer totalHotelCost;
    private String priceLevelLabel;
    private String priceLevelTone;
    private Double priceMultiplier;
    private String reason;
    private String source;
    private String amapUrl;
    private String ctripUrl;
}
