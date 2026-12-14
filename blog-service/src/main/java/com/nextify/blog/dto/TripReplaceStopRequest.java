package com.nextify.blog.dto;

import lombok.Data;

import java.util.List;

@Data
public class TripReplaceStopRequest {
    private String destination;
    private Integer day;
    private String dayArea;
    private String period;
    private String currentStopName;
    private List<String> excludeNames;
    private String hotelName;
    private String hotelArea;
    private String hotelLocation;
    private String companions;
    private String pace;
    private String weatherHint;
}
