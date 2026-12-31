package edu.campus.repair.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.EmergencyDutyModels.Roster;
import edu.campus.repair.common.dto.EmergencyModels.Result;
import edu.campus.repair.common.dto.ProductionEmergencyModels.Decision;
import edu.campus.repair.common.dto.ProductionEmergencyModels.Submission;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.FileAttachmentMapper;
import edu.campus.repair.mapper.ProductionEmergencyMapper;
import edu.campus.repair.mapper.ProductionEmergencyMapper.Incident;
import edu.campus.repair.mapper.ProductionEmergencyMapper.State;
import edu.campus.repair.service.EmergencyNoticeChannel.Kind;
import java.io.IOException;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 正式险情受理、分流、双岗责任与人工处置，不依赖管理员在线。 */
@Service
@Profile("!emergency-simulation")
@EnableConfigurationProperties(ProductionEmergencySettings.class)
@RequiredArgsConstructor
public class ProductionEmergencyService {
    private static final String UNKNOWN = "无法判断，待核查";
    private static final String SUPPLEMENTED = "有新增现场信息，待核查";
    private static final String CORRECTED = "已撤销优先资格，待核查";
    private static final String CONFIRMED = "人工核实为险情";
    private final ProductionEmergencyMapper db;
    private final EmergencyNoticeAccess noticeAccess;
    private final EmergencyDutyService duty;
    private final EmergencyNoticeQueue notices;
    private final DispatchRepository accounts;
    private final DispatchDelivery delivery;
    private final ReportService reports;
    private final ProductionEmergencySettings settings;
    private final ApplicationEventPublisher events;
    private final ObjectMapper json;
    private final Clock clock;
    private final FileStorageService storage;
    private final FileAttachmentMapper files;

    /** 事务领取后交给锁外消费者的最小模型请求。 */
    public record RouteWork(long id, int generation, String token, String category, String description) { }

