package edu.campus.repair.service;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.InventoryModels.ItemCreate;
import edu.campus.repair.common.dto.InventoryModels.ItemOption;
import edu.campus.repair.common.dto.InventoryModels.ItemPatch;
import edu.campus.repair.common.dto.InventoryModels.ItemView;
import edu.campus.repair.common.dto.InventoryModels.MovementCommand;
import edu.campus.repair.common.dto.InventoryModels.MovementView;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.mapper.InventoryMapper;
import edu.campus.repair.mapper.InventoryMapper.Entry;
import edu.campus.repair.mapper.InventoryMapper.ItemFilter;
import edu.campus.repair.mapper.InventoryMapper.ItemRow;
import edu.campus.repair.mapper.InventoryMapper.MovementFilter;
import edu.campus.repair.mapper.WorkerTaskCompletionMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 由管理员操作规格、库存与台账，维修工仅可在授权工单中查看选料。 */
@Service
@RequiredArgsConstructor
public class InventoryService {
    private static final int LIMIT = 1_000_000_000;
    private static final Set<String> MANUAL = Set.of("RECEIPT", "MANUAL_OUT", "ADJUST_IN", "ADJUST_OUT", "RETURN");
    private static final Set<String> WORKING = Set.of("ASSIGNED", "PROCESSING", "IN_PROGRESS");
    private final InventoryMapper mapper;
    private final WorkerTaskCompletionMapper tasks;
    private final CompletionInventoryService completion;
    private final Clock clock;

    /** 管理员按规格与低库存过滤台账。 */
    @Transactional(readOnly = true)
    public PageResult<ItemView> items(CurrentUser actor, String q, Boolean enabled, boolean lowOnly, int page, int size) {
        requireAdmin(actor, false);
        page(page, size);
        var filter = new ItemFilter(text(q, 120, false), enabled, lowOnly);
        return new PageResult<>(mapper.items(filter, size, offset(page, size)).stream()
                .map(InventoryService::view).toList(), mapper.countItems(filter), page, size);
    }

    /** 真实受派维修工从可完工工单查看启用规格。 */
    @Transactional(readOnly = true)
    public PageResult<ItemOption> options(CurrentUser actor, long ticket, String q, int page, int size) {
        completion.requireWorker(actor);
        var task = tasks.task(ticket, false);
        if (task == null || !Objects.equals(task.assignee(), actor.id()) || !WORKING.contains(task.status())) {
            throw new BizException(BizCode.FORBIDDEN, "INVENTORY_USE_DENIED", "仅可为自己当前可完工的工单选择备件");
        }
        page(page, size);
        var filter = new ItemFilter(text(q, 120, false), true, false);
        return new PageResult<>(mapper.items(filter, size, offset(page, size)).stream()
                .map(item -> new ItemOption(Long.toString(item.id()), item.name(), item.spec(), item.unit(), item.onHand()))
                .toList(), mapper.countItems(filter), page, size);
    }

