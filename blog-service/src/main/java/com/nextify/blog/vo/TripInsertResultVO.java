package com.nextify.blog.vo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TripInsertResultVO {
    private TripPlanVO plan;
    private Integer insertedDay;
    private String insertedStopName;
    private String adjustmentNote;
    private Integer remainingRefineQuota;
    private TripPlanVO.TripQuotaVO quota;

    public TripInsertResultVO(
            TripPlanVO plan,
            Integer insertedDay,
            String insertedStopName,
            String adjustmentNote,
            Integer remainingRefineQuota
    ) {
        this.plan = plan;
        this.insertedDay = insertedDay;
        this.insertedStopName = insertedStopName;
        this.adjustmentNote = adjustmentNote;
        this.remainingRefineQuota = remainingRefineQuota;
    }
}
