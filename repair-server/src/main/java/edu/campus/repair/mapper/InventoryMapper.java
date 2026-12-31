package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.InventoryModels.MovementView;
import edu.campus.repair.util.TraceIdUtil;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** 库存余额、流水与按原工单授权后读取的完工用料持久层。 */
@Repository
@RequiredArgsConstructor
public class InventoryMapper {
    private static final String ITEM_FIELDS =
            "id,sku_code,name,spec,unit,on_hand,low_threshold,enabled,metadata_version";
    private static final String MOVEMENT_JOIN = """
             FROM inventory_movement m
             LEFT JOIN inventory_movement src ON src.id=m.original_movement_id
             LEFT JOIN ticket t ON t.id=COALESCE(m.ticket_id,src.ticket_id)
             JOIN user_account a ON a.id=m.actor_id
             LEFT JOIN user_profile p ON p.user_id=m.actor_id
            """;
    private static final String MOVEMENT_FIELDS = "SELECT m.*, t.id AS linked_ticket_id,t.ticket_no,"
            + "COALESCE(p.display_name,a.username) AS actor_name";
    private static final RowMapper<ItemRow> ITEM_ROW = (rs, n) -> new ItemRow(rs.getLong("id"),
            rs.getString("sku_code"), rs.getString("name"), rs.getString("spec"), rs.getString("unit"),
            rs.getInt("on_hand"), rs.getInt("low_threshold"), rs.getBoolean("enabled"), rs.getInt("metadata_version"));
    private final JdbcTemplate db;

    /** 当前 SKU 和余额。 */
    public record ItemRow(long id, String skuCode, String name, String spec, String unit, int onHand,
            int threshold, boolean enabled, int version) { }

    /** 台账查询条件，分页条件与总数查询复用同一谓词。 */
    public record ItemFilter(String query, Boolean enabled, boolean lowOnly) { }

    /** 流水查询条件，时间前闭后开。 */
    public record MovementFilter(Long itemId, Long ticketId, String type, Instant from, Instant to) { }

    /** 一笔流水写入参数，余额和规格沿用事务锁内真实快照。 */
    public record Entry(ItemRow item, String type, String direction, int quantity, int after, long actor,
            Timestamp at, String reason, Long ticket, Long log, Integer version, String commandKey, Long original) { }

    /** 重放或实际退料校验所需的不可变流水字段。 */
    public record Existing(long id, long itemId, String type, String direction, int quantity, String reason, Long original) { }

    /** 根据完工日志读取的原始领用与规格快照。 */
    public record Usage(long logId, long itemId, String name, String spec, String unit, int quantity) { }

    /** SQL 条件及绑定参数，不拼接用户值。 */
    private record Conditions(String sql, List<Object> args) { }

    /** 可排他锁住当前账号，在读取 SKU 之前序列化同管理员的重复命令。 */
    public boolean lockActiveAccount(long accountId) {
        return db.query("SELECT status FROM user_account WHERE id=? FOR UPDATE",
                (rs, n) -> rs.getString(1), accountId).stream().findFirst().filter("ACTIVE"::equals).isPresent();
    }

    /** 重新检查有效角色权限，不依赖过期登录态；维修工需排除管理员身份。 */
    public boolean permitted(long actor, String role, String permission, boolean excludeAdmin) {
        String query = """
                SELECT COUNT(*) FROM user_account a
                JOIN user_role ur ON ur.user_id=a.id JOIN `role` r ON r.id=ur.role_id
                JOIN role_permission rp ON rp.role_id=r.id JOIN permission p ON p.id=rp.permission_id
                WHERE a.id=? AND a.status='ACTIVE' AND r.code=? AND p.code=?
                """;
        if (excludeAdmin) {
            query += """
                     AND NOT EXISTS (SELECT 1 FROM user_role ar JOIN `role` adm ON adm.id=ar.role_id
                         WHERE ar.user_id=a.id AND adm.code='ADMIN')
                    """;
        }
        return db.queryForObject(query, Integer.class, actor, role, permission) == 1;
    }

    /** 按查询条件分页查询规格。 */
    public List<ItemRow> items(ItemFilter filter, int limit, long offset) {
        var where = itemConditions(filter);
        var args = new ArrayList<>(where.args());
        args.add(limit);
        args.add(offset);
        return db.query("SELECT " + ITEM_FIELDS + " FROM inventory_item" + where.sql()
                + " ORDER BY name,id LIMIT ? OFFSET ?", ITEM_ROW, args.toArray());
    }

    /** 统计同一过滤条件下的规格总数。 */
    public long countItems(ItemFilter filter) {
        var where = itemConditions(filter);
        return db.queryForObject("SELECT COUNT(*) FROM inventory_item" + where.sql(),
                Long.class, where.args().toArray());
    }