    /** 仅本人有效工单或本人尚未结案的险情允许暂存图片，上传本身不登记险情。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = IOException.class)
    public Map<String, String> uploadPhoto(long reporter, long ticket, MultipartFile file) throws IOException {
        db.lockReporter(reporter);
        String eventKey = "ticket-" + ticket;
        if (db.legacyConflict(reporter, eventKey, ticket)) {
            throw new BizException(BizCode.CONFLICT, "LEGACY_EVENT", "该工单关联历史测试事件，请管理员核查");
        }
        var active = db.active(reporter, eventKey, ticket);
        if ((active != null && active.ticket() != ticket) || !db.eligibleTicket(reporter, ticket)) {
            throw new BizException(BizCode.FORBIDDEN, "TICKET_INVALID", "该工单不可追加");
        }
        return storage.uploadEmergency(reporter, ticket, file);
    }

    /** 明确紧急确认后原子登记工单、事件、补报与 HOLD；无值班也不拒绝。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String,Object> submit(long reporter, String key, Submission input) {
        DispatchService.require(input != null && Boolean.TRUE.equals(input.urgentConfirmed()),
                "EMERGENCY_CONFIRM_REQUIRED","请明确确认紧急报修");
        DispatchService.require(key != null && key.matches("[a-zA-Z0-9_-]{1,64}")
                && input.eventKey() != null && input.eventKey().matches("[a-zA-Z0-9_-]{1,64}"),
                "KEY_INVALID","请求编号或事件编号无效");
        DispatchService.require((input.form() == null) != (input.ticketId() == null),
                "TARGET_INVALID","请选择新单或本人已有工单");
        var form = input.form() == null ? null : ReportService.validate(input.form());
        if (form != null) {
            DispatchService.require("HIGH".equals(form.priority()),"EMERGENCY_CONFIRM_REQUIRED","请确认紧急报修");
        }
        String text = form == null ? input.description() : form.description();
        DispatchService.require(text != null && !text.isBlank() && text.length() <= 1000,
                "TEXT_INVALID","请输入现场描述，最多 1000 字");
        Long ticket = input.ticketId() == null ? null : DispatchWorkerService.id(input.ticketId());
        var attachmentIds = attachmentIds(input.attachmentIds(), ticket);
        db.lockReporter(reporter);
        String hash = fingerprint(input);
        var prior = db.replay(reporter,key);
        if (prior != null) {
            if (!"PRODUCTION".equals(prior.get("workflow_mode"))) {
                throw new BizException(BizCode.CONFLICT,"LEGACY_EVENT","历史演练请求编号冲突，请使用新编号");
            }
            if (!hash.equals(prior.get("fingerprint"))) {
                throw new BizException(BizCode.CONFLICT,"KEY_REUSED","同一请求内容已变化");
            }
            return receipt(((Number)prior.get("case_id")).longValue(),((Number)prior.get("ticket_id")).longValue());
        }
        if (db.legacyConflict(reporter,input.eventKey(),ticket)) {
            throw new BizException(BizCode.CONFLICT,"LEGACY_EVENT","工单存在历史演练事件，需管理员核查");
        }
        Incident incident = db.active(reporter,input.eventKey(),ticket);
        if (incident != null && ((ticket != null && ticket != incident.ticket())
                || (form != null && !db.sameLocation(incident.ticket(),form)))) {
            throw new BizException(BizCode.CONFLICT,"EVENT_CONFLICT","新地点或工单请使用新事件编号");
        }
        if (incident == null) {
            if (db.recent(reporter,time(-settings.windowSeconds())) >= settings.quota()) {
                throw new BizException(BizCode.TOO_MANY_REQUESTS,"EMERGENCY_LIMIT",
                        "未提交，请立即通过校园安全值班渠道联系人工处理");
            }
            long order = ticket == null ? reports.createEmergency(reporter,form) : ticket;
            if (!db.eligibleTicket(reporter,order)) {
                throw new BizException(BizCode.FORBIDDEN,"TICKET_INVALID","工单不可用");
            }
            incident = db.create(reporter,order,input.eventKey(),time(0),time(settings.routeSeconds()));
            db.queue(order,"HOLD",0,time(0));
            db.log(incident.id(),0,reporter,null,"ROUTING","REGISTER","",time(0));
            append(reporter, key, incident, hash, text, attachmentIds);
        } else {
            if (!db.eligibleTicket(reporter,incident.ticket())) {
                throw new BizException(BizCode.FORBIDDEN,"TICKET_INVALID","工单已完工，不可补充险情");
            }
            DispatchService.require(form == null || form.fileIds().isEmpty(),"EMERGENCY_SUPPLEMENT_FILES",
                    "已有事件补报不支持新增附件，请补充文字或提交新事件");
            // 新图片本身即是现场补充；纯文字重复仍遵循原先的去重规则。
            boolean fresh = !attachmentIds.isEmpty() || !db.seenText(incident.id(),text);
            DispatchService.require(!Boolean.TRUE.equals(input.newDanger()) || fresh,
                    "EMERGENCY_SUPPLEMENT_UNCHANGED","如有新的危险，请补充具体现场变化");
            append(reporter, key, incident, hash, text, attachmentIds);
            if (fresh) {
                supplement(incident,reporter);
            }
        }
        return receipt(incident.id(),incident.ticket());
    }

    /** 严格接受原工单的有序、唯一十进制图片 ID 列表；无图时保留旧请求语义。 */
    private static List<Long> attachmentIds(List<JsonNode> nodes, Long ticket) {
        if (nodes == null || nodes.isEmpty()) {
            return List.of();
        }
        DispatchService.require(ticket != null && nodes.size() <= 3, "EMERGENCY_PHOTOS_INVALID",
                "仅原工单可补充最多三张照片");
        var ids = new ArrayList<Long>();
        var distinct = new HashSet<Long>();
        for (JsonNode node : nodes) {
            DispatchService.require(node != null && node.isTextual() && node.textValue().matches("[1-9][0-9]{0,18}"),
                    "EMERGENCY_PHOTOS_INVALID", "照片编号无效");
            long id = DispatchWorkerService.id(node.textValue());
            DispatchService.require(distinct.add(id), "EMERGENCY_PHOTOS_INVALID", "照片不可重复");
            ids.add(id);
        }
        return ids;
    }

    /** 登记、消费临时附件及本轮关联同事务提交，任一无效时全部回滚。 */
    private void append(long reporter, String key, Incident incident, String hash, String text, List<Long> ids) {
        var now = time(0);
        db.append(reporter, key, incident.id(), hash, text, now);
        for (int position = 0; position < ids.size(); position++) {
            long id = ids.get(position);
            DispatchService.require(files.bindEmergency(id, reporter, incident.ticket(), now.toInstant()) == 1,
                    "EMERGENCY_PHOTO_INVALID", "有照片已过期或不属于这张工单，请重新添加");
            db.attachReportPhoto(reporter, key, id, position);
        }
    }

