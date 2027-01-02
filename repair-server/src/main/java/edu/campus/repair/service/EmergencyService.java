package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.EmergencyModels.Decision;
import edu.campus.repair.common.dto.EmergencyModels.Result;
import edu.campus.repair.common.dto.EmergencyModels.Signal;
import edu.campus.repair.common.dto.EmergencyModels.Simulator;
import edu.campus.repair.common.dto.EmergencyModels.Submission;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.EmergencyMapper;
import edu.campus.repair.mapper.EmergencyMapper.Incident;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static edu.campus.repair.service.DispatchService.require;

/** Isolated duty workflow. No production simulator, notification client or network dependency. */
@Service
@Profile("emergency-simulation & test")
@EnableConfigurationProperties(EmergencyService.Settings.class)
@RequiredArgsConstructor
public class EmergencyService {
    private static final String UNKNOWN = "无法判断，待核查";
    private final com.fasterxml.jackson.databind.ObjectMapper json;
    private final EmergencyMapper db;
    private final Settings settings;
    private final ReportService reports;
    private final Simulator simulator;
    private final java.time.Clock dispatchClock;
    private final ApplicationEventPublisher events;

    /** No default phone, accounts or service levels. */
    @ConfigurationProperties("emergency")
    public record Settings(long primary, long backup, long supervisor, String phone,
                           int quota, int windowSeconds, int routeSeconds, int claimSeconds, int reviewSeconds) {
        /** Reject incomplete or ambiguous test rosters on startup. */
        public Settings {
            if (primary <= 0 || backup <= 0 || supervisor <= 0 || primary == backup
                    || primary == supervisor || backup == supervisor
                    || phone == null || phone.isBlank() || quota <= 0 || windowSeconds <= 0
                    || routeSeconds <= 0 || claimSeconds <= 0 || reviewSeconds <= 0) {
                throw new IllegalArgumentException("Incomplete emergency settings");
            }
        }
    }

    /** Preserve millisecond precision across both supported databases. */
    private Timestamp time(int seconds) {
        return new Timestamp(simulator.now().plusSeconds(seconds).toEpochMilli());
    }

