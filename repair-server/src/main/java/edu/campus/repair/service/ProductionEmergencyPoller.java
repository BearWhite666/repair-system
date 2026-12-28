package edu.campus.repair.service;

import edu.campus.repair.common.dto.EmergencyModels.Result;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import lombok.extern.slf4j.Slf4j;

/** 分流网络等待与主备计时独立执行；数据库租约支持多实例和重启恢复。 */
@Service
@Profile("!emergency-simulation")
@Slf4j
public class ProductionEmergencyPoller {
    private final ProductionEmergencyService service;
    private final ProductionEmergencyClassifier classifier;
    private final boolean enabled;
    private final ThreadPoolExecutor modelExecutor = new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,
            new SynchronousQueue<>(), runnable -> {
                Thread thread = new Thread(runnable,"emergency-model-worker");
                thread.setDaemon(true);
                return thread;
            });

    /** 生产定时入口可独立关闭；测试使用同步单轮方法，不启动后台服务。 */
    public ProductionEmergencyPoller(ProductionEmergencyService service,ProductionEmergencyClassifier classifier,
                                     @Value("${emergency.production.scheduler-enabled:true}") boolean enabled) {
        this.service = service;
        this.classifier = classifier;
        this.enabled = enabled;
    }

    /** 分流提交到有界专用执行器；无可用线程时保留数据库待处理状态。 */
    @Scheduled(fixedDelayString = "${emergency.production.poll-ms:1000}",initialDelayString = "${emergency.production.initial-ms:1000}")
    public void pollRoutes() {
        if (enabled) {
            runAsyncRoutes();
        }
    }

    /** 提交锁外分流任务；独立测试可在定时关闭时通过实际有界执行器验证饱和。 */
    public void runAsyncRoutes() {
        for (long id : service.routing()) {
            try {
                modelExecutor.execute(() -> route(id));
            } catch (RejectedExecutionException busy) {
                return;
            }
        }
    }

    /** 主备、换班及提醒不等待模型 HTTP 请求。 */
    @Scheduled(fixedDelayString = "${emergency.production.poll-ms:1000}",initialDelayString = "${emergency.production.initial-ms:1000}")
    public void pollDuty() {
        if (enabled) {
            runDuty();
        }
    }

    /** 独立测试可同步执行单轮分流，调用的仍是实际事务入口。 */
    public void runRoutes() {
        for (long id : service.routing()) {
            route(id);
        }
    }

    /** 独立测试可同步执行单轮责任扫描。 */
    public void runDuty() {
        expireRouting();
        long cursor = 0;
        while (true) {
            var ids = service.dutyPage(cursor);
            for (long id : ids) {
                cursor = id;
                try {
                    service.advanceDuty(id);
                } catch (RuntimeException failure) {
                    log.error("正式险情责任处理失败 caseId={} ({})",id,failure.getClass().getSimpleName());
                }
            }
            if (ids.size() < 100) {
                return;
            }
        }
    }

    private void expireRouting() {
        long cursor = 0;
        while (true) {
            var ids = service.expiredRouting(cursor);
            for (long id : ids) {
                cursor = id;
                try {
                    service.expireRoute(id);
                } catch (RuntimeException failure) {
                    log.error("正式险情超时事务失败 caseId={} ({})",id,failure.getClass().getSimpleName());
                }
            }
            if (ids.size() < 100) {
                return;
            }
        }
    }

    private void route(long id) {
        try {
            var work = service.claimRoute(id);
            if (work != null) {
                Result result;
                try {
                    result = classifier.classify(work.category(),work.description());
                } catch (RuntimeException failure) {
                    result = null;
                }
                service.consume(work,result);
            }
        } catch (RuntimeException failure) {
            log.error("正式险情分流事务失败 caseId={} ({})",id,failure.getClass().getSimpleName());
        }
    }

    /** 应用关闭时停止本服务创建的工作线程，不影响其他业务执行器。 */
    @PreDestroy
    public void shutdown() {
        modelExecutor.shutdownNow();
    }
}
