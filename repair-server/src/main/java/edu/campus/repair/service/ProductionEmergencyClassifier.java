package edu.campus.repair.service;

import edu.campus.repair.common.dto.EmergencyModels.Result;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 本阶段正式业务数据不得外发，保留既有隔离模型适配器供未来经授权的联调。 */
@Component
@Profile("!emergency-simulation")
public class ProductionEmergencyClassifier {
    /** 无论模型预留配置为何值，当前正式路径均返回无法判断并进入人工核查。 */
    public Result classify(String category, String description) {
        return null;
    }
}
