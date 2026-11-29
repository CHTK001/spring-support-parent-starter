package com.chua.starter.ai.support.manage.service;

import com.chua.starter.ai.support.chat.ModelClientResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Preserves the provider management route cache invalidation timing.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChannelRouteCacheInvalidator {

    /** AI model route cache. */
    private final ModelClientResolver modelClientResolver;

    /**
     * 失效免费渠道路由缓存（提交后执行）。
     *
     * <p>供应商 / 渠道模型的写入会改变「可路由的模型集合」，而
     * {@code ModelClientResolver} 的 {@code routeCache} 默认缓存 5 分钟；
     * 不主动失效时，页面刚保存完开关、免费渠道里却仍是旧清单。</p>
     *
     * <p>调用点都在 {@code @Transactional} 写方法内，这里挂到事务提交之后：
     * 提交前清缓存会被并发请求用旧数据重新填充，等于把陈旧窗口再延长一个 TTL。</p>
     *
     * @param reason 变更原因（日志用）
     */
    public void invalidateRouteCache(String reason) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    doInvalidateRouteCache(reason);
                }
            });
            return;
        }
        doInvalidateRouteCache(reason);
    }

    /**
     * 实际清理两处缓存。
     *
     * @param reason 变更原因（日志用）
     */
    private void doInvalidateRouteCache(String reason) {
        try {
            modelClientResolver.invalidateRouteCache();
        } catch (Exception e) {
            log.debug("[Provider] 清理模型路由缓存失败 reason={} : {}", reason, e.getMessage());
        }
    }
}