    /** 使过期模型请求失效，保留已经落库的 AI 概述供核查。 */
    private void supplement(Incident incident,long reporter) {
        State s = incident.state();
        var next = s.toBuilder().generation(s.generation() + 1).token(null).lease(null);
        // 分流期间的新事实作废旧请求，但不延长原硬截止；人工阶段不重新覆盖已有人工判断。
        if ("REVIEW".equals(s.phase()) && aiSummary(s) == null) {
            next.summary(SUPPLEMENTED);
        }
        Incident updated = change(incident,next.build(),reporter,"SUPPLEMENT","有新增现场信息");
        if (!"ROUTING".equals(s.phase())) {
            notices.notifyAudience(updated, true);
        }
    }

    /** 待分流候选；消费者崩溃后到期租约可以重新领取。 */
    public List<Long> routing() {
        return db.routing(time(0));
    }

    /** 短事务领取分流租约；硬截止后即使没有模型结果也进入人工核查。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RouteWork claimRoute(long id) {
        Incident c = get(id,true);
        State s = c.state();
        if (!"ROUTING".equals(s.phase()) || !db.ticketAllowsEmergency(c.ticket())) {
            return null;
        }
        if (due(s.deadline())) {
            route(c,null);
            return null;
        }
        if (s.lease() != null && !due(s.lease())) {
            return null;
        }
        String token = UUID.randomUUID().toString();
        db.lease(c,token,time(settings.leaseSeconds()));
        // 不截断超大描述后发送；超出模型输入限制的样本由分类器转人工。
        return new RouteWork(id,s.generation(),token,db.category(c.ticket()),String.join("\n",db.descriptions(id)));
    }

    /** 只接受对应当前代际、令牌与硬截止的分类结果。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void consume(RouteWork work, Result result) {
        Incident c = get(work.id(),true);
        State s = c.state();
        if (!"ROUTING".equals(s.phase()) || !db.ticketAllowsEmergency(c.ticket())
                || s.generation() != work.generation()
                || !Objects.equals(s.token(),work.token()) || s.lease() == null || due(s.lease())) {
            return;
        }
        route(c,due(s.deadline()) ? null : result);
    }

    private void route(Incident c,Result result) {
        boolean valid = result != null && ("HAZARD".equals(result.route()) || "REVIEW".equals(result.route()))
                && result.summary() != null && !result.summary().isBlank() && result.summary().length() <= 500
                && !UNKNOWN.equals(result.summary().trim());
        boolean hazard = valid && "HAZARD".equals(result.route());
        State base = c.state().toBuilder().phase(hazard ? "ALERT" : "REVIEW")
                .summary(valid ? result.summary() : UNKNOWN).token(null).lease(null).build();
        State next = assignRoster(base,duty.current(clock.instant()));
        Incident updated = change(c,next,null,valid ? "CLASSIFY" : "UNDETERMINED","");
        queue(c,hazard ? "READY" : "HOLD",hazard ? 1 : 0);
        notifyResponsibility(updated);
    }

    /** 独立硬截止扫描，不需要模型执行器有可用线程。 */
    public List<Long> expiredRouting(long cursor) {
        return db.expiredRouting(time(0),cursor);
    }

    /** 行锁复查分流阶段和期限，过期后原子转人工并通知当前责任人。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void expireRoute(long id) {
        Incident c = get(id,true);
        if ("ROUTING".equals(c.state().phase()) && db.ticketAllowsEmergency(c.ticket()) && due(c.state().deadline())) {
            route(c,null);
        }
    }

    /** 分批扫描所有在办事件，不让未到期的记录阻塞后续告警。 */
    public List<Long> dutyPage(long cursor) {
        return db.dutyPage(cursor);
    }