    /** 新建物品规格时只允许创建零余额台账。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ItemView create(CurrentUser actor, ItemCreate command) {
        requireAdmin(actor, true);
        if (command == null) {
            throw badBody();
        }
        String requested = text(command.skuCode(), 64, false).toUpperCase(Locale.ROOT);
        if (!requested.isEmpty() && !requested.matches("[A-Z0-9][A-Z0-9._-]{0,63}")) {
            throw invalid("INVENTORY_SKU_INVALID", "物品编码须由字母、数字、点、下划线或连字符组成");
        }
        String name = text(command.name(), 100, true);
        String spec = text(command.spec(), 120, false);
        String unit = text(command.unit(), 16, true);
        int threshold = command.lowThreshold() == null ? 0 : quantity(command.lowThreshold(), true);
        long id;
        try {
            String code = requested.isEmpty() ? "TMP-BJ-" + UUID.randomUUID() : requested;
            id = mapper.insertItem(code, name, spec, unit, threshold, now());
            if (requested.isEmpty()) {
                assignItemCode(id, code);
            }
        } catch (DuplicateKeyException e) {
            throw conflict("INVENTORY_SKU_EXISTS", "物品编码已存在");
        }
        auditInventory(actor.id(), "INVENTORY_ITEM_CREATED", id, "{}", snapshot(name, spec, threshold, true, 0));
        return view(mapper.item(id, false));
    }

    /** 在同一事务内用自增编号生成编码；历史手工编码占用时保留原记录。 */
    private void assignItemCode(long id, String provisional) {
        String base = String.format(Locale.ROOT, "BJ-%06d", id);
        for (int suffix = 0; suffix <= 32; suffix++) {
            String candidate = suffix == 0 ? base : base + "-" + suffix;
            try {
                if (!mapper.finalizeItemCode(id, provisional, candidate)) {
                    throw new IllegalStateException("Could not finalize inventory item code");
                }
                return;
            } catch (DuplicateKeyException occupied) {
                if (suffix == 32) {
                    throw occupied;
                }
            }
        }
    }

    /** 修改带版本的物品档案；余额非零的物品不能停用。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ItemView patch(CurrentUser actor, long id, ItemPatch command) {
        requireAdmin(actor, true);
        if (command == null || command.metadataVersion() == null || command.metadataVersion() < 0) {
            throw invalid("INVENTORY_VERSION_REQUIRED", "请刷新库存档案后再编辑");
        }
        var current = item(id);
        if (current.version() != command.metadataVersion()) {
            throw conflict("INVENTORY_VERSION_CONFLICT", "库存档案已更新，请刷新");
        }
        String name = command.name() == null ? current.name() : text(command.name(), 100, true);
        String spec = command.spec() == null ? current.spec() : text(command.spec(), 120, false);
        int threshold = command.lowThreshold() == null ? current.threshold() : quantity(command.lowThreshold(), true);
        boolean enabled = command.enabled() == null ? current.enabled() : command.enabled();
        if (!enabled && current.onHand() != 0) {
            throw conflict("INVENTORY_ITEM_HAS_STOCK", "此物品仍有库存，请先处理实物后再停用");
        }
        if (current.name().equals(name) && current.spec().equals(spec) && current.threshold() == threshold && current.enabled() == enabled) {
            return view(current);
        }
        if (!mapper.updateMetadata(id, current.version(), name, spec, threshold, enabled, now())) {
            throw conflict("INVENTORY_VERSION_CONFLICT", "库存档案已更新，请刷新");
        }
        auditInventory(actor.id(), "INVENTORY_ITEM_UPDATED", id,
                snapshot(current.name(), current.spec(), current.threshold(), current.enabled(), current.version()),
                snapshot(name, spec, threshold, enabled, current.version() + 1));
        return view(mapper.item(id, false));
    }

    /** 查询管理员专用的库存流水。 */
    @Transactional(readOnly = true)
    public PageResult<MovementView> movements(CurrentUser actor, String item, String ticket, String type, Instant from, Instant to,
            int page, int size) {
        requireAdmin(actor, false);
        page(page, size);
        if (from != null && to != null && !from.isBefore(to)) {
            throw invalid("INVENTORY_DATE_INVALID", "结束时间必须晚于开始时间");
        }
        String normalized = type == null || type.isBlank() ? null : type;
        if (normalized != null && !MANUAL.contains(normalized) && !"COMPLETION_USE".equals(normalized)) {
            throw invalid("INVENTORY_MOVEMENT_TYPE", "无效的库存流水类型");
        }
        var filter = new MovementFilter(optionalId(item), optionalId(ticket), normalized, from, to);
        return new PageResult<>(mapper.movements(filter, size, offset(page, size)), mapper.countMovements(filter), page, size);
    }

