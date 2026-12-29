package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.TicketAcceptanceMapper;
import edu.campus.repair.mapper.TicketAcceptanceMapper.Ticket;
import edu.campus.repair.mapper.FileAttachmentMapper;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 原报修人确认、返工及待确认工单超时结单。 */
@Service
@Profile("!emergency-simulation")
@RequiredArgsConstructor
@Slf4j
public class TicketAcceptanceService {
    private static final Duration CONFIRMATION_WINDOW = Duration.ofHours(360);
    private static final int BATCH_SIZE = 100;
    private final TicketAcceptanceMapper mapper;
    private final FileAttachmentMapper files;
    private final FileStorageService storage;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final TicketReviewService reviews;

    @Value("${ticket.acceptance.scheduler-enabled:true}")
    private boolean schedulerEnabled;

    /** 手动验收轮次与可选评价；旧客户端只传版本时行为不变。 */
    public record Confirmation(Integer version, TicketReviewService.Command review) { }

    /** 退回时提交轮次以及完成情况未达到要求的原因。 */
    public record Rework(Integer version, String reason, List<String> photoIds) { }

    /** 在当前有效验收轮次暂存返工照片，事务回滚时删除新文件。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = IOException.class)
    public Map<String,String> upload(CurrentUser user, long id, int version, MultipartFile file) throws IOException {
        requirePending(user, id, version);
        return storage.uploadRework(user.id(), id, version, file);
    }

    /** 操作成功后返回新的状态和版本。 */
    public record Result(String status, int version) { }

    /** 从本轮实际维修完成的时刻起经过 360 小时。 */
    static Timestamp deadline(Timestamp completed) {
        return Timestamp.from(completed.toInstant().plus(CONFIRMATION_WINDOW));
    }

    /** 原报修人手动验收通过。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result confirm(CurrentUser user, long id, Confirmation command) {
        Ticket ticket = lockOwned(user, id);
        TicketReviewService.Command review = command == null ? null : command.review();
        if (review != null) {
            reviews.requireUnrated(id);
        }
        validatePending(ticket, command == null ? null : command.version());
        Timestamp now = Timestamp.from(clock.instant());
        if (!mapper.confirm(ticket, now, false)) {
            throw conflict();
        }
        mapper.log(id, user.id(), "TICKET_CONFIRMED", "COMPLETED", now, "报修人已确认验收");
        mapper.notifyConfirmation(ticket, now, false);
        if (review != null) {
            reviews.recordForConfirmation(id, user.id(), review, now);
        }
        return new Result("COMPLETED", ticket.version() + 1);
    }

    /** 原报修人退回工单给本轮受派维修工。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result rework(CurrentUser user, long id, Rework command) {
        Ticket ticket = requirePending(user, id, command == null ? null : command.version());
        String reason = command.reason() == null ? "" : command.reason().strip();
        if (reason.isBlank() || reason.length() > 500) {
            throw new BizException(BizCode.VALIDATION, "INVALID_TICKET_ACCEPTANCE", "请填写 1 至 500 字的返工原因");
        }
        List<String> requested = command.photoIds() == null ? List.of() : command.photoIds();
        if (requested.size() > 3 || requested.stream().anyMatch(java.util.Objects::isNull)) {
            throw new BizException(BizCode.VALIDATION, "REWORK_PHOTO_INVALID", "最多上传3张返工照片");
        }
        var photos = requested.stream().map(DispatchWorkerService::id).sorted().toList();
        if (photos.stream().distinct().count() != photos.size()) {
            throw new BizException(BizCode.VALIDATION, "REWORK_PHOTO_INVALID", "返工照片不得重复");
        }
        if (!mapper.rework(ticket)) {
            throw conflict();
        }
        Timestamp now = Timestamp.from(clock.instant());
        long log = mapper.log(id, user.id(), "TICKET_REWORK_REQUESTED", "PROCESSING", now, reason);
        for (long photo : photos) {
            if (files.bindRework(photo, user.id(), id, ticket.version(), log, now.toInstant()) != 1) {
                throw new BizException(BizCode.VALIDATION, "REWORK_PHOTO_INVALID", "返工照片已失效，请重新选择");
            }
        }
        mapper.notifyWorker(ticket, now);
        return new Result("PROCESSING", ticket.version() + 1);
    }

    /** 调度可关闭，便于隔离验证。 */
    @Scheduled(fixedDelayString = "${ticket.acceptance.delay-ms:60000}",
            initialDelayString = "${ticket.acceptance.initial-delay-ms:60000}")
    public void poll() {
        if (schedulerEnabled) {
            confirmExpired();
        }
    }

    /** 执行一批到期扫描，每张工单以独立事务结单。 */
    public int confirmExpired() {
        Timestamp cutoff = Timestamp.from(clock.instant());
        int confirmed = 0;
        for (long id : mapper.due(cutoff, BATCH_SIZE)) {
            try {
                if (Boolean.TRUE.equals(transactions.execute(tx -> autoConfirm(id, cutoff)))) {
                    confirmed++;
                }
            } catch (RuntimeException ex) {
                log.error("自动验收失败，工单 ID={}", id, ex);
            }
        }
        return confirmed;
    }

    /** 持锁核对当前轮次，避免批次读取后工单返工或改变到期时间。 */
    private boolean autoConfirm(long id, Timestamp cutoff) {
        Ticket ticket = mapper.lock(id);
        if (ticket == null || !"PENDING_CONFIRM".equals(ticket.status()) || ticket.dueAt() == null
                || ticket.dueAt().after(cutoff)) {
            return false;
        }
        Timestamp now = Timestamp.from(clock.instant());
        if (!mapper.confirm(ticket, now, true)) {
            return false;
        }
        mapper.log(id, null, "TICKET_AUTO_CONFIRMED", "COMPLETED", now, "维修完成后满 15 天，系统自动确认");
        mapper.notifyConfirmation(ticket, now, true);
        return true;
    }

    /** 每个写入口校验当前原报修人、状态与验收轮次。 */
    private Ticket requirePending(CurrentUser user, long id, Integer version) {
        Ticket ticket = lockOwned(user, id);
        validatePending(ticket, version);
        return ticket;
    }

    /** 获取与返工和自动确认共用的行锁，在披露评价前校验归属。 */
    private Ticket lockOwned(CurrentUser user, long id) {
        if (user == null || !user.hasRole("REPORTER")) {
            throw denied();
        }
        Ticket ticket = mapper.lock(id);
        if (ticket == null) {
            throw new BizException(BizCode.NOT_FOUND, "TICKET_MISSING", "工单不存在");
        }
        if (ticket.reporter() != user.id()) {
            throw denied();
        }
        return ticket;
    }

    /** 复核状态和轮次，原返工与不打分的确认沿用既有错误语义。 */
    private static void validatePending(Ticket ticket, Integer version) {
        if (version == null || version < 0) {
            throw new BizException(BizCode.VALIDATION, "INVALID_TICKET_ACCEPTANCE", "请刷新工单后验收");
        }
        if (!"PENDING_CONFIRM".equals(ticket.status()) || ticket.version() != version) {
            throw conflict();
        }
    }

    /** 统一返回归属及角色错误。 */
    private static BizException denied() {
        return new BizException(BizCode.FORBIDDEN, "TICKET_DENIED", "仅原报修人可以验收工单");
    }

    /** 提示客户端读取最新状态与轮次。 */
    private static BizException conflict() {
        return new BizException(BizCode.CONFLICT, "TICKET_ACCEPTANCE_CONFLICT", "工单验收状态已变化，请刷新后操作");
    }
}
