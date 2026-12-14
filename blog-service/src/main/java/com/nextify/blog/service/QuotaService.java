package com.nextify.blog.service;

import com.nextify.blog.entity.AgentQuota;

public interface QuotaService {

    /**
     * 只读查询当前周期配额快照（未初始化时返回内存默认对象，不写库）
     * @param userId 用户ID
     */
    AgentQuota getMonthlyQuotaSnapshot(Long userId);

    /**
     * 事前只读预检：当前周期是否还有可用余额（不写库、不开事务）
     * @param userId 用户ID
     * */
    boolean hasAvailableQuota(Long userId);

    /**
     * 事后原子记账：累加实际消耗的 token（支持在外部短事务内执行）
     * @param userId 用户ID
     * */
    void consumeTokens(Long userId, Integer tokensUsed);

    /**
     * 检查用户配额是否足够
     * @param userId 用户ID
     * @param tokensNeeded 需要消耗的token数量
     * @return true如果配额足够，否则false
     */
    @Deprecated
    boolean checkAndConsumeQuota(Long userId, Integer tokensNeeded);
}
