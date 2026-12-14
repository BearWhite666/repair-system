package edu.campus.repair.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 审计日志的临时实现：写结构化日志，审计表由 log 功能补齐。
 */
@Service
public class LoggingAuditLogService implements AuditLogService {
    private static final Logger log = LoggerFactory.getLogger(LoggingAuditLogService.class);

    /**
     * 写一条结构化审计日志。
     *
     * @param action 动作
     * @param actorId 操作人 ID
     * @param result 结果
     * @param detail 详情
     */
    @Override
    public void record(String action, Long actorId, String result, String detail) {
        log.info("audit action={} actorId={} result={} detail={}", action, actorId, result, detail);
    }
}