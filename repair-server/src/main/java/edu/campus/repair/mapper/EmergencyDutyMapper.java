package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.EmergencyDutyModels.Worker;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** 值班规则持久化，写入应先锁排班守卫行。 */
@Repository
@RequiredArgsConstructor
public class EmergencyDutyMapper {
    private static final String WORKER_ROLE = """
            EXISTS (SELECT 1 FROM user_role ur JOIN `role` r ON r.id=ur.role_id
                    WHERE ur.user_id=a.id AND r.code='WORKER')
            AND NOT EXISTS (SELECT 1 FROM user_role ur JOIN `role` r ON r.id=ur.role_id
                            WHERE ur.user_id=a.id AND r.code='ADMIN')
            """;
    private static final String SELECT = """
            SELECT s.*,p.display_name AS primary_name,b.display_name AS backup_name
            FROM emergency_duty_shift s LEFT JOIN user_profile p ON p.user_id=s.primary_id
            LEFT JOIN user_profile b ON b.user_id=s.backup_id
            """;
    private final JdbcTemplate jdbc;

    /** 以整数分钟与位掩码保存周重复班次，不依赖文本时间比较。 */
    public record Row(long id, int daysMask, int start, int end, long primaryId, String primaryName,
                      long backupId, String backupName, boolean enabled, int version) { }

    /** 串行化跨班次的冲突检查和写入。 */
    public void lockSchedule() {
        jdbc.queryForObject("SELECT id FROM emergency_duty_guard WHERE id=1 FOR UPDATE", Integer.class);
    }

    /** 锁账号并重查角色，防止将无效账号写入启用班次。 */
    public boolean lockEligible(long id) {
        var status = jdbc.queryForList("SELECT status FROM user_account WHERE id=? FOR UPDATE", String.class, id);
        return status.size() == 1 && "ACTIVE".equals(status.get(0)) && eligible(id);
    }

    /** 班次选择和接管入口实时核验资格，不能依赖旧快照。 */
    public boolean eligible(long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM user_account a JOIN user_profile p ON p.user_id=a.id WHERE a.id=? AND a.status='ACTIVE' AND "
                + WORKER_ROLE, Integer.class, id) == 1;
    }

    /** 查询所有当前启用维修工，不返回私人联系方式。 */
    public List<Worker> workers() {
        return jdbc.query("""
                SELECT a.id,p.display_name FROM user_account a JOIN user_profile p ON p.user_id=a.id
                WHERE a.status='ACTIVE' AND
                """ + WORKER_ROLE + " ORDER BY p.display_name,a.id",
                (r, i) -> new Worker(r.getString(1), r.getString(2)));
    }

    /** 当前管理员配置列表。 */
    public List<Row> all() {
        return jdbc.query(SELECT + " ORDER BY s.id", this::row);
    }

    /** 当前启用的排班规则集合。 */
    public List<Row> active() {
        return jdbc.query(SELECT + " WHERE s.enabled=TRUE ORDER BY s.id", this::row);
    }

    /** 根据 ID 查询单个班次，未找到时返回 null。 */
    public Row get(long id) {
        return jdbc.query(SELECT + " WHERE s.id=?", this::row, id).stream().findFirst().orElse(null);
    }

    /** 插入新班次，返回实际数据库主键。 */
    public long create(Row row, long actor, Timestamp at) {
        var key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO emergency_duty_shift(days_mask,start_minute,end_minute,primary_id,backup_id,
                      enabled,updated_by,updated_at) VALUES (?,?,?,?,?,?,?,?)
                    """, new String[] {"id"});
            statement.setInt(1, row.daysMask());
            statement.setInt(2, row.start());
            statement.setInt(3, row.end());
            statement.setLong(4, row.primaryId());
            statement.setLong(5, row.backupId());
            statement.setBoolean(6, row.enabled());
            statement.setLong(7, actor);
            statement.setTimestamp(8, at);
            return statement;
        }, key);
        return java.util.Objects.requireNonNull(key.getKey()).longValue();
    }

    /** 版本条件更新，旧版本不能覆盖并发修改。 */
    public boolean update(Row row, long actor, Timestamp at) {
        return jdbc.update("""
                UPDATE emergency_duty_shift SET days_mask=?,start_minute=?,end_minute=?,primary_id=?,
                    backup_id=?,enabled=?,updated_by=?,updated_at=?,version=version+1 WHERE id=? AND version=?
                """, row.daysMask(), row.start(), row.end(), row.primaryId(), row.backupId(),
                row.enabled(), actor, at, row.id(), row.version()) == 1;
    }

    private Row row(ResultSet r, int index) throws SQLException {
        return new Row(r.getLong("id"), r.getInt("days_mask"), r.getInt("start_minute"), r.getInt("end_minute"),
                r.getLong("primary_id"), r.getString("primary_name"), r.getLong("backup_id"),
                r.getString("backup_name"), r.getBoolean("enabled"), r.getInt("version"));
    }
}
