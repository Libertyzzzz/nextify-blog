package com.nextify.blog.service;

import com.nextify.blog.dto.TripInsertStopRequest;
import com.nextify.blog.dto.TripPlanRequest;
import com.nextify.blog.dto.TripReplaceStopRequest;
import com.nextify.blog.vo.TripInsertResultVO;
import com.nextify.blog.vo.TripPlanVO;
import com.nextify.blog.vo.TripReplaceStopVO;
import com.nextify.blog.vo.TripShareVO;

public interface TripPlannerService {

    TripPlanVO generatePlan(TripPlanRequest request, String clientIp);

    TripReplaceStopVO replaceStop(TripReplaceStopRequest request, String clientIp);

    TripInsertResultVO insertStop(TripInsertStopRequest request, String clientIp);

    TripShareVO createShare(TripPlanVO plan);

    TripShareVO getShare(String shareId);

    TripPlanVO.TripQuotaVO getQuota(String clientIp);
}
