package com.nextify.blog.service;

import com.nextify.blog.dto.TripHotelSearchRequest;
import com.nextify.blog.vo.TripHotelSearchVO;

public interface HotelPricingService {

    TripHotelSearchVO searchAndPredictHotels(TripHotelSearchRequest request);
}