    /** 构建同时用于分页和总数的规格过滤条件。 */
    private static Conditions itemConditions(ItemFilter filter) {
        var sql = new StringBuilder(" WHERE 1=1");
        var args = new ArrayList<>();
        if (!filter.query().isEmpty()) {
            String like = "%" + filter.query().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            sql.append(" AND (name LIKE ? ESCAPE '!' OR sku_code LIKE ? ESCAPE '!' OR spec LIKE ? ESCAPE '!')");
            Collections.addAll(args, like, like, like);
        }
        if (filter.enabled() != null) {
            sql.append(" AND enabled=?");
            args.add(filter.enabled());
        }
        if (filter.lowOnly()) {
            sql.append(" AND enabled=TRUE AND on_hand<low_threshold");
        }
        return new Conditions(sql.toString(), args);
    }

    /** 读取一个规格，变动时由调用方按稳定顺序取行锁。 */
    public ItemRow item(long id, boolean lock) {
        return db.query("SELECT " + ITEM_FIELDS + " FROM inventory_item WHERE id=?" + (lock ? " FOR UPDATE" : ""),
                ITEM_ROW, id).stream().findFirst().orElse(null);
    }

    /** 新建零库存台账，只保存规格和预警设置。 */
    public long insertItem(String code, String name, String spec, String unit, int threshold, Timestamp now) {
        var key = new GeneratedKeyHolder();
        db.update(c -> {
            var statement = c.prepareStatement("""
                    INSERT INTO inventory_item(sku_code,name,spec,unit,low_threshold,created_at,updated_at)
                    VALUES (?,?,?,?,?,?,?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, code);
            statement.setString(2, name);
            statement.setString(3, spec);
            statement.setString(4, unit);
            statement.setInt(5, threshold);
            statement.setTimestamp(6, now);
            statement.setTimestamp(7, now);
            return statement;
        }, key);
        return key.getKey().longValue();
    }

    /** 创建事务内替换临时编码，不修改已发布编码。 */
    public boolean finalizeItemCode(long id, String provisionalCode, String code) {
        return db.update("UPDATE inventory_item SET sku_code=? WHERE id=? AND sku_code=?", code, id, provisionalCode)
                == 1;
    }

    /** 只检查元数据版本，不覆盖并发出入库的余额。 */
    public boolean updateMetadata(long id, int version, String name, String spec, int threshold, boolean enabled, Timestamp now) {
        return db.update("""
                UPDATE inventory_item SET name=?,spec=?,low_threshold=?,enabled=?,metadata_version=metadata_version+1,updated_at=?
                WHERE id=? AND metadata_version=?
                """, name, spec, threshold, enabled, now, id, version) == 1;
    }

    /** 在余额行锁内应用变动，并用条件更新再次防止不足或脏写。 */
    public boolean updateBalance(ItemRow item, int after, int required, Timestamp now) {
        return db.update("UPDATE inventory_item SET on_hand=?,updated_at=? WHERE id=? AND on_hand=? AND on_hand>=?",
                after, now, item.id(), item.onHand(), required) == 1;
    }

    /** 持久化一笔不可变台账流水。 */
    public long insertMovement(Entry entry) {
        var key = new GeneratedKeyHolder();
        db.update(c -> {
            var statement = c.prepareStatement("""
                    INSERT INTO inventory_movement (item_id,direction,reason_type,positive_qty,before_qty,after_qty,
                        actor_id,happened_at,reason,ticket_id,completion_log_id,completion_version,sku_snapshot,
                        name_snapshot,spec_snapshot,unit_snapshot,manual_command_key,original_movement_id)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """, Statement.RETURN_GENERATED_KEYS);
            var item = entry.item();
            Object[] values = {item.id(), entry.direction(), entry.type(), entry.quantity(), item.onHand(),
                entry.after(), entry.actor(), entry.at(), entry.reason(), entry.ticket(), entry.log(), entry.version(),
                item.skuCode(), item.name(), item.spec(), item.unit(), entry.commandKey(), entry.original()};
            for (int i = 0; i < values.length; i++) {
                if (values[i] == null) {
                    int sqlType = switch (i) {
                        case 9, 10, 17 -> java.sql.Types.BIGINT;
                        case 11 -> java.sql.Types.INTEGER;
                        default -> java.sql.Types.VARCHAR;
                    };
                    statement.setNull(i + 1, sqlType);
                } else {
                    statement.setObject(i + 1, values[i]);
                }
            }
            return statement;
        }, key);
        return key.getKey().longValue();
    }

    /** 元数据变更写入已有审计表，不产生库存流水。 */
    public void audit(long actor, String action, long item, String before, String after) {
        db.update("""
                INSERT INTO audit_log(actor_user_id,action,resource_type,resource_id,result,before_data,after_data,trace_id)
                VALUES (?,?,'INVENTORY_ITEM',?,'SUCCESS',?,?,?)
                """, actor, action, item, before, after, TraceIdUtil.current());
    }

    /** 查询管理员自己的原命令结果，调用方先取得账号锁。 */
    public Existing byCommand(long actor, String commandKey) {
        return db.query("SELECT * FROM inventory_movement WHERE actor_id=? AND manual_command_key=?",
                (rs, n) -> existing(rs), actor, commandKey).stream().findFirst().orElse(null);
    }

    /** 读取退料关联的原出库行，不锁定工单或完工日志。 */
    public Existing original(long id) {
        return db.query("SELECT * FROM inventory_movement WHERE id=?",
                (rs, n) -> existing(rs), id).stream().findFirst().orElse(null);
    }

    /** 在物品行锁内计算某笔既有出库已实际退回的数量。 */
    public long returned(long originalId) {
        return db.queryForObject("SELECT COALESCE(SUM(positive_qty),0) FROM inventory_movement WHERE original_movement_id=?",
                Long.class, originalId);
    }

    /** 映射重放或退料需要的字段。 */
    private static Existing existing(ResultSet rs) throws SQLException {
        return new Existing(rs.getLong("id"), rs.getLong("item_id"), rs.getString("reason_type"),
                rs.getString("direction"), rs.getInt("positive_qty"), rs.getString("reason"),
                rs.getObject("original_movement_id", Long.class));
    }

    /** 读取一笔已经写入的管理员流水详情。 */
    public MovementView movement(long id) {
        return db.query(MOVEMENT_FIELDS + MOVEMENT_JOIN + " WHERE m.id=?",
                (rs, n) -> movementView(rs), id).stream().findFirst().orElseThrow();
    }

    /** 读取一页库存流水。 */
    public List<MovementView> movements(MovementFilter filter, int limit, long offset) {
        var where = movementConditions(filter);
        var args = new ArrayList<>(where.args());
        args.add(limit);
        args.add(offset);
        return db.query(MOVEMENT_FIELDS + MOVEMENT_JOIN + where.sql() + " ORDER BY m.happened_at DESC,m.id DESC LIMIT ? OFFSET ?",
                (rs, n) -> movementView(rs), args.toArray());
    }

    /** 统计同一过滤条件下的库存流水数量。 */
    public long countMovements(MovementFilter filter) {
        var where = movementConditions(filter);
        return db.queryForObject("SELECT COUNT(*)" + MOVEMENT_JOIN + where.sql(), Long.class, where.args().toArray());
    }

    /** 按库存规格、关联工单、类型与时间组合过滤。 */
    private static Conditions movementConditions(MovementFilter filter) {
        var sql = new StringBuilder(" WHERE 1=1");
        var args = new ArrayList<>();
        append(sql, args, " AND m.item_id=?", filter.itemId());
        append(sql, args, " AND (m.ticket_id=? OR src.ticket_id=?)", filter.ticketId(), filter.ticketId());
        append(sql, args, " AND m.reason_type=?", filter.type());
        append(sql, args, " AND m.happened_at>=?", filter.from() == null ? null : Timestamp.from(filter.from()));
        append(sql, args, " AND m.happened_at<?", filter.to() == null ? null : Timestamp.from(filter.to()));
        return new Conditions(sql.toString(), args);
    }

    /** 仅在过滤参数存在时附加固定 SQL 片段。 */
    private static void append(StringBuilder sql, List<Object> args, String clause, Object... params) {
        if (params.length > 0 && params[0] != null) {
            sql.append(clause);
            Collections.addAll(args, params);
        }
    }

    /** 按已授权完工日志批量读取，按 SKU 稳定排序。 */
    public List<Usage> usages(Collection<Long> logIds) {
        if (logIds.isEmpty()) {
            return List.of();
        }
        String markers = String.join(",", Collections.nCopies(logIds.size(), "?"));
        return db.query("""
                SELECT completion_log_id,item_id,name_snapshot,spec_snapshot,unit_snapshot,positive_qty
                FROM inventory_movement WHERE completion_log_id IN (
                """ + markers + ") ORDER BY completion_log_id,item_id",
                (rs, n) -> new Usage(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getInt(6)), logIds.toArray());
    }

    /** 映射完整流水与通过原出库推导的只读工单关联。 */
    private static MovementView movementView(ResultSet rs) throws SQLException {
        return new MovementView(rs.getString("id"), rs.getString("item_id"), rs.getString("sku_snapshot"),
                rs.getString("name_snapshot"), rs.getString("spec_snapshot"), rs.getString("unit_snapshot"),
                rs.getString("reason_type"), rs.getString("direction"), rs.getInt("positive_qty"), rs.getInt("before_qty"),
                rs.getInt("after_qty"), rs.getString("actor_id"), rs.getString("actor_name"),
                rs.getTimestamp("happened_at").toInstant(), rs.getString("reason"), rs.getString("linked_ticket_id"),
                rs.getString("ticket_no"), rs.getString("original_movement_id"));
    }
}
