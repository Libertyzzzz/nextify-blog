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
public class TripPlanVO {
    private String destination;
    private String startDate;
    private String tagline;
    private Integer days;
    private Integer nights;
    private TripHotelVO anchorHotel;
    private String budgetSummary;
    private String walkingIntensity;
    private String stayArea;
    private String bestTips;
    private String weatherSource;
    private String region;
    private String currency;
    private Boolean cached;
    private String generatedAt;
    private Integer remainingQuota;
    private TripQuotaVO quota;
    private List<WeatherDayVO> weatherForecasts;
    private List<TripDayVO> itinerary;
    private List<BudgetItemVO> budgetBreakdown;
    private List<String> pitfalls;
    private List<String> packingList;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WeatherDayVO {
        private String date;
        private String dayWeather;
        private String nightWeather;
        private String tempRange;
        private String advice;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TripDayVO {
        private Integer day;
        private String title;
        private String area;
        private String summary;
        private List<TripStopVO> stops;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TripStopVO {
        private String period;
        private String name;
        private String highlight;
        private String transport;
        private String foodTip;
        private String estimatedCost;
        private String distanceFromHotel;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BudgetItemVO {
        private String category;
        private String amount;
        private Integer percent;
        private String note;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TripQuotaVO {
        /** unlimited | token | guest */
        private String mode;
        private Integer dailyLimit;
        private Integer used;
        private Integer remaining;
        private Integer refineDailyLimit;
        private Integer refineUsed;
        private Integer refineRemaining;
        private Long tokenLimit;
        private Long tokenUsed;
        private Long tokenRemaining;

        public TripQuotaVO(
                Integer dailyLimit,
                Integer used,
                Integer remaining,
                Integer refineDailyLimit,
                Integer refineUsed,
                Integer refineRemaining
        ) {
            this.mode = "guest";
            this.dailyLimit = dailyLimit;
            this.used = used;
            this.remaining = remaining;
            this.refineDailyLimit = refineDailyLimit;
            this.refineUsed = refineUsed;
            this.refineRemaining = refineRemaining;
        }

        public TripQuotaVO(Integer dailyLimit, Integer used, Integer remaining) {
            this(dailyLimit, used, remaining, 15, 0, 15);
        }
    }
}
