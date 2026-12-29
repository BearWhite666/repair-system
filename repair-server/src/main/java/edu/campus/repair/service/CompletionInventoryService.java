package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.InventoryModels.MaterialCommand;
import edu.campus.repair.common.dto.InventoryModels.MaterialView;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.InventoryMapper;
import edu.campus.repair.mapper.InventoryMapper.Entry;
import edu.campus.repair.mapper.InventoryMapper.ItemRow;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 只在原工单完工事务内校验、锁定和记录实际耗材。 */
@Service
@RequiredArgsConstructor
public class CompletionInventoryService {
    private static final int MAX_LINES = 20;
    private static final int LOG_BATCH = 500;
    private final InventoryMapper mapper;

    /** 由先取得的 SKU 行锁支持的用料计划，调用方不可伪造。 */
    public static final class Prepared {
        private final long actor;
        private final List<LockedLine> lines;

        /** 保存同一完工事务中的锁定快照。 */
        private Prepared(long actor, List<LockedLine> lines) {
            this.actor = actor;
            this.lines = List.copyOf(lines);
        }
    }

    /** 在稳定顺序下锁定的某个用料项目。 */
    private record LockedLine(ItemRow item, int quantity) { }

    /** 仅在已有险情、工单与账号锁之后调用；全部用料合格之前不改任何余额。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public Prepared lockAndValidate(CurrentUser actor, List<MaterialCommand> materials) {
        var normalized = normalize(materials);
        if (!normalized.isEmpty()) {
            requireWorker(actor);
        }
        var lines = new ArrayList<LockedLine>();
        normalized.forEach((id, quantity) -> {
            var item = mapper.item(id, true);
            if (item == null || !item.enabled()) {
                throw InventoryService.invalid("INVENTORY_ITEM_UNAVAILABLE", "所选备件已不可领用，请重新选择");
            }
            if (item.onHand() < quantity) {
                throw InventoryService.insufficient(item, quantity);
            }
            lines.add(new LockedLine(item, quantity));
        });
        return new Prepared(actor.id(), lines);
    }

    /** 绑定已生成的真实完工日志；在同一事务内登记实际扣减和不可变流水。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordForCompletion(Prepared prepared, long ticketId, long completionLogId, int completionVersion,
            long actorId, Timestamp now) {
        if (prepared.actor != actorId) {
            throw new IllegalStateException("库存领用的计划操作人与完工操作人不一致");
        }
        for (var line : prepared.lines) {
            var item = line.item();
            int after = item.onHand() - line.quantity();
            if (!mapper.updateBalance(item, after, line.quantity(), now)) {
                throw InventoryService.insufficient(item, line.quantity());
            }
            mapper.insertMovement(new Entry(item, "COMPLETION_USE", "OUT", line.quantity(), after,
                    actorId, now, null, ticketId, completionLogId, completionVersion, null, null));
        }
    }

    /** 省略列表保持旧客户端兼容；显式列表必须与原日志的实领项目完全一致。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void verifyReplay(CurrentUser actor, long completionLogId, List<MaterialCommand> materials) {
        if (materials == null) {
            return;
        }
        var normalized = normalize(materials);
        if (!normalized.isEmpty()) {
            requireWorker(actor);
        }
        var previous = new TreeMap<Long, Integer>();
        for (var entry : mapper.usages(List.of(completionLogId))) {
            previous.put(entry.itemId(), entry.quantity());
        }
        if (!previous.equals(normalized)) {
            throw new BizException(BizCode.CONFLICT, "INVENTORY_USAGE_CHANGED", "本轮维修已完成，提交的领用与原记录不一致");
        }
    }

    /** 仅供已执行工单详情授权的调用方按日志 ID 批量读，不返回余额、操作人或全库数据。 */
    public Map<Long, List<MaterialView>> materialsByLogIds(Collection<Long> completionLogIds) {
        var result = new LinkedHashMap<Long, List<MaterialView>>();
        var logIds = completionLogIds.stream().distinct().toList();
        for (int i = 0; i < logIds.size(); i += LOG_BATCH) {
            for (var entry : mapper.usages(logIds.subList(i, Math.min(i + LOG_BATCH, logIds.size())))) {
                result.computeIfAbsent(entry.logId(), id -> new ArrayList<>())
                        .add(new MaterialView(entry.name(), entry.spec(), entry.unit(), entry.quantity()));
            }
        }
        result.replaceAll((id, lines) -> List.copyOf(lines));
        return Map.copyOf(result);
    }

    /** 检查真实维修工库存领用权限；同一完工事务的上游负责锁账号及核验受派。 */
    void requireWorker(CurrentUser actor) {
        if (actor == null || !actor.hasRole("WORKER") || actor.hasRole("ADMIN") || !actor.hasPermission("INVENTORY_USE")
                || !mapper.permitted(actor.id(), "WORKER", "INVENTORY_USE", true)) {
            throw new BizException(BizCode.FORBIDDEN, "INVENTORY_USE_DENIED", "仅有权限的受派维修工可领用备件");
        }
    }

    /** 按数值 ID 规范化，拒绝重复、空行和非正整数。 */
    private static Map<Long, Integer> normalize(List<MaterialCommand> materials) {
        var normalized = new TreeMap<Long, Integer>();
        if (materials == null) {
            return normalized;
        }
        if (materials.size() > MAX_LINES) {
            throw InventoryService.invalid("INVENTORY_USAGE_LIMIT", "一次完工最多登记 20 个备件规格");
        }
        for (var material : materials) {
            if (material == null) {
                throw InventoryService.invalid("INVENTORY_USAGE_INVALID", "领用项不能为空");
            }
            long id = InventoryService.id(material.itemId());
            int quantity = InventoryService.quantity(material.quantity(), false);
            if (normalized.putIfAbsent(id, quantity) != null) {
                throw InventoryService.invalid("INVENTORY_USAGE_DUPLICATE", "同一备件规格只能登记一次");
            }
        }
        return normalized;
    }
}
