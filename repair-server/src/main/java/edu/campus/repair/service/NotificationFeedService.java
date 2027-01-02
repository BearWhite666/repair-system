package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.NotificationFeedModels.Change;
import edu.campus.repair.common.dto.NotificationFeedModels.Changes;
import edu.campus.repair.common.dto.NotificationFeedModels.Dismissal;
import edu.campus.repair.common.dto.NotificationFeedModels.Feed;
import edu.campus.repair.common.dto.NotificationFeedModels.FeedChanged;
import edu.campus.repair.common.dto.NotificationFeedModels.Notice;
import edu.campus.repair.common.dto.NotificationFeedModels.ReadAll;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.NotificationFeedMapper;
import edu.campus.repair.mapper.TicketChatMapper;
import edu.campus.repair.mapper.TaskRequestMapper;
import edu.campus.repair.mapper.NotificationFeedMapper.Row;
import edu.campus.repair.mapper.NotificationFeedMapper.Dismissible;
import edu.campus.repair.util.NotificationCursorTokens;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 本人通知是数据库里的持久状态，实时提示不是权威列表，也不代表业务操作。 */
@Service
@RequiredArgsConstructor
public class NotificationFeedService {
    private final NotificationFeedMapper mapper;
    private final TicketChatMapper chats;
    private final TaskRequestMapper taskRequests;
    private final EmergencyNoticeAccess emergencyAccess;
    private final DispatchRepository dispatch;
    private final NotificationCursorTokens tokens;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    @Value("${notification.feed.retention-days:7}")
    private int retentionDays;

    /** 保留旧列表的数据结构和险情独立统计语义。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Map<String, Object> legacy(CurrentUser user, boolean emergencyOnly) {
        var rows = mapper.legacy(user.id(), emergencyOnly).stream().map(row -> legacyRow(user, row)).toList();
        return Map.of("items", rows, "unread", mapper.unread(user.id(), emergencyOnly));
    }

    /** 旧接口字段形状不变，但调用同一权限投影，不能作为失权历史元数据的旁路。 */
    private Map<String, Object> legacyRow(CurrentUser user, Row row) {
        Notice permitted = view(user, row);
        Map<String, Object> item = new LinkedHashMap<>(Map.of("id", text(row.id()), "type", row.type(),
                "createdAt", row.createdAt(), "read", row.readAt() != null));
        item.put("ticketId", permitted.ticketId());
        item.put("ticketNo", permitted.ticketNo());
        if (permitted.caseId() != null) {
            item.put("caseId", permitted.caseId());
        }
        return item;
    }

    /** 同一读取事务内生成本人列表和快照边界；分页也以签发边界为准。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Feed feed(CurrentUser user, int limit, String pageToken) {
        requireLimit(limit);
        var bound = pageToken == null
                ? new NotificationCursorTokens.Bounds(mapper.revision(user.id()), null)
                : tokens.read(pageToken, user.id(), true);
        var rows = mapper.page(user.id(), bound.through(), bound.before(), limit + 1);
        var items = rows.stream().limit(limit).map(row -> view(user, row)).toList();
        String next = rows.size() > limit ? tokens.issue(user.id(), bound.through(), rows.get(limit - 1).seq()) : null;
        int unread = mapper.unread(user.id(), false);
        return new Feed(items, unread, text(bound.through()), tokens.issue(user.id(), bound.through(), null), next,
                true, mapper.readCount(user.id(), bound.through()), true, true);
    }

    /** 变更按提交顺序、有界补拉，旧客户端跨隐去版本时通过完整重建而非忽略新事件。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Changes changes(CurrentUser user, String rawAfter, int limit, boolean supportsHidden) {
        requireLimit(limit);
        long after = cursor(rawAfter);
        long current = mapper.revision(user.id());
        int unread = mapper.unread(user.id(), false);
        int readCount = mapper.readCount(user.id(), current);
        if (after == current) {
            return new Changes(List.of(), unread, text(current), false, false, readCount);
        }
        var rows = mapper.changes(user.id(), after, limit + 1, cutoff());
        long expect = after;
        for (var row : rows) {
            if (row.rev() != ++expect) {
                return reset(current, unread, readCount);
            }
        }
        if (after > current || (rows.size() <= limit && expect != current)) {
            return reset(current, unread, readCount);
        }
        List<Change> items = new java.util.ArrayList<>();
        for (var diff : rows.stream().limit(limit).toList()) {
            if ("HIDDEN".equals(diff.kind())) {
                if (!supportsHidden || diff.noticeId() == null || diff.hiddenCreatedSeq() == null) {
                    return reset(current, unread, readCount);
                }
                items.add(new Change(text(diff.rev()), diff.kind(), text(diff.noticeId()), null, null,
                        text(diff.hiddenCreatedSeq())));
                continue;
            }
            var notice = diff.noticeId() == null ? null : mapper.notice(user.id(), diff.noticeId())
                    .map(row -> view(user, row)).orElse(null);
            if (diff.noticeId() != null && notice == null) {
                // 新客户端继续应用后续隐去墓碑；旧客户端不能解释该缺行，强制重建。
                if (!supportsHidden || mapper.dismissalOwned(user.id(), diff.noticeId())
                        .filter(Dismissible::hidden).isEmpty()) {
                    return reset(current, unread, readCount);
                }
            }
            items.add(new Change(text(diff.rev()), diff.kind(), text(diff.noticeId()), text(diff.throughSeq()), notice, null));
        }
        return new Changes(items, unread, items.get(items.size() - 1).revision(), rows.size() > limit, false, readCount);
    }

    /** 保留权威计数并明确提示丢弃旧快照。 */
    private Changes reset(long current, int unread, int readCount) {
        return new Changes(List.of(), unread, text(current), false, true, readCount);
    }

