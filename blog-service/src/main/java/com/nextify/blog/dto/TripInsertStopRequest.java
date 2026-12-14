package com.nextify.blog.dto;

import com.nextify.blog.vo.TripPlanVO;
import lombok.Data;

@Data
public class TripInsertStopRequest {
    private TripPlanVO currentPlan;
    private String desiredPlace;
    /** null 或 0 表示由 AI 自动挑选最顺路的一天；1..N 表示指定融入某天 */
    private Integer targetDay;
    private String companions;
    private String pace;
}
