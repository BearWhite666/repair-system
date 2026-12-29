package edu.campus.repair.service;

import edu.campus.repair.mapper.SlaMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** 独立扫描维修时限，不复用险情值班计时器。 */
@Service
@Profile("!emergency-simulation")
@RequiredArgsConstructor
@Slf4j
public class SlaPoller {
    private static final int LIMIT = 50;
    private final Clock clock;
    private final SlaMapper mapper;
    private final SlaService service;

    @Value("${repair.sla.scheduler-enabled:true}")
    private boolean enabled;

    /** 默认按固定间隔处理到期工单；保留停扫描开关用于部署或隔离测试。 */
    @Scheduled(fixedDelayString = "${repair.sla.delay-ms:30000}", initialDelayString = "${repair.sla.initial-ms:30000}")
    public void poll() {
        if (enabled) {
            runBatch();
        }
    }

    /** 逐页读候选 ID，事务失败只影响该单并留给后续轮次，后续单据照常处理。 */
    public void runBatch() {
        Instant cutoff = now();
        SlaMapper.Due dueAfter = null;
        do {
            var due = mapper.due(cutoff, dueAfter, LIMIT);
            for (var item : due) {
                dueAfter = item;
                try {
                    service.markDue(item.id(), cutoff);
                } catch (RuntimeException error) {
                    log.warn("超时升级暂未写入，稍后复查 工单={} ({})", item.id(), error.getClass().getSimpleName());
                }
            }
            if (due.size() < LIMIT) {
                break;
            }
        } while (true);
        long decisionAfter = 0;
        do {
            var decisions = mapper.decisions(decisionAfter, LIMIT);
            for (long id : decisions) {
                decisionAfter = id;
                try {
                    service.decide(id, now());
                } catch (RuntimeException error) {
                    log.warn("超时改派暂未完成，稍后复查 工单={} ({})", id, error.getClass().getSimpleName());
                }
            }
            if (decisions.size() < LIMIT) {
                break;
            }
        } while (true);
    }

    /** 工单期限和调度比较采用同一毫秒精度。 */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }
}