    /** 兼容旧客户端；重复标读不生成新变化。 */
    @Transactional
    public void markRead(long id, long receiver) {
        markRead(id, receiver, null);
    }

    /** 在收件人锁内核验点击时的代际，避免自动标读后来重开的同一条补报。 */
    @Transactional
    public void markRead(long id, long receiver, String createdSeq) {
        Long expected = createdSeq == null ? null : cursor(createdSeq);
        if (expected != null && expected <= 0) {
            throw invalidQuery();
        }
        long version = mapper.lock(receiver);
        if (expected != null) {
            var row = mapper.lockedOwned(receiver, id).filter(item -> !item.hidden()).orElseThrow(() ->
                    new BizException(BizCode.NOT_FOUND, "NOTIFICATION_NOT_FOUND", "通知不存在"));
            if (row.seq() != expected) {
                throw new BizException(BizCode.CONFLICT, "NOTICE_GENERATION_CHANGED", "通知已更新，请刷新后重试");
            }
        }
        if (mapper.read(receiver, id, now(), version + 1) == 1) {
            change(receiver, version + 1, "READ", id, null);
        } else if (mapper.notice(receiver, id).isEmpty()) {
            throw new BizException(BizCode.NOT_FOUND, "NOTIFICATION_NOT_FOUND", "通知不存在");
        }
    }

    /** 按服务器签发的点击前快照标记，不影响其后任何新到或重开的行。 */
    @Transactional
    public ReadAll readAll(long receiver, String snapshotToken) {
        long through = tokens.read(snapshotToken, receiver, false).through();
        long revision = mapper.lock(receiver);
        if (through > revision) {
            throw new BizException(BizCode.VALIDATION, "NOTICE_SNAPSHOT_INVALID", "通知列表已过期，请刷新后重试");
        }
        int affected = mapper.readAll(receiver, through, now(), revision + 1);
        if (affected > 0) {
            change(receiver, ++revision, "READ_THROUGH", null, through);
        }
        return new ReadAll(affected, mapper.unread(receiver, false), text(revision));
    }

    /** 单条隐去只接受本人当前代际的已读通知；相同代际重复提交不产生任何版本或审计。 */
    @Transactional
    public Dismissal dismiss(long receiver, long id, String createdSeq) {
        long generation = cursor(createdSeq);
        if (generation <= 0) {
            throw invalidQuery();
        }
        long revision = mapper.lock(receiver);
        var row = mapper.lockedOwned(receiver, id).orElseThrow(() ->
                new BizException(BizCode.NOT_FOUND, "NOTIFICATION_NOT_FOUND", "通知不存在"));
        if (row.seq() != generation) {
            throw new BizException(BizCode.CONFLICT, "NOTICE_GENERATION_CHANGED", "通知已更新，请刷新后重试");
        }
        if (row.hidden()) {
            return dismissalResult(receiver, 0, revision);
        }
        if (!row.read() || row.readSeq() == null) {
            throw new BizException(BizCode.CONFLICT, "NOTICE_NOT_READ", "只能清除已读通知");
        }
        hide(receiver, row, ++revision);
        finishDismissal(receiver, revision);
        return dismissalResult(receiver, 1, revision);
    }

    /** 跨分页清除全部已读，排除点击后新读、新到或真实补报重开的通知。 */
    @Transactional
    public Dismissal clearRead(long receiver, String snapshotToken) {
        long through = tokens.read(snapshotToken, receiver, false).through();
        long revision = mapper.lock(receiver);
        if (through > revision) {
            throw new BizException(BizCode.VALIDATION, "NOTICE_SNAPSHOT_INVALID", "通知列表已过期，请刷新后重试");
        }
        var rows = mapper.dismissible(receiver, through);
        for (var row : rows) {
            hide(receiver, row, ++revision);
        }
        if (!rows.isEmpty()) {
            finishDismissal(receiver, revision);
        }
        return dismissalResult(receiver, rows.size(), revision);
    }

