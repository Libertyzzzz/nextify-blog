package com.nextify.blog.controller;

import com.nextify.blog.common.Result;
import com.nextify.blog.common.annotaion.PublicApi;
import com.nextify.blog.common.annotaion.RateLimiter;
import com.nextify.blog.dto.TripHotelSearchRequest;
import com.nextify.blog.dto.TripInsertStopRequest;
import com.nextify.blog.dto.TripPlanRequest;
import com.nextify.blog.dto.TripReplaceStopRequest;
import com.nextify.blog.service.HotelPricingService;
import com.nextify.blog.service.TripPlannerService;
import com.nextify.blog.utils.IPUtils;
import com.nextify.blog.vo.TripHotelSearchVO;
import com.nextify.blog.vo.TripInsertResultVO;
import com.nextify.blog.vo.TripPlanVO;
import com.nextify.blog.vo.TripReplaceStopVO;
import com.nextify.blog.vo.TripShareVO;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/trip")
public class TripPlannerController {

    @Resource
    private TripPlannerService tripPlannerService;
    @Resource
    private HotelPricingService hotelPricingService;

    @PublicApi
    @RateLimiter(time = 60, count = 10, message = "Too many hotel searches. Please wait a moment.")
    @PostMapping("/hotels")
    public Result<TripHotelSearchVO> searchHotels(@RequestBody TripHotelSearchRequest request) {
        return Result.success(hotelPricingService.searchAndPredictHotels(request));
    }

    @PublicApi
    @RateLimiter(time = 60, count = 5, message = "Too many route generation requests. Please try again in 1 minute.")
    @PostMapping("/generate")
    public Result<TripPlanVO> generateTripPlan(
            @RequestBody TripPlanRequest request,
            HttpServletRequest httpServletRequest
    ) {
        String ip = IPUtils.getRealIp(httpServletRequest);
        return Result.success(tripPlannerService.generatePlan(request, ip));
    }

    @PublicApi
    @RateLimiter(time = 60, count = 6, message = "Too many stop replacements. Please slow down slightly.")
    @PostMapping("/replace-stop")
    public Result<TripReplaceStopVO> replaceStop(
            @RequestBody TripReplaceStopRequest request,
            HttpServletRequest httpServletRequest
    ) {
        String ip = IPUtils.getRealIp(httpServletRequest);
        return Result.success(tripPlannerService.replaceStop(request, ip));
    }

    @PublicApi
    @RateLimiter(time = 60, count = 4, message = "Too many itinerary edits. Please wait a moment.")
    @PostMapping("/insert-stop")
    public Result<TripInsertResultVO> insertStop(
            @RequestBody TripInsertStopRequest request,
            HttpServletRequest httpServletRequest
    ) {
        String ip = IPUtils.getRealIp(httpServletRequest);
        return Result.success(tripPlannerService.insertStop(request, ip));
    }

    @PublicApi
    @RateLimiter(time = 60, count = 6, message = "Too many share requests. Please wait a moment.")
    @PostMapping("/share")
    public Result<TripShareVO> createShare(@RequestBody TripPlanVO plan) {
        return Result.success(tripPlannerService.createShare(plan));
    }

    @PublicApi
    @GetMapping("/share/{shareId}")
    public Result<TripShareVO> getShare(@PathVariable String shareId) {
        return Result.success(tripPlannerService.getShare(shareId));
    }

    @PublicApi
    @GetMapping("/quota")
    public Result<TripPlanVO.TripQuotaVO> getQuota(HttpServletRequest httpServletRequest) {
        String ip = IPUtils.getRealIp(httpServletRequest);
        return Result.success(tripPlannerService.getQuota(ip));
    }
}