    /** 在事件锁内处理换班、账号失效、两岗超时及持续提醒。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void advanceDuty(long id) {
        Incident c = get(id,true);
        State s = c.state();
        if (!activeDuty(s) || !db.ticketAllowsEmergency(c.ticket())) {
            return;
        }
        Roster roster = duty.current(clock.instant());
        if (s.claimant() != null) {
            if (!duty.eligible(s.claimant())) {
                State next = unclaimed(s.toBuilder().claimant(null).build(),roster);
                notifyResponsibility(change(c,next,null,"CLAIMANT_INVALID","原接管人资格已失效"));
            }
            return;
        }
        if (!"HANDOVER".equals(s.dutyState()) && !sameRoster(s,roster)) {
            notifyResponsibility(change(c,assignRoster(s,roster),null,"SHIFT_CHANGE","值班班次已变化"));
            return;
        }
        if ("PRIMARY".equals(s.dutyState()) && (s.owner() == null || !duty.eligible(s.owner())
                || !EmergencyNoticeAccess.beforeDeadline(s, clock.instant()))) {
            if (roster != null && roster.backupId() != null) {
                State next = snapshot(s,roster).dutyState("BACKUP").owner(roster.backupId()).level(1)
                        .deadline(time(settings.backupSeconds())).build();
                notifyResponsibility(change(c,next,null,"ESCALATE","主岗超时或失效"));
            } else {
                notifyResponsibility(change(c,unclaimed(s,roster),null,"UNCLAIMED","双岗不可用"));
            }
        } else if (("BACKUP".equals(s.dutyState()) || "HANDOVER".equals(s.dutyState()))
                && (s.owner() == null || !duty.eligible(s.owner()) || !EmergencyNoticeAccess.beforeDeadline(s, clock.instant()))) {
            notifyResponsibility(change(c,unclaimed(s,roster),null,"UNCLAIMED","无人确认接管"));
        } else if ("UNCLAIMED".equals(s.dutyState()) && due(s.reminderAt())) {
            State next = s.toBuilder().reminderNumber(s.reminderNumber() + 1)
                    .reminderAt(time(settings.reminderSeconds())).build();
            Incident reminded = change(c,next,null,"REMIND","险情仍无人接管");
            // 首次无人接管已通知双岗，周期提醒仅发管理员，避免重复轰炸值班工。
            notices.remindAdmins(reminded.id(),reminded.version(),next.reminderNumber());
        }
    }

    private State assignRoster(State s,Roster roster) {
        var next = snapshot(s,roster).claimant(null).reminderAt(null);
        if (roster != null && roster.primaryId() != null) {
            return next.dutyState("PRIMARY").owner(roster.primaryId()).level(0)
                    .deadline(time(settings.primarySeconds())).build();
        }
        if (roster != null && roster.backupId() != null) {
            return next.dutyState("BACKUP").owner(roster.backupId()).level(1)
                    .deadline(time(settings.backupSeconds())).build();
        }
        return unclaimed(next.build(),roster);
    }

    private State unclaimed(State s,Roster roster) {
        return snapshot(s,roster).dutyState("UNCLAIMED").owner(null).claimant(null).level(2).deadline(null)
                .reminderAt(time(settings.reminderSeconds())).reminderNumber(s.reminderNumber() + 1).build();
    }

    private State.StateBuilder snapshot(State s,Roster roster) {
        return s.toBuilder().shiftId(roster == null ? null : roster.shiftId())
                .shiftVersion(roster == null ? null : roster.shiftVersion())
                .shiftStart(roster == null ? null : Timestamp.from(roster.startsAt()))
                .primary(roster == null ? null : roster.primaryId()).backup(roster == null ? null : roster.backupId());
    }

    private boolean sameRoster(State s,Roster roster) {
        return EmergencyNoticeAccess.sameRoster(s, roster);
    }

    private void notifyResponsibility(Incident c) {
        State s = c.state();
        if ("UNCLAIMED".equals(s.dutyState())) {
            notices.notifyFirstUnclaimed(c);
        } else if (s.owner() != null) {
            Kind kind = switch (s.dutyState()) {
                case "PRIMARY" -> Kind.EMERGENCY_PRIMARY;
                case "BACKUP" -> Kind.EMERGENCY_BACKUP;
                case "HANDOVER" -> Kind.EMERGENCY_HANDOVER;
                default -> null;
            };
            if (kind != null) {
                notices.enqueue(c.id(),c.version(),s.reminderNumber(),s.owner(),kind);
            }
        }
    }

    /** 正常应用能力由后端依据实际角色给出；模型真实外发当前未开放。 */
    public Map<String,Object> capability(CurrentUser user) {
        boolean admin = isAdmin(user);
        boolean worker = isWorker(user);
        boolean reporter = user != null && user.hasRole("REPORTER") && !admin;
        return Map.of("mode","PRODUCTION","available",true,"canManage",admin,"canDuty",worker,
                "canReport",reporter,"canAttachPhotos",reporter,"manualReview",true);
    }