    /** 在本人锁内原子记录软删除、持久审计及该隐去代际的增量。 */
    private void hide(long receiver, Dismissible row, long revision) {
        Timestamp now = now();
        if (mapper.hide(receiver, row, revision, now) != 1) {
            throw new BizException(BizCode.CONFLICT, "NOTICE_GENERATION_CHANGED", "通知已更新，请刷新后重试");
        }
        mapper.auditHide(receiver, row, revision, now);
        mapper.recordHidden(receiver, revision, row, now);
    }

    /** 一次提交只需广播最高已提交水位，全部变化仍可逐条有序读取。 */
    private void finishDismissal(long receiver, long revision) {
        mapper.revision(receiver, revision);
        events.publishEvent(new FeedChanged(receiver, revision));
    }

    /** 整个有效通知合集的两个权威计数，包括跨分页的当前已读。 */
    private Dismissal dismissalResult(long receiver, int affected, long revision) {
        return new Dismissal(affected, mapper.unread(receiver, false), mapper.readCount(receiver, revision), text(revision));
    }

    /** Outbox 已持有原始记录锁，复用一个本人事务和业务幂等键持久化。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean persist(long receiver, long ticket, String eventKey, String type, Timestamp eventAt, Long caseId) {
        long rev = mapper.lock(receiver);
        if (mapper.idForEvent(receiver, eventKey).isPresent()) {
            return false;
        }
        // 周期提醒仍完整经过原 Outbox；界面仅保留每个收件人每个险情的最新通知代际。
        if ("EMERGENCY_UNCLAIMED".equals(type) && caseId != null) {
            var existing = mapper.latestUnclaimed(receiver, caseId);
            if (existing.isPresent()) {
                long id = existing.orElseThrow();
                if (mapper.refreshUnclaimed(receiver, id, caseId, eventAt, rev + 1) == 1) {
                    change(receiver, rev + 1, "CREATED", id, null);
                    return true;
                }
                return false;
            }
        }
        mapper.insert(receiver, ticket, eventKey, type, eventAt, caseId, rev + 1);
        long id = mapper.idForEvent(receiver, eventKey).orElseThrow();
        change(receiver, rev + 1, "CREATED", id, null);
        return true;
    }

    /** 仅新一次补报业务在现有合并窗口内调用；事件重投绝不走这里。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reopenSupplement(long receiver, String eventKey) {
        long rev = mapper.lock(receiver);
        mapper.idForEvent(receiver, eventKey).ifPresent(id -> {
            if (mapper.reopenSupplement(receiver, id, rev + 1) == 1) {
                change(receiver, rev + 1, "CREATED", id, null);
            }
        });
    }

    /** 按保留窗口有界清理变化，不删除通知或改变已读状态。 */
    @Scheduled(fixedDelayString = "${notification.feed.prune-delay-ms:3600000}",
            initialDelayString = "${notification.feed.prune-initial-delay-ms:3600000}")
    @Transactional
    public void prune() {
        mapper.prune(cutoff());
    }

    /** 权限被撤销的旧提醒只保留该收件人已收到的提醒，不再暴露标题或普通工单目标。 */
    private Notice view(CurrentUser user, Row row) {
        boolean reporter = user.hasRole("REPORTER") && user.id() == row.reporter();
        boolean worker = user.hasRole("WORKER") && (Objects.equals(user.id(), row.assignee())
                || row.collaborator());
        boolean admin = emergencyAccess.isAdmin(user);
        boolean caseAccessible = row.caseId() != null && emergencyAccess.canRead(user, row.caseId(), row.ticketId());
        String target = switch (row.type()) {
            case "DISPATCH_PENDING", "TASK_REQUEST_CREATED", "TASK_RETURNED" -> admin ? "ADMIN_DISPATCH" : "NONE";
            case "TASK_REQUEST_APPROVED", "TASK_REQUEST_REJECTED" ->
                worker && !user.hasRole("ADMIN") ? "WORKER_TASK" : "NONE";
            case "DISPATCH_ASSIGNED", "TICKET_REWORK_REQUESTED", "TICKET_CONFIRMED" -> worker ? "WORKER_TASK" : "NONE";
            case "REPAIR_COMPLETED" -> reporter ? "USER_ORDER" : "NONE";
            case "TICKET_AUTO_CONFIRMED" -> reporter ? "USER_ORDER" : (worker ? "WORKER_TASK" : "NONE");
            case "CHAT_MESSAGE" -> chatTarget(user, row.ticketId());
            case "SLA_OVERDUE" -> admin ? "ADMIN_TICKET" : currentSlaWorker(user, row) ? "WORKER_TASK" : "NONE";
            case "SLA_NO_CANDIDATE" -> admin ? "ADMIN_TICKET" : "NONE";
            default -> caseAccessible ? "EMERGENCY_CASE" : "NONE";
        };
        // 值班授权只开放事件深链；普通工单标题和编号仍需要独立工单权限。
        // 已失去事件责任的收件人即使仍是维修负责人，也不从旧险情通知继续取得事件信息。
        boolean scoped = row.caseId() != null ? caseAccessible && (reporter || worker || admin)
                : routeScoped(row) ? !"NONE".equals(target) : reporter || worker || admin;
        // 原事件键可能编码工单或险情编号；失权时用本人通知行的稳定、不含目标的占位键。
        String eventKey = scoped && (row.caseId() == null || caseAccessible) ? row.eventKey() : "notice:" + row.id();
        return new Notice(text(row.id()), eventKey, row.type(), row.createdAt(), row.readAt(),
                scoped ? text(row.ticketId()) : null, caseAccessible ? text(row.caseId()) : null,
                target, text(row.seq()), scoped ? row.ticketNo() : null, scoped ? row.title() : null,
                "WORKER_TASK".equals(target) ? rejectionReason(user.id(), row) : null);
    }

