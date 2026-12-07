package com.nextify.blog.service.impl;

import com.nextify.blog.dto.AgentUsageLogDto;
import com.nextify.blog.entity.AgentUsageLog;
import com.nextify.blog.mapper.AgentUsageLogMapper;
import com.nextify.blog.service.AgentUsageLogService;
import jakarta.annotation.Resource;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class AgentUsageLogServiceImpl implements AgentUsageLogService {

    @Resource
    private AgentUsageLogMapper agentUsageLogMapper;

    @Override
    public int recordUsageLog(AgentUsageLogDto dto) {
        if (dto == null) {
            return 0;
        }
        AgentUsageLog usageLog = new AgentUsageLog();
        BeanUtils.copyProperties(dto, usageLog);
        if (usageLog.getRequestAt() == null) {
            usageLog.setRequestAt(LocalDateTime.now());
        }
        return agentUsageLogMapper.insert(usageLog);
    }
}