    /** 只有管理员或当前已接管维修工可以查询交接目标的最小名单。 */
    public List<edu.campus.repair.common.dto.EmergencyDutyModels.Worker> handoverTargets(CurrentUser user,long id) {
        boolean admin = isAdmin(user);
        boolean worker = isWorker(user);
        if (!admin && !worker) {
            throw forbidden();
        }
        Incident c = admin ? get(id,false) : db.get(id,false);
        if (!admin && (c == null || !activeDuty(c.state()) || !Objects.equals(c.state().claimant(),user.id()))) {
            throw forbidden();
        }
        if (!activeDuty(c.state())) {
            throw DispatchService.conflict();
        }
        return duty.eligibleWorkers().stream().filter(w -> !Objects.equals(id(c.state().claimant()),w.id())).toList();
    }

    /** 管理员读取在办全量；维修工仅当前责任或已接管事件，逐条动态核验。 */
    public List<Map<String,Object>> list(CurrentUser user,int page) {
        DispatchService.require(page > 0 && page <= 100000,"PAGE_INVALID","页码无效");
        boolean admin = isAdmin(user);
        if (!admin && !isWorker(user)) {
            throw forbidden();
        }
        var now = clock.instant();
        return db.list(admin ? null : user.id(),admin ? null : duty.current(now),Timestamp.from(now),
                (page - 1) * 50).stream().map(id -> get(id,false))
                .filter(c -> ("ROUTING".equals(c.state().phase()) || activeDuty(c.state()))
                        && db.ticketAllowsEmergency(c.ticket()))
                .filter(c -> admin || canReadWorker(c,user.id()))
                .map(c -> view(c,user,admin,db.ticket(c.ticket()))).toList();
    }

    /** 详情和原文必须按实时权限读取，旧通知不能授权。 */
    public Map<String,Object> detail(CurrentUser user,long id) {
        boolean admin = isAdmin(user);
        boolean worker = isWorker(user);
        if (!admin && !worker) {
            throw forbidden();
        }
        Incident c = admin ? get(id,false) : db.get(id,false);
        if (!admin && (c == null || !canReadWorker(c,user.id()))) {
            throw forbidden();
        }
        var ticket = db.ticket(c.ticket());
        return Map.of("incident",view(c,user,admin,ticket),"descriptions",db.descriptions(id),"ticket",ticket,
                "history",db.history(id),"serverTime",time(0),"receipts",db.receipts(id,admin ? null : user.id()),
                "photos",db.photos(c.ticket(),admin ? null : user.id()),"reports",db.reportEntries(c.id(),c.ticket()));
    }

    /** 只返回本人已持久落箱的险情通知，不通过收件记录授予详情访问权。 */
    @SuppressWarnings("unchecked")
    public List<Map<String,Object>> inbox(CurrentUser user) {
        if (!isAdmin(user) && !isWorker(user)) {
            throw forbidden();
        }
        return ((List<Map<String,Object>>)delivery.emergencyNotifications(user).get("items")).stream()
                .filter(item -> item.get("type").toString().startsWith("EMERGENCY_")).toList();
    }

    /** 各管理页与工作台可读取独立的本人险情未读统计和最小通知。 */
    public Map<String,Object> notificationSummary(CurrentUser user) {
        if (!isAdmin(user) && !isWorker(user)) {
            throw forbidden();
        }
        return delivery.emergencyNotifications(user);
    }

