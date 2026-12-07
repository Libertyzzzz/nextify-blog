package com.nextify.blog.service;

import com.nextify.blog.dto.AgentUsageLogDto;

public interface AgentUsageLogService {

    /**
     * 写入用量审计日志
     *
     * @param dto 用量审计日志参数
     * @return 影响行数
     */
    int recordUsageLog(AgentUsageLogDto dto);
}
