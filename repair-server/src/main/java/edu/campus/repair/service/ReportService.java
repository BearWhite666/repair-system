package edu.campus.repair.service;

import edu.campus.repair.common.dto.ReportModels.Form;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.entity.Ticket;
import edu.campus.repair.entity.TicketLog;
import edu.campus.repair.mapper.TicketMapper;
import edu.campus.repair.mapper.TicketLogMapper;
import edu.campus.repair.mapper.FileAttachmentMapper;
import edu.campus.repair.util.TraceIdUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.SecureRandom;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** 负责工单创建、幂等重放与附件绑定。 */
@Service
@RequiredArgsConstructor
public class ReportService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final TicketMapper tickets;
    private final FileAttachmentMapper files;
    private final TicketLogMapper logs;
    private final DispatchService dispatch;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final ObjectMapper json;
    @Value("${report.sla.high:4}")
    private int high;
    @Value("${report.sla.normal:24}")
    private int normal;
    @Value("${report.sla.low:72}")
    private int low;

    /** 各优先级使用相同的选项与计算配置。 */
    private Map<String, Integer> hours() {
        return Map.of("HIGH", high, "NORMAL", normal, "LOW", low);
    }

    /** 返回可用选项和文件限制。 */
    public Map<String, Object> options() {
        return Map.of("categories", tickets.categories(), "buildings", tickets.buildings(),
                "priorities", hours(), "maxFiles", 3, "maxBytes", FileStorageService.LIMIT);
    }

    /** 校验失败时给出可定位原因。 */
    static void require(boolean valid, String reason, String message) {
        if (!valid) {
            throw new BizException(BizCode.VALIDATION, reason, message);
        }
    }

    /** 统计有效码点。 */
    private static int length(String value) {
        return value == null ? 0 : value.codePointCount(0, value.length());
    }

    /** 统一入参，保持请求内附件顺序。 */
    static Form validate(Form f) {
        String text = Objects.toString(f.description(), "").strip();
        require(!text.isEmpty(), "DESCRIPTION_REQUIRED", "请填写故障描述");
        require(length(text) <= 1000, "DESCRIPTION_TOO_LONG", "描述最多 1000 字");
        String title = Objects.toString(f.title(), "").strip();
        if (title.isEmpty()) {
            title = text.replaceAll("(?U)\\s+", " ");
            title = title.substring(0, title.offsetByCodePoints(0, Math.min(length(title), 30)));
        }
        require(length(title) <= 100, "TITLE_TOO_LONG", "标题最多 100 字");
        require(f.categoryId() != null, "CATEGORY_REQUIRED", "请选择分类");
        require(f.building() != null && !f.building().isBlank(), "BUILDING_REQUIRED", "请选择楼栋");
        require(f.room() != null && !f.room().isBlank(), "ROOM_REQUIRED", "请填写房间");
        require(length(f.room()) <= 255, "ROOM_TOO_LONG", "房间最多 255 字");
        require(f.priority() != null && List.of("HIGH", "NORMAL", "LOW").contains(f.priority()), "PRIORITY_INVALID", "优先级无效");
        String source = Objects.toString(f.source(), "NONE");
        require(List.of("AI", "RULE", "NONE").contains(source), "SOURCE_INVALID", "预填来源无效");
        List<Long> ids = f.fileIds() == null ? List.of() : f.fileIds();
        require(ids.size() <= 3, "ATTACHMENT_LIMIT", "最多上传三个附件");
        require(ids.stream().noneMatch(Objects::isNull), "ATTACHMENT_NOT_BINDABLE", "附件无效");
        require(ids.stream().distinct().count() == ids.size(), "DUPLICATE_ATTACHMENT", "请移除重复附件");
        return new Form(f.categoryId(), f.buildingCode(), f.building(), f.room().strip(), f.priority(),
                text, title, List.copyOf(ids), source, f.accepted());
    }

    /** 按规范化字段计算重放指纹。 */
    private String fingerprint(Form form) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(form)));
        } catch (java.security.NoSuchAlgorithmException | com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** 每次冲突开启独立事务，避免使用已回滚的连接。 */
    public Map<String, Object> create(long uid, Form input, String key) {
        Form f = validate(input);
        require(key == null || key.matches("[a-zA-Z0-9_-]{1,64}"), "KEY_INVALID", "请求编号无效");
        String hash = key == null ? null : fingerprint(f);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                Ticket t = transactions.execute(tx -> save(uid, f, key, hash, now, false));
                return Map.of("id", t.getId().toString(), "ticketNo", t.getTicketNo(), "priority", t.getPriority(),
                        "status", "PENDING", "createdAt", t.getCreatedAt(), "slaDeadline", t.getSlaDeadline(),
                        "source", t.getSource(), "fileIds", f.fileIds().stream().map(Object::toString).toList());
            } catch (DuplicateKeyException ex) {
                if (attempt == 2) {
                    throw new BizException(BizCode.INTERNAL, "TICKET_NO_GENERATION_FAILED", "工单号生成失败，请重试");
                }
            }
        }
        throw new IllegalStateException();
    }

    /** 险情登记事务内保存新单并初始冻结；整个事件事务失败时一并回滚。 */
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long createEmergency(long uid, Form input) {
        Form form = validate(input);
        require("HIGH".equals(form.priority()), "EMERGENCY_CONFIRM_REQUIRED", "请确认紧急报修");
        return save(uid, form, null, null, clock.instant().truncatedTo(ChronoUnit.MILLIS), true).getId();
    }

    /** 在同一事务里保存订单、附件、流转和审计。 */
    private Ticket save(long uid, Form f, String key, String hash, Instant now, boolean held) {
        Ticket existing = key == null ? null : tickets.find(uid, key);
        if (existing != null) {
            require(hash.equals(existing.getRequestHash()), "KEY_REUSED", "请求内容已变化，请重新提交");
            return existing;
        }
        String status = tickets.lockCategory(f.categoryId());
        if (status == null) {
            throw new BizException(BizCode.NOT_FOUND, "CATEGORY_NOT_FOUND", "分类不存在");
        }
        require("ENABLED".equals(status), "CATEGORY_DISABLED", "分类已停用，请重新选择");
        List<String> codes = tickets.resolve(f.building(), f.buildingCode());
        require(codes.size() == 1, "BUILDING_INVALID", "请重新选择楼栋");
        Ticket t = new Ticket();
        StringBuilder number = new StringBuilder("RP").append(DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC).format(now));
        number.append('-');
        for (int i = 0; i < 6; i++) {
            number.append("ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".charAt(RANDOM.nextInt(32)));
        }
        t.setTicketNo(number.toString());
        t.setPriority(f.priority());
        t.setCreatedAt(now);
        t.setSlaDeadline(now.plus(hours().get(f.priority()), ChronoUnit.HOURS));
        t.setSource(f.source());
        t.setStatus("PENDING");
        t.setRequestHash(hash);
        tickets.insert(t, uid, f, codes.get(0), key);
        for (long id : f.fileIds().stream().sorted().toList()) {
            require(files.bind(id, uid, t.getId(), now) == 1, "ATTACHMENT_NOT_BINDABLE", "附件已失效，请重新上传");
        }
        TicketLog event = new TicketLog(t.getId(), uid, now, TraceIdUtil.current());
        logs.create(event);
        logs.audit(event);
        dispatch.enqueue(t.getId(), now, held);
        return t;
    }
}