    /** 显式接管、人工审核、纠正、交接；接管不改变维修派单容量或技能。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String,Object> decide(CurrentUser user,long id,String action,Decision decision) {
        boolean admin = isAdmin(user);
        boolean worker = isWorker(user);
        if (!admin && !worker) {
            throw forbidden();
        }
        Incident c = admin ? get(id,true) : db.get(id,true);
        if (!admin && (c == null || !canReadWorker(c,user.id()))) {
            throw forbidden();
        }
        State s = c.state();
        if (decision == null || decision.version() == null || decision.version() != c.version()
                || !activeDuty(s) || !db.ticketAllowsEmergency(c.ticket())) {
            throw DispatchService.conflict();
        }
        long actor = user.id();
        Incident updated;
        if ("claim".equals(action)) {
            // 事件行锁已持有；排班守卫、当前账号锁后重新核验即时资格和截止，只有一个人能胜出。
            if (!worker || s.claimant() != null || !duty.lockClaimEligibility(actor)) {
                throw DispatchService.conflict();
            }
            var now = clock.instant();
            if (!noticeAccess.claimableWorkers(c,duty.current(now),now).contains(actor)) {
                throw DispatchService.conflict();
            }
            updated = change(c,s.toBuilder().dutyState("CLAIMED").owner(actor).claimant(actor).deadline(null)
                    .reminderAt(null).build(),actor,"CLAIM","");
        } else {
            boolean verification = "review".equals(action)
                    && ("HAZARD".equals(decision.outcome()) || "NORMAL".equals(decision.outcome()));
            String rawReason = decision.reason() == null ? "" : decision.reason();
            DispatchService.require(rawReason.length() <= 300 && (verification || !rawReason.isBlank()),
                    "REASON_REQUIRED",verification ? "核查备注最多 300 字" : "请填写处理原因");
            String reason = rawReason.isBlank() ? "" : rawReason;
            if (!admin && !Objects.equals(s.claimant(),actor)) {
                throw forbidden();
            }
            boolean pendingVerification = verification && ("REVIEW".equals(s.phase())
                    || ("ALERT".equals(s.phase()) && !db.confirmed(c)));
            if ("handover".equals(action)) {
                long receiver = DispatchWorkerService.id(decision.workerId());
                DispatchService.require(duty.eligible(receiver) && !Objects.equals(s.claimant(),receiver),
                        "DUTY_WORKER_INVALID","请选择其他启用维修工");
                updated = change(c,s.toBuilder().dutyState("HANDOVER").owner(receiver).claimant(null)
                        .deadline(time(settings.primarySeconds())).reminderAt(null).build(),actor,"HANDOVER",reason);
                notifyResponsibility(updated);
            } else if ("correct".equals(action) && "ALERT".equals(s.phase())) {
                updated = change(c,s.toBuilder().phase("REVIEW").summary(aiSummary(s) == null ? CORRECTED
                        : s.summary()).build(),
                        actor,"CORRECT",reason);
                queue(c,"HOLD",0);
                notifyRevision(updated);
            } else if (pendingVerification && "HAZARD".equals(decision.outcome())) {
                updated = change(c,s.toBuilder().phase("ALERT").build(),
                        actor,"CONFIRM",reason);
                queue(c,"READY",1);
                notifyRevision(updated);
            } else if ("review".equals(action) && ((pendingVerification && "NORMAL".equals(decision.outcome()))
                    || ("ALERT".equals(s.phase()) && "RESOLVED".equals(decision.outcome())))) {
                updated = change(c,s.toBuilder().phase(decision.outcome()).dutyState("CLOSED").owner(null)
                        .claimant(null).deadline(null).reminderAt(null).token(null).lease(null).build(),
                        actor,"NORMAL".equals(decision.outcome()) ? "CLEAR" : "RESOLVE",reason);
                queue(c,"READY",0);
                db.cancelPendingNotices(c.id());
            } else {
                throw DispatchService.conflict();
            }
        }
        return view(updated,user,admin,db.ticket(updated.ticket()));
    }

    private void notifyRevision(Incident c) {
        notices.notifyAudience(c, false);
    }

    /** 组装授权后的最新事件现场及真实维修进度。 */
    private Map<String,Object> view(Incident c,CurrentUser user,boolean admin,Map<String,Object> ticket) {
        State s = c.state();
        Map<String,Object> dto = new LinkedHashMap<>();
        dto.put("id",Long.toString(c.id()));
        dto.put("ticket",Long.toString(c.ticket()));
        dto.put("phase",s.phase());
        boolean confirmed = "ALERT".equals(s.phase()) && db.confirmed(c);
        String aiSummary = aiSummary(s);
        boolean aiSummaryStale = aiSummary != null && db.hasNewInformation(c);
        String summary = s.summary();
        if (confirmed) {
            summary = CONFIRMED;
        } else if ("REVIEW".equals(s.phase()) && aiSummaryStale) {
            summary = SUPPLEMENTED;
        }
        dto.put("confirmed",confirmed);
        dto.put("summary",summary);
        dto.put("aiSummary",aiSummary);
        dto.put("aiSummaryStale",aiSummaryStale);
        dto.put("building",ticket.get("building"));
        dto.put("room",ticket.get("room"));
        dto.put("createdAt",c.createdAt());
        String description = db.latestDescription(c.id());
        dto.put("descriptionExcerpt",description.codePoints().limit(120)
                .collect(StringBuilder::new,StringBuilder::appendCodePoint,StringBuilder::append).toString());
        dto.put("ticketStatus",ticket.get("status"));
        dto.put("jobState",ticket.get("jobState"));
        dto.put("assigneeName",ticket.get("assigneeName"));
        dto.put("assignedAt",ticket.get("assignedAt"));
        dto.put("dutyState",s.dutyState());
        dto.put("primaryId",id(s.primary()));
        dto.put("primaryName",db.name(s.primary()));
        dto.put("backup",id(s.backup()));
        dto.put("backupName",db.name(s.backup()));
        dto.put("owner",id(s.owner()));
        dto.put("ownerName",db.name(s.owner()));
        dto.put("claimant",id(s.claimant()));
        dto.put("claimantName",db.name(s.claimant()));
        dto.put("level",s.level());
        dto.put("deadline",s.deadline());
        dto.put("version",c.version());
        dto.put("shiftId",id(s.shiftId()));
        dto.put("shiftStart",s.shiftStart());
        dto.put("notificationFailed",admin && db.notificationFailed(c.id()));
        // 仅已授权的事件投影返回实时可接管人数，不新增值班人员名单。
        boolean actionable = activeDuty(s) && switch (String.valueOf(ticket.get("status"))) {
            case "PENDING", "ASSIGNED", "PROCESSING", "IN_PROGRESS" -> true;
            default -> false;
        };
        var claimable = actionable && s.claimant() == null ? noticeAccess.workerAudience(c) : java.util.Set.<Long>of();
        dto.put("claimableCount",claimable.size());
        List<String> actions = new ArrayList<>();
        if (actionable) {
            if (isWorker(user) && claimable.contains(user.id())) {
                actions.add("claim");
            }
            if (admin || Objects.equals(s.claimant(),user.id())) {
                actions.add("review");
                actions.add("handover");
                if ("ALERT".equals(s.phase())) {
                    actions.add("correct");
                }
            }
        }
        dto.put("actions",actions);
        return dto;
    }

