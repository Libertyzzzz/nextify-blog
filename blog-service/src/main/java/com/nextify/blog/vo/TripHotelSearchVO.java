package com.nextify.blog.vo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TripHotelSearchVO {
    private String destination;
    private String startDate;
    private Integer days;
    private Integer nights;
    private String seasonBadge;
    private String seasonTone;
    private String priceNote;
    private List<TripHotelVO> hotels;
    private String region;
    private String currency;
}
