package edu.campus.repair.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/** 派单可执行时间与数据库毫秒精度一致。 */
class DispatchClockPrecisionTest {
    /** 半毫秒以上的时间不得在数据库舍入后晚于本次扫描截止。 */
    @Test
    void dispatchCutoffUsesMillisecondPrecision() {
        Instant now = Instant.parse("2027-01-02T06:00:00.123900Z");
        var service = new DispatchService(null, null, Clock.fixed(now, ZoneOffset.UTC));
        assertThat(service.now().toInstant()).isEqualTo(Instant.parse("2027-01-02T06:00:00.123Z"));
    }
}