    /** Reject changed payloads under an existing request key. */
    private String fingerprint(Submission input) {
        try {
            var bytes = json.writeValueAsBytes(input);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException | java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Admit a report, atomically freezing dispatch before the ticket becomes visible. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> submit(long uid, String key, Submission input) {
        require(key != null && key.matches("[a-zA-Z0-9_-]{1,64}") && input.eventKey() != null
                && input.eventKey().matches("[a-zA-Z0-9_-]{1,64}"), "KEY_INVALID", "请求编号或事件编号无效");
        require((input.form() == null) != (input.ticketId() == null), "TARGET_INVALID", "请指定新单或已有工单");
        String text = input.form() == null ? input.description() : ReportService.validate(input.form()).description();
        require(text != null && !text.isBlank() && text.length() <= 1000, "TEXT_INVALID", "请填写现场描述");
        db.lockReporter(uid);
        String hash = fingerprint(input);
        var previous = db.replay(uid, key);
        if (previous != null) {
            require(hash.equals(previous.get("fingerprint")), "KEY_REUSED", "同一请求内容发生变化");
            return Map.of("id", previous.get("case_id"), "ticketId", previous.get("ticket_id"));
        }
        Incident incident = db.active(uid, input.eventKey(), input.ticketId());
        if (incident != null && input.ticketId() != null && input.ticketId() != incident.ticket()) {
            throw DispatchService.conflict();
        }
        if (incident == null) {
            if (db.recent(uid, time(-settings.windowSeconds())) >= settings.quota()) {
                throw new BizException(BizCode.TOO_MANY_REQUESTS, "EMERGENCY_LIMIT",
                        "未提交，请联系值班电话 " + settings.phone());
            }
            require(db.roster(settings.primary(), settings.backup(), settings.supervisor()),
                    "ROSTER_INVALID", "未提交，值班配置不可用，请联系 " + settings.phone());
            long ticket = input.ticketId() == null
                    ? Long.parseLong(reports.create(uid, input.form(), null).get("id").toString()) : input.ticketId();
            if (!db.eligible(uid, ticket)) {
                throw new BizException(BizCode.FORBIDDEN, "TICKET_INVALID", "工单不可用");
            }
            incident = db.create(uid, ticket, input.eventKey(), settings.primary(), settings.backup(),
                    settings.supervisor(), time(0), time(settings.routeSeconds()));
            db.queue(ticket, "HOLD", 0, new Timestamp(dispatchClock.instant().toEpochMilli()));
            db.log(incident.id(), 0, uid, null, "ROUTING", "REGISTER", "", time(0));
        }
        db.append(uid, key, incident.id(), hash, text, time(0));
        return Map.of("id", incident.id(), "ticketId", incident.ticket());
    }

    /** Lookup for the durable asynchronous consumer. */
    public List<Long> pending() {
        return db.pending(time(0));
    }

    /** Missing incidents are never treated as available tickets. */
    private Incident get(long id, boolean lock) {
        Incident c = db.get(id, lock);
        if (c == null) {
            throw new BizException(BizCode.NOT_FOUND, "CASE_INVALID", "事件不存在");
        }
        return c;
    }

    /** Call the isolated simulator outside all database locks. */
    public Result simulate(long id) {
        Incident c = get(id, false);
        if (!"ROUTING".equals(c.phase()) || !c.deadline().after(time(0))) {
            return null;
        }
        var descriptions = db.descriptions(id);
        long category = db.category(c.ticket());
        return simulator.classify(new Signal(category, db.categoryName(category),
                String.join("\n", descriptions)));
    }

    /** Recheck phase and deadline under lock, ignoring stale or late decisions. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void consume(long id, Result result) {
        Incident c = get(id, true);
        if ("ROUTING".equals(c.phase())) {
            boolean valid = c.deadline().after(time(0)) && result != null
                    && ("HAZARD".equals(result.route()) || "REVIEW".equals(result.route()))
                    && result.summary() != null && !result.summary().isBlank() && result.summary().length() <= 500;
            boolean hazard = valid && "HAZARD".equals(result.route());
            route(c, hazard, valid ? result.summary() : UNKNOWN, null, valid ? "SIMULATED" : "UNDETERMINED", "");
        } else if (c.deadline() != null && !c.deadline().after(time(0)) && c.level() < 2) {
            int level = c.level() + 1;
            long owner = level == 1 ? c.backup() : c.supervisor();
            change(c, c.phase(), c.summary(), owner, null, level,
                    level == 2 ? c.deadline() : time(settings.claimSeconds()), null, "ESCALATE", "", true);
        }
    }

    /** One transaction persists the alert, duty timer and dispatch eligibility. */
    private void route(Incident c, boolean hazard, String summary, Long actor, String action, String reason) {
        change(c, hazard ? "ALERT" : "REVIEW", summary, c.primaryId(), null, 0,
                time(settings.claimSeconds()), actor, action, reason, true);
        queue(c, hazard ? "READY" : "HOLD", hazard ? 1 : 0);
    }

    /** Wake only after commit, never reassign already dispatched work. */
    private void queue(Incident c, String state, int priority) {
        if (db.queue(c.ticket(), state, priority, new Timestamp(dispatchClock.instant().toEpochMilli())) && "READY".equals(state)) {
            events.publishEvent(new DispatchDelivery.CapacityChanged());
        }
    }

    /** Persist versioned decisions and deduplicated inbox records with the state transition. */
    private void change(Incident c, String phase, String summary, long owner, Long claimant, int level,
                        Timestamp due, Long actor, String action, String reason, boolean notify) {
        db.change(c, phase, summary, owner, claimant, level, due);
        db.log(c.id(), c.version() + 1, actor, c.phase(), phase, action, reason, time(0));
        if (notify) {
            db.notifyDuty(c.id(), c.version() + 1, owner, phase, time(0));
        }
    }

    /** Only authorized duty staff and administrators may inspect or mutate incidents. */
    private void authorize(CurrentUser user) {
        if (!user.hasPermission("emergency:handle")) {
            throw new BizException(BizCode.FORBIDDEN, "DUTY_REQUIRED", "需要值班权限");
        }
    }

    /** Return actionable state together with all original reports. */
    public Map<String, Object> detail(CurrentUser user, long id) {
        authorize(user);
        Incident c = get(id, false);
        return Map.of("incident", c, "descriptions", db.descriptions(id), "ticket", db.ticket(c.ticket()),
                "history", db.history(id), "serverTime", time(0),
                "capacity", db.capacity(new Timestamp(dispatchClock.instant().toEpochMilli())));
    }

    /** Read simulated receipts only for authorized duty users. */
    public List<Map<String, Object>> inbox(CurrentUser user) {
        authorize(user);
        return db.inbox();
    }

    /** List live work including overdue and unclaimed alerts. */
    public List<Incident> list(CurrentUser user, int page) {
        authorize(user);
        require(page > 0 && page <= 100000, "PAGE_INVALID", "页码无效");
        return db.list((page - 1) * 50).stream().map(id -> get(id, false)).toList();
    }

    /** Serialize claims, reviews and corrections; no delivery receipt can claim an incident. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Incident decide(CurrentUser user, long id, String action, Decision decision) {
        authorize(user);
        Incident c = get(id, true);
        if (decision.version() == null || decision.version() != c.version()
                || !("ALERT".equals(c.phase()) || "REVIEW".equals(c.phase()))) {
            throw DispatchService.conflict();
        }
        long actor = user.id();
        if ("claim".equals(action)) {
            if (c.claimant() != null || (actor != c.owner() && !user.hasRole("ADMIN"))) {
                throw DispatchService.conflict();
            }
            change(c, c.phase(), c.summary(), actor, actor, c.level(), time(settings.reviewSeconds()),
                    actor, "CLAIM", "", false);
        } else {
            String reason = decision.reason();
            require(reason != null && !reason.isBlank() && reason.length() <= 300, "REASON_REQUIRED", "请填写原因");
            if (!user.hasRole("ADMIN") && !Long.valueOf(actor).equals(c.claimant())) {
                throw new BizException(BizCode.FORBIDDEN, "CLAIM_REQUIRED", "请先接管");
            }
            if ("correct".equals(action) && "ALERT".equals(c.phase())) {
                route(c, false, "已撤销优先资格，待核查", actor, "CORRECT", reason);
            } else if ("review".equals(action) && c.claimant() != null && "REVIEW".equals(c.phase())
                    && "HAZARD".equals(decision.outcome())) {
                route(c, true, "人工核实为险情", actor, "CONFIRM", reason);
            } else if ("review".equals(action) && c.claimant() != null && "REVIEW".equals(c.phase())
                    && "NORMAL".equals(decision.outcome())) {
                change(c, "NORMAL", c.summary(), actor, actor, 0, null, actor, "CLEAR", reason, false);
                queue(c, "READY", 0);
            } else if ("review".equals(action) && c.claimant() != null && "ALERT".equals(c.phase())
                    && "RESOLVED".equals(decision.outcome())) {
                change(c, "RESOLVED", c.summary(), actor, actor, 0, null, actor, "RESOLVE", reason, false);
                queue(c, "READY", 0);
            } else {
                throw DispatchService.conflict();
            }
        }
        return get(id, false);
    }
}
