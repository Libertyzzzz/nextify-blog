package com.nextify.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nextify.blog.entity.AgentQuota;
import com.nextify.blog.mapper.AgentQuotaMapper;
import com.nextify.blog.service.QuotaService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;

@Service
@Slf4j
public class QuotaServiceImpl implements QuotaService {

    private static final  Long DEFAULT_QUOTA = 100000L;
    @Resource
    private AgentQuotaMapper agentQuotaMapper;

    @Override
    @Transactional
    public boolean checkAndConsumeQuota(Long userId, Integer tokensNeeded) {
        // 获取当前月份的配额
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime monthStart = now.with(TemporalAdjusters.firstDayOfMonth()).withHour(0).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime monthEnd = now.with(TemporalAdjusters.lastDayOfMonth()).withHour(23).withMinute(59).withSecond(59).withNano(999999999);

        AgentQuota quota = agentQuotaMapper.selectOne(new QueryWrapper<AgentQuota>()
                .eq("user_id", userId)
                .eq("period", "monthly") // 暂时只考虑月度配额
                .between("period_end_at", monthStart, monthEnd) // 查找当前月份的配额
        );

        if (quota == null) {
            // 如果没有找到配额，可以根据业务逻辑创建默认配额或者直接返回不足
            // 这里我们假设默认用户有100000 tokens的月度配额
            quota = new AgentQuota();
            quota.setUserId(userId);
            quota.setPeriod("monthly");
            quota.setQuotaTokens(100000L); // 默认10万tokens
            quota.setUsedTokens(0L);
            quota.setPeriodEndAt(monthEnd);
            quota.setCreatedAt(now);
            quota.setUpdatedAt(now);
            agentQuotaMapper.insert(quota);
        }

        if (quota.getUsedTokens() + tokensNeeded > quota.getQuotaTokens()) {
            return false; // 配额不足
        }

        // 消耗配额
        quota.setUsedTokens(quota.getUsedTokens() + tokensNeeded);
        quota.setUpdatedAt(now);
        agentQuotaMapper.updateById(quota);

        return true;
    }

    @Override
    public AgentQuota getMonthlyQuotaSnapshot(Long userId) {
        if (userId == null) {
            return null;
        }
        AgentQuota quota = findMonthlyQuota(userId);
        if (quota != null) {
            return quota;
        }
        AgentQuota snapshot = new AgentQuota();
        snapshot.setUserId(userId);
        snapshot.setPeriod("monthly");
        snapshot.setQuotaTokens(DEFAULT_QUOTA);
        snapshot.setUsedTokens(0L);
        return snapshot;
    }

    @Override
    public boolean hasAvailableQuota(Long userId) {
        AgentQuota quota = findMonthlyQuota(userId);
        if(quota == null){
            log.info("the user use firstly, quota = {}" , DEFAULT_QUOTA);
            return true;
        }
        return quota.getUsedTokens() < quota.getQuotaTokens();
    }

    @Override
    public void consumeTokens(Long userId, Integer tokensUsed) {
        if(tokensUsed == null || tokensUsed <= 0)
            return;
        AgentQuota quota = findMonthlyQuota(userId);
        if(quota == null){
            log.info("the user use firstly, initialize quota = {}" , DEFAULT_QUOTA);
            AgentQuota entity = new AgentQuota();
            entity.setUserId(userId);
            entity.setQuotaTokens(DEFAULT_QUOTA);
            entity.setUsedTokens((long)tokensUsed);
            entity.setUpdatedAt(LocalDateTime.now());
            entity.setCreatedAt(LocalDateTime.now());
            entity.setPeriod("monthly") ;
            entity.setPeriodEndAt(YearMonth.now()
                .atEndOfMonth()
                .atTime(23, 59, 59));
            agentQuotaMapper.insert(entity);
        }else{
            agentQuotaMapper.update(null, new LambdaUpdateWrapper<AgentQuota>()
                .eq(AgentQuota::getId, quota.getId())
                .setSql("used_tokens = IFNULL(used_tokens, 0) + " + tokensUsed)
                .set(AgentQuota::getUpdatedAt, LocalDateTime.now()));
        }
    }


    private AgentQuota findMonthlyQuota(Long userId){

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime monthStart = now.with(TemporalAdjusters.firstDayOfMonth()).withHour(0).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime monthEnd = now.with(TemporalAdjusters.lastDayOfMonth()).withHour(23).withMinute(59).withSecond(59).withNano(999999999);
        return agentQuotaMapper.selectOne(new QueryWrapper<AgentQuota>()
            .eq("user_id", userId)
            .eq("period", "monthly") // 暂时只考虑月度配额
            .between("period_end_at", monthStart, monthEnd) // 查找当前月份的配额
        );
    }

}
