package edu.campus.repair.service;

import com.fasterxml.jackson.databind.JsonNode;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.TicketReviewData.Availability;
import edu.campus.repair.common.dto.TicketReviewData.Review;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.TicketAcceptanceMapper;
import edu.campus.repair.mapper.TicketReviewMapper;
import java.sql.Timestamp;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 报修人一单一评；评分归属只从真实末次完工记录推导。 */
@Service
@Profile("!emergency-simulation")
@RequiredArgsConstructor
public class TicketReviewService {
    private final TicketReviewMapper mapper;
    private final TicketAcceptanceMapper acceptance;
    private final DispatchRepository dispatch;
    private final Clock clock;

    /** 使用 JSON 节点避免默认数字转换将小数或字符串误作有效星级。 */
    public record Command(JsonNode score, JsonNode comment) { }

    /** 报修人或有效管理员读取；非所有者的管理员不能代评。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Availability findVisible(CurrentUser user, long ticket) {
        if (user == null || !(user.hasRole("REPORTER") || user.hasRole("ADMIN"))) {
            throw denied();
        }
        var state = mapper.ticket(ticket);
        boolean admin = user.hasRole("ADMIN") && dispatch.hasActiveRole(user.id(), "ADMIN");
        if (state == null) {
            throw missing();
        }
        boolean owner = user.hasRole("REPORTER") && state.reporter() == user.id();
        if (!owner && !admin) {
            throw denied();
        }
        Review review = mapper.review(ticket);
        if (review != null || !owner) {
            return new Availability(review, false, null);
        }
        if (!"PENDING_CONFIRM".equals(state.status()) && !"COMPLETED".equals(state.status())) {
            return new Availability(null, false, "工单尚不可评价");
        }
        if (mapper.completion(ticket) == null) {
            return new Availability(null, false, "无法核实最后一次维修完工记录，暂不可评价");
        }
        return new Availability(null, true, null);
    }

    /** 补评取与验收、返工相同的锁，不修改已完成工单的状态和版本。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Review submitAfterCompletion(CurrentUser user, long id, Command command) {
        if (user == null || !user.hasRole("REPORTER")) {
            throw denied();
        }
        var ticket = acceptance.lock(id);
        if (ticket == null) {
            throw missing();
        }
        if (ticket.reporter() != user.id()) {
            throw denied();
        }
        requireUnrated(id);
        if (!"COMPLETED".equals(ticket.status())) {
            throw new BizException(BizCode.CONFLICT, "TICKET_NOT_COMPLETED", "只能补评已完成工单");
        }
        record(id, user.id(), command, Timestamp.from(clock.instant()));
        return mapper.review(id);
    }

    /** 验权且已持有工单锁后调用，先判重复，避免旧轮次掩盖 40902。 */
    void requireUnrated(long ticket) {
        if (mapper.hasReview(ticket)) {
            throw duplicate();
        }
    }

    /** 手动验收的评分必须加入原验收事务，不能由另一事务提交。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordForConfirmation(long ticket, long owner, Command command, Timestamp now) {
        record(ticket, owner, command, now);
    }

    /** 站内只生成内部低分工作项，不向他人发送评分或留言。 */
    private void record(long ticket, long reporter, Command command, Timestamp now) {
        int score = score(command);
        String comment = comment(command.comment());
        var completion = mapper.completion(ticket);
        if (completion == null) {
            throw new BizException(BizCode.CONFLICT, "COMPLETION_UNKNOWN", "无法核实最后一次维修完工记录，暂不可评价");
        }
        long review;
        try {
            review = mapper.insertReview(ticket, reporter, completion, score, comment, now);
        } catch (DuplicateKeyException ex) {
            // 只把同工单唯一约束冲突转换为 40902。其他持久化问题由原事务回滚并向上抛出。
            if (mapper.hasReview(ticket)) {
                throw duplicate();
            }
            throw ex;
        }
        if (score <= 3) {
            mapper.openFollowup(review, now);
        }
        mapper.audit(reporter, "TICKET_REVIEW_CREATED", "TICKET_REVIEW", review, now);
    }

    /** 只有真实 JSON 整数 1 至 5 是分值。 */
    private static int score(Command command) {
        JsonNode score = command == null ? null : command.score();
        if (score == null || !score.isIntegralNumber() || !score.canConvertToInt()
                || score.intValue() < 1 || score.intValue() > 5) {
            throw new BizException(BizCode.VALIDATION, "INVALID_REVIEW_SCORE", "请选择 1 至 5 星整数评分");
        }
        return score.intValue();
    }

    /** 留言选填；以 Unicode 码点计字数，与 utf8mb4 字段一致。 */
    private static String comment(JsonNode raw) {
        if (raw == null || raw.isNull()) {
            return null;
        }
        String value = raw.isTextual() ? raw.textValue().strip() : null;
        if (value == null || value.codePointCount(0, value.length()) > 500) {
            throw new BizException(BizCode.VALIDATION, "INVALID_REVIEW_COMMENT", "评价留言不得超过 500 字");
        }
        return value.isEmpty() ? null : value;
    }

    /** 授权之前不报告评价是否存在。 */
    private static BizException denied() {
        return new BizException(BizCode.FORBIDDEN, "TICKET_REVIEW_DENIED", "无权访问该工单评价");
    }

    /** 保持已有工单不存在的错误语义。 */
    private static BizException missing() {
        return new BizException(BizCode.NOT_FOUND, "TICKET_MISSING", "工单不存在");
    }

    /** 一单一评为明确业务错误，不允许静默覆盖。 */
    private static BizException duplicate() {
        return new BizException(BizCode.DUPLICATE_REVIEW, "DUPLICATE_REVIEW", "该工单已经评价");
    }
}