    /** 自动改派后只保留旧提醒记录，不再提供其工单信息或跳转。 */
    private static boolean routeScoped(Row row) {
        String type = row.type();
        return "CHAT_MESSAGE".equals(type) || "SLA_OVERDUE".equals(type) || "SLA_NO_CANDIDATE".equals(type)
                || ("TASK_REASSIGNED_AWAY".equals(type) && row.eventKey().startsWith("sla:reassign:"));
    }

    /** 超时责任提醒仅对在用的当前维修负责人提供工单跳转。 */
    private boolean currentSlaWorker(CurrentUser user, Row row) {
        return user.hasRole("WORKER") && !user.hasRole("ADMIN") && Objects.equals(user.id(), row.assignee())
                && dispatch.hasActiveRole(user.id(), "WORKER");
    }

    /** 仅驳回原接收人且仍授权所在工单时返回此具体申请的原因。 */
    private String rejectionReason(long worker, Row row) {
        if (!"TASK_REQUEST_REJECTED".equals(row.type())
                || !row.eventKey().matches("task-request:[1-9][0-9]{0,18}:rejected")) {
            return null;
        }
        String raw = row.eventKey().split(":")[1];
        try {
            return taskRequests.rejection(Long.parseLong(raw), row.ticketId(), worker);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** 聊天目标和正文、附件均用同一当前真实参与角色，不复用通用工单管理员查看权。 */
    private String chatTarget(CurrentUser user, long ticket) {
        if (user.hasRole("ADMIN")) {
            return "NONE";
        }
        return chats.participants(ticket).stream().filter(p -> p.id() == user.id() && user.hasRole(p.role()))
                .map(p -> "REPORTER".equals(p.role()) ? "USER_CHAT" : "WORKER_CHAT").findFirst().orElse("NONE");
    }

    /** 写入变化和水位在同一事务，提交监听器只发布失效提示。 */
    private void change(long receiver, long rev, String kind, Long id, Long through) {
        mapper.revision(receiver, rev);
        mapper.record(receiver, rev, kind, id, through, now());
        events.publishEvent(new FeedChanged(receiver, rev));
    }

    /** 会前只承认严格范围内的无符号十进制游标。 */
    private long cursor(String value) {
        try {
            if (value != null && value.matches("0|[1-9][0-9]{0,18}")) {
                return Long.parseLong(value);
            }
        } catch (NumberFormatException ex) {
            throw invalidQuery();
        }
        throw invalidQuery();
    }

    /** 页大小是上限，不由客户端控制查询全表。 */
    private void requireLimit(int limit) {
        if (limit < 1 || limit > 100) {
            throw invalidQuery();
        }
    }

    /** 返回统一的本人查询参数错误。 */
    private BizException invalidQuery() {
        return new BizException(BizCode.VALIDATION, "NOTICE_QUERY_INVALID", "通知查询参数无效");
    }

    /** 使用注入的系统时钟，便于准确模拟窗口边界。 */
    private Timestamp now() {
        return Timestamp.from(clock.instant());
    }

    /** 过期游标以服务端版本断点重建。 */
    private Timestamp cutoff() {
        return Timestamp.from(clock.instant().minus(Math.max(1, retentionDays), ChronoUnit.DAYS));
    }

    /** JSON 中有意义的空值维持 null；ID 与版本不损失精度。 */
    private static String text(Long value) {
        return value == null ? null : value.toString();
    }
}
