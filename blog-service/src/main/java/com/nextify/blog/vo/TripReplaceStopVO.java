package com.nextify.blog.vo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TripReplaceStopVO {
    private TripPlanVO.TripStopVO stop;
    private Integer remainingRefineQuota;
    private TripPlanVO.TripQuotaVO quota;

    public TripReplaceStopVO(TripPlanVO.TripStopVO stop, Integer remainingRefineQuota) {
        this.stop = stop;
        this.remainingRefineQuota = remainingRefineQuota;
    }
}
