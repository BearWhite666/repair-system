package edu.campus.repair.service;

import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** 只供旧非事务路径使用的兼容日志适配器，不声称生成持久审计。 */
@Service
public class LoggingAuditLogService implements AuditLogService {
    private static final Logger log = LoggerFactory.getLogger(LoggingAuditLogService.class);
    private static final Set<String> ACTIONS = Set.of("LOGIN", "LOGOUT", "CHANGE_PASSWORD", "CATEGORY_CREATE",
            "CATEGORY_UPDATE", "CATEGORY_ENABLE", "CATEGORY_DISABLE", "CATEGORY_DELETE");
    private static final Set<String> RESULTS = Set.of("SUCCESS", "FAILURE", "DENIED");

    /** 兼容旧签名，不采集原始 detail 或不在白名单的内容。 */
    @Override
    public void record(String action, Long actorId, String result, String detail) {
        if (action != null && result != null && ACTIONS.contains(action) && RESULTS.contains(result)) {
            log.info("legacy audit action={} actorId={} result={}", action, actorId, result);
        }
    }
}
