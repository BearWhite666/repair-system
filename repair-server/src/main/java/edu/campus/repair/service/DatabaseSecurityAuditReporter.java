package edu.campus.repair.service;

import edu.campus.repair.common.dto.AuditFailure;
import edu.campus.repair.util.TraceIdUtil;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** 安全失败边界；独立事务连接或提交报错不得改变原始响应。 */
@Service
@RequiredArgsConstructor
public class DatabaseSecurityAuditReporter implements SecurityAuditReporter {
    private static final Logger log = LoggerFactory.getLogger(DatabaseSecurityAuditReporter.class);
    private final DatabaseAuditService database;
    private final Clock clock;
    private long minute = Long.MIN_VALUE;
    private int used;

    /** 记录最小失败摘要，数据库异常只产生无原始载荷的运维提示。 */
    @Override
    public void recordFailure(AuditFailure event) {
        if (!permit()) {
            return;
        }
        try {
            database.appendFailure(event);
        } catch (RuntimeException ex) {
            log.warn("security audit unavailable traceId={} exceptionType={}", TraceIdUtil.current(), ex.getClass().getSimpleName());
        }
    }

    /** 限制拒绝流量的审计写入量，首次超限发出可观察的固定告警。 */
    private synchronized boolean permit() {
        long current = clock.instant().getEpochSecond() / 60;
        if (current != minute) {
            minute = current;
            used = 0;
        }
        if (used >= 120) {
            if (used == 120) {
                log.warn("security audit rate limit reached");
                used++;
            }
            return false;
        }
        used++;
        return true;
    }
}