    /** 一次手工命令登记一项出入库；同管理员账号先加锁以序列化跨 SKU 的命令键重放。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MovementView move(CurrentUser actor, MovementCommand command) {
        requireAdmin(actor, true);
        if (command == null) {
            throw badBody();
        }
        String key = text(command.commandId(), 64, true);
        if (!key.matches("[A-Za-z0-9_-]{8,64}")) {
            throw invalid("INVENTORY_COMMAND_INVALID", "库存操作编号格式无效，请重新提交");
        }
        long id = id(command.itemId());
        String type = text(command.type(), 20, true);
        if (!MANUAL.contains(type)) {
            throw invalid("INVENTORY_MOVEMENT_TYPE", "不能手工登记此类库存变动");
        }
        int quantity = quantity(command.quantity(), false);
        boolean returning = "RETURN".equals(type);
        String reason = text(command.reason(), 300, returning || type.startsWith("ADJUST_"));
        Long original = optionalId(command.originalMovementId());
        if ((original != null) != returning) {
            throw invalid("INVENTORY_RETURN_REFERENCE", "实际退料须关联原出库记录");
        }
        var previous = mapper.byCommand(actor.id(), key);
        if (previous != null) {
            if (previous.itemId() != id || !previous.type().equals(type) || previous.quantity() != quantity
                    || !Objects.equals(previous.reason(), reason) || !Objects.equals(previous.original(), original)) {
                throw conflict("INVENTORY_COMMAND_CHANGED", "同一库存操作编号已用于不同内容");
            }
            return mapper.movement(previous.id());
        }
        var item = item(id);
        if (!item.enabled()) {
            throw conflict("INVENTORY_ITEM_UNAVAILABLE", "此物品已停用，请先恢复启用");
        }
        if (returning) {
            verifyReturn(item, original, quantity);
        }
        boolean out = "MANUAL_OUT".equals(type) || "ADJUST_OUT".equals(type);
        if (out && item.onHand() < quantity) {
            throw insufficient(item, quantity);
        }
        long after = (long) item.onHand() + (out ? -quantity : quantity);
        if (after > LIMIT) {
            throw invalid("INVENTORY_BALANCE_LIMIT", "入库后的库存超过系统允许范围");
        }
        Timestamp now = now();
        if (!mapper.updateBalance(item, (int) after, out ? quantity : 0, now)) {
            throw conflict("INVENTORY_BALANCE_CHANGED", "库存已变化，请刷新后重试");
        }
        long entry = mapper.insertMovement(new Entry(item, type, out ? "OUT" : "IN", quantity, (int) after,
                actor.id(), now, reason, null, null, null, key, original));
        return mapper.movement(entry);
    }

    /** 持有原 SKU 锁时检查实物退回，防止两笔退料合计超原实发。 */
    private void verifyReturn(ItemRow item, long original, int quantity) {
        var entry = mapper.original(original);
        if (entry == null || entry.itemId() != item.id()
                || !Set.of("MANUAL_OUT", "COMPLETION_USE").contains(entry.type())) {
            throw invalid("INVENTORY_RETURN_REFERENCE", "原出库记录不符合退料条件");
        }
        if (mapper.returned(original) + quantity > entry.quantity()) {
            throw invalid("INVENTORY_RETURN_EXCESS", "累计退料数量不能超过原出库数量");
        }
    }

    /** 管理身份须仍有效；写操作在 SKU 之前先锁账号以固定权限和命令键。 */
    private void requireAdmin(CurrentUser actor, boolean lock) {
        if (actor == null || !actor.hasRole("ADMIN")
                || (lock && !mapper.lockActiveAccount(actor.id()))
                || !mapper.permitted(actor.id(), "ADMIN", "INVENTORY_MANAGE", false)) {
            throw new BizException(BizCode.FORBIDDEN, "INVENTORY_MANAGE_DENIED", "仅具备库存管理权限的管理员可操作");
        }
    }

    /** 获取管理员正在编辑的规格行并锁定。 */
    private ItemRow item(long id) {
        var item = mapper.item(id, true);
        if (item == null) {
            throw new BizException(BizCode.NOT_FOUND, "INVENTORY_ITEM_NOT_FOUND", "未找到此物品规格");
        }
        return item;
    }