    /** 历史状态提示不属于模型概述，旧版覆盖的概述保持空值。 */
    private static String aiSummary(State state) {
        String summary = state.summary();
        return summary == null || summary.isBlank() || UNKNOWN.equals(summary) || SUPPLEMENTED.equals(summary)
                || CORRECTED.equals(summary) || CONFIRMED.equals(summary) ? null : summary;
    }

    private boolean canReadWorker(Incident c,long worker) {
        return noticeAccess.canReadWorker(c, worker);
    }

    private boolean isAdmin(CurrentUser user) {
        return noticeAccess.isAdmin(user);
    }

    private boolean isWorker(CurrentUser user) {
        return user != null && user.hasRole("WORKER") && duty.eligible(user.id());
    }

    private static boolean activeDuty(State s) {
        return "REVIEW".equals(s.phase()) || "ALERT".equals(s.phase());
    }

    private Incident change(Incident c,State state,Long actor,String action,String reason) {
        return db.update(c,state,actor,action,reason,time(0));
    }

    private void queue(Incident c,String state,int priority) {
        if (db.queue(c.ticket(),state,priority,time(0)) && "READY".equals(state)) {
            events.publishEvent(new DispatchDelivery.CapacityChanged());
        }
    }

    private Incident get(long id,boolean lock) {
        Incident c = db.get(id,lock);
        if (c == null) {
            throw new BizException(BizCode.NOT_FOUND,"CASE_INVALID","事件不存在");
        }
        return c;
    }

    private Timestamp time(int seconds) {
        return new Timestamp(clock.instant().plusSeconds(seconds).toEpochMilli());
    }

    private boolean due(Timestamp at) {
        return at != null && !at.after(time(0));
    }

    private String fingerprint(Submission s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(s)));
        } catch (java.security.NoSuchAlgorithmException | java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String id(Long value) {
        return value == null ? null : Long.toString(value);
    }

    private static Map<String,Object> receipt(long id,long ticket) {
        return Map.of("id",Long.toString(id),"ticketId",Long.toString(ticket),"submitted",true);
    }

    private static BizException forbidden() {
        return new BizException(BizCode.FORBIDDEN,"DUTY_REQUIRED","无当前险情处理权限");
    }
}
