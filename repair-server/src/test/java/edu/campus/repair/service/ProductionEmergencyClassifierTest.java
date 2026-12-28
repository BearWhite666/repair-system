package edu.campus.repair.service;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/** 正式分类器不访问真实模型：无需凭证、配置或外部客户端即可直接验证。 */
class ProductionEmergencyClassifierTest {
    /** 当前正式路径仅人工，真实自动模型需另行批准连接。 */
    @Test
    void manualFallbackDoesNotNeedExternalConfiguration() {
        var classifier = new ProductionEmergencyClassifier();
        assertThat(classifier.classify("照明","有异常气味")).isNull();
        assertThat(classifier.classify(null,null)).isNull();
    }
}