    /** 使用应用时钟生成数据库时间。 */
    private Timestamp now() {
        return Timestamp.from(clock.instant());
    }

    /** 库存不足给出本单选用的具体物品、数量与余额。 */
    static BizException insufficient(ItemRow item, int quantity) {
        String spec = item.spec().isBlank() ? "" : "（" + item.spec() + "）";
        return invalid("INSUFFICIENT_STOCK", item.name() + spec + "库存不足：需要 " + quantity
                + "，当前 " + item.onHand() + " " + item.unit());
    }

    /** 接受数字字符串 ID，拒绝超范围、非正值或不规范输入。 */
    public static long id(String raw) {
        try {
            if (raw != null && raw.matches("[1-9][0-9]{0,18}")) {
                return Long.parseLong(raw);
            }
        } catch (NumberFormatException ignored) {
            // 与所有非法输入统一返回参数错误。
        }
        throw invalid("INVENTORY_ID_INVALID", "物品或工单编号无效");
    }

    /** 过滤字段可省略，实际提交不可用空字符串绕过必填。 */
    private static Long optionalId(String raw) {
        return raw == null || raw.isBlank() ? null : id(raw);
    }

    /** 校验数量、余额与阈值共同的上限，阈值例外允许 0。 */
    static int quantity(Integer value, boolean allowZero) {
        if (value == null || value < (allowZero ? 0 : 1) || value > LIMIT) {
            throw invalid("INVENTORY_QUANTITY_INVALID", allowZero ? "预警阈值须为非负整数" : "数量须为正整数且不超过十亿");
        }
        return value;
    }

    /** 判断文本大小并拒绝不可见控制字符。 */
    private static String text(String input, int max, boolean required) {
        String result = input == null ? "" : input.strip();
        if ((required && result.isEmpty()) || result.codePointCount(0, result.length()) > max
                || result.codePoints().anyMatch(Character::isISOControl)) {
            throw invalid("INVENTORY_TEXT_INVALID", "库存资料文字为空、过长或含无效字符");
        }
        return result;
    }

    /** 限制分页大小，列表与总数都由后端筛选。 */
    private static void page(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw invalid("INVENTORY_PAGE_INVALID", "无效的库存分页参数");
        }
    }

    /** 避免页号偏移量作整数乘法溢出。 */
    private static long offset(int page, int size) {
        return ((long) page - 1) * size;
    }

    /** 低库存严格小于阈值，停用项不预警。 */
    private static ItemView view(ItemRow item) {
        return new ItemView(Long.toString(item.id()), item.skuCode(), item.name(), item.spec(), item.unit(), item.onHand(),
                item.threshold(), item.enabled(), item.enabled() && item.onHand() < item.threshold(), item.version());
    }

    /** 记录关键档案变化，不另造出入库流水。 */
    private void auditInventory(long actor, String action, long id, String before, String after) {
        mapper.audit(actor, action, id, before, after);
    }

    /** 安全序列化库存元数据的审计快照，不附加账号或其它隐私字段。 */
    private static String snapshot(String name, String spec, int threshold, boolean enabled, int version) {
        return JsonNodeFactory.instance.objectNode().put("name", name).put("spec", spec)
                .put("lowThreshold", threshold).put("enabled", enabled).put("metadataVersion", version).toString();
    }

    /** 返回统一的无效请求提示。 */
    private static BizException badBody() {
        return invalid("INVENTORY_COMMAND_INVALID", "请填写库存操作信息");
    }

    /** 创建带固定原因编码的业务校验错误。 */
    static BizException invalid(String reason, String message) {
        return new BizException(BizCode.VALIDATION, reason, message);
    }

    /** 创建带固定原因编码的状态冲突。 */
    private static BizException conflict(String reason, String message) {
        return new BizException(BizCode.CONFLICT, reason, message);
    }
}
