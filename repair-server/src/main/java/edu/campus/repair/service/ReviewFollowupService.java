package edu.campus.repair.service;

import com.fasterxml.jackson.databind.JsonNode;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.TicketReviewData.Followup;
import edu.campus.repair.common.dto.TicketReviewData.FollowupPage;
import edu.campus.repair.common.dto.TicketReviewData.Summary;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.TicketReviewMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 内部回访与真实满意度汇总，由当前有效管理员使用。 */
@Service
@Profile("!emergency-simulation")
@RequiredArgsConstructor
public class ReviewFollowupService {
    private final TicketReviewMapper mapper;
    private final DispatchRepository dispatch;
    private final Clock clock;

    /** 回访版本与管理员填写的结果。 */
    public record CloseCommand(JsonNode version, JsonNode result) { }

    /** 队列与计数在同一快照读取，分页上限与管理端工单列表一致。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public FollowupPage list(CurrentUser user, String status, int page, int size) {
        requireAdmin(user);
        if (!("OPEN".equals(status) || "CLOSED".equals(status)) || page < 1 || size < 1 || size > 50) {
            throw new BizException(BizCode.VALIDATION, "INVALID_REVIEW_FOLLOWUP_QUERY", "请检查回访筛选与分页条件");
        }
        return new FollowupPage(mapper.followups(status, size, (page - 1L) * size), mapper.countFollowups(status));
    }

    /** 以状态及版本条件关闭，竞争者不得覆盖已有结果。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Followup close(CurrentUser user, long id, CloseCommand command) {
        requireAdmin(user);
        JsonNode version = command == null ? null : command.version();
        JsonNode value = command == null ? null : command.result();
        String result = value == null || !value.isTextual() ? "" : value.textValue().strip();
        if (version == null || !version.isIntegralNumber() || !version.canConvertToInt() || version.intValue() < 0) {
            throw new BizException(BizCode.VALIDATION, "INVALID_REVIEW_FOLLOWUP_VERSION", "请刷新回访后操作");
        }
        if (result.isBlank() || result.codePointCount(0, result.length()) > 1000) {
            throw new BizException(BizCode.VALIDATION, "INVALID_REVIEW_FOLLOWUP_RESULT", "请填写 1 至 1000 字的回访结果");
        }
        Timestamp now = Timestamp.from(clock.instant());
        if (!mapper.closeFollowup(id, version.intValue(), user.id(), result, now)) {
            if (mapper.followup(id) == null) {
                throw new BizException(BizCode.NOT_FOUND, "REVIEW_FOLLOWUP_MISSING", "回访任务不存在");
            }
            throw new BizException(BizCode.CONFLICT, "REVIEW_FOLLOWUP_CONFLICT", "回访任务已变化，请刷新后操作");
        }
        mapper.audit(user.id(), "REVIEW_FOLLOWUP_CLOSED", "REVIEW_FOLLOWUP", id, now);
        return mapper.followup(id);
    }

    /** 只有已评价工单进入分母，不将自动结单归为满意。 */
    public Summary summary(CurrentUser user) {
        requireAdmin(user);
        var distribution = new LinkedHashMap<Integer, Long>();
        for (int score = 1; score <= 5; score++) {
            distribution.put(score, 0L);
        }
        long total = 0;
        BigDecimal sum = BigDecimal.ZERO;
        for (var bucket : mapper.distribution()) {
            distribution.put(bucket.score(), bucket.count());
            total += bucket.count();
            sum = sum.add(BigDecimal.valueOf(bucket.count()).multiply(BigDecimal.valueOf(bucket.score())));
        }
        return new Summary(total, total == 0 ? null : sum.divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP),
                distribution);
    }

    /** 角色与当前有效性遵循现行工单管理权限。 */
    private void requireAdmin(CurrentUser user) {
        if (user == null || !user.hasRole("ADMIN") || !dispatch.hasActiveRole(user.id(), "ADMIN")) {
            throw new BizException(BizCode.FORBIDDEN, "REVIEW_FOLLOWUP_DENIED", "仅管理员可查看或处理低分回访");
        }
    }
}
