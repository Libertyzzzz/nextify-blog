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
    private String googleMapsUrl;
    private String bookingUrl;
    private String region;
    private String currency;

    public TripHotelVO(
            String id,
            String name,
            String area,
            String address,
            String location,
            String rating,
            Integer basePricePerNight,
            Integer predictedPricePerNight,
            Integer nights,
            Integer totalHotelCost,
            String priceLevelLabel,
            String priceLevelTone,
            Double priceMultiplier,
            String reason,
            String source,
            String googleMapsUrl,
            String bookingUrl
    ) {
        this.id = id;
        this.name = name;
        this.area = area;
        this.address = address;
        this.location = location;
        this.rating = rating;
        this.basePricePerNight = basePricePerNight;
        this.predictedPricePerNight = predictedPricePerNight;
        this.nights = nights;
        this.totalHotelCost = totalHotelCost;
        this.priceLevelLabel = priceLevelLabel;
        this.priceLevelTone = priceLevelTone;
        this.priceMultiplier = priceMultiplier;
        this.reason = reason;
        this.source = source;
        this.amapUrl = googleMapsUrl;
        this.ctripUrl = bookingUrl;
        this.googleMapsUrl = googleMapsUrl;
        this.bookingUrl = bookingUrl;
        this.region = "global";
        this.currency = "USD";
    }
}
