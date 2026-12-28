package edu.campus.repair.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 正式险情运行阈值；默认人工核查，真实模型及数据外发须分别显式授权。 */
@ConfigurationProperties("emergency.production")
public record ProductionEmergencySettings(@DefaultValue("120") int primarySeconds,
        @DefaultValue("180") int backupSeconds, @DefaultValue("120") int reminderSeconds,
        @DefaultValue("5") int routeSeconds, @DefaultValue("10") int leaseSeconds,
        @DefaultValue("3") int quota, @DefaultValue("60") int windowSeconds,
        @DefaultValue("false") boolean modelEnabled, @DefaultValue("false") boolean externalDataAuthorized) {
    /** 拒绝非正数与明显不合理的时间或配额。 */
    public ProductionEmergencySettings {
        if (primarySeconds < 1 || backupSeconds < 1 || reminderSeconds < 1 || routeSeconds < 1
                || leaseSeconds < 1 || quota < 1 || windowSeconds < 1
                || primarySeconds > 86400 || backupSeconds > 86400 || reminderSeconds > 86400
                || routeSeconds > 60 || leaseSeconds > 120 || quota > 1000 || windowSeconds > 86400) {
            throw new IllegalArgumentException("正式险情配置超出有效范围");
        }
    }
}
