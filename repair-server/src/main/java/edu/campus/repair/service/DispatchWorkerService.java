package edu.campus.repair.service;

import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Maintains the dispatch-only skill map and the worker's own duty state. */
@Service
@RequiredArgsConstructor
public class DispatchWorkerService {
    private final JdbcClient db;
    private final DispatchRepository repository;
    private final DispatchService dispatch;
    private final org.springframework.context.ApplicationEventPublisher events;

    /** Dispatch setup only; user profiles and roles are not changed here. */
    public record Setup(Integer version, Integer maxLoad, List<String> categoryIds, List<String> buildingCodes) { }

    /** List worker accounts and directory choices for configuration. */
    public Map<String, Object> list(int page, int size) {
        DispatchService.require(page >= 1 && page <= 100000 && size >= 1 && size <= 100, "PAGE_INVALID", "分页参数无效");
        return Map.of("items", repository.workers((page - 1) * size, size),
                "total", repository.workerCount(), "size", size,
                "categories", db.sql("SELECT id,name FROM category WHERE status='ENABLED' ORDER BY sort_order,id")
                        .query((row, n) -> Map.of("id", row.getString(1), "label", row.getString(2))).list(),
                "buildings", db.sql("""
                        SELECT building_code,campus_name,zone_name,building_name FROM user_building_option
                        WHERE active=TRUE ORDER BY campus_name,zone_name,building_name
                        """).query((row, n) -> Map.of("id", row.getString(1), "label",
                                row.getString(2) + " / " + (row.getString(3) == null ? "" : row.getString(3) + " / ")
                                        + row.getString(4), "buildingCode", row.getString(1), "campusName", row.getString(2),
                                "zoneName", row.getString(3) == null ? "" : row.getString(3), "buildingName", row.getString(4))).list(), "page", page);
    }

    /** Read the current selection, including codes, without modifying the account. */
    public Map<String, Object> setup(long id) {
        DispatchService.require(repository.hasRole(id, "WORKER"), "WORKER_INVALID", "该账号不是维修工");
        var duty = duty(id);
        return Map.of("version", duty.get("version"), "maxLoad", duty.get("maxLoad"),
                "categoryIds", db.sql("SELECT category_id FROM dispatch_worker_skill WHERE worker_id=:id ORDER BY category_id")
                        .param("id", id).query(String.class).list(),
                "buildingCodes", db.sql("SELECT building_code FROM dispatch_worker_building WHERE worker_id=:id ORDER BY building_code")
                        .param("id", id).query(String.class).list());
    }

    /** Save set-valued skills and building coverage in one versioned transaction. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> save(long id, Setup setup, long admin) {
        DispatchService.require(setup != null && setup.version() != null && setup.maxLoad() != null
                        && setup.maxLoad() >= 1 && setup.maxLoad() <= 100,
                "WORKER_SETUP_INVALID", "请输入 1 至 100 的负载上限");
        var skills = setup.categoryIds();
        var buildings = setup.buildingCodes();
        DispatchService.require(skills != null && buildings != null && skills.size() <= 200 && buildings.size() <= 200,
                "WORKER_SETUP_INVALID", "技能和楼栋选项无效");
        String status = repository.lockAccount(id);
        DispatchService.require("ACTIVE".equals(status) && repository.hasRole(id, "WORKER"),
                "WORKER_INVALID", "该账号不是启用的维修工");
        int version = (int) duty(id).get("version");
        if (version != setup.version()) {
            throw DispatchService.conflict();
        }
        for (String raw : skills) {
            long category = id(raw);
            DispatchService.require(db.sql("SELECT COUNT(*) FROM category WHERE id=:id AND status='ENABLED'")
                    .param("id", category).query(Integer.class).single() == 1, "CATEGORY_INVALID", "请使用启用的故障分类");
        }
        for (String building : buildings) {
            DispatchService.require(building != null && building.length() <= 64
                            && db.sql("SELECT COUNT(*) FROM user_building_option WHERE building_code=:code AND active=TRUE")
                            .param("code", building).query(Integer.class).single() == 1,
                    "BUILDING_INVALID", "请使用启用的楼栋");
        }
        if (version == -1) {
            db.sql("INSERT INTO dispatch_worker_profile(worker_id,max_load) VALUES (:id,:cap)")
                    .param("id", id).param("cap", setup.maxLoad()).update();
        } else {
            db.sql("UPDATE dispatch_worker_profile SET max_load=:cap,version=version+1 WHERE worker_id=:id")
                    .param("id", id).param("cap", setup.maxLoad()).update();
        }
        db.sql("DELETE FROM dispatch_worker_skill WHERE worker_id=:id").param("id", id).update();
        db.sql("DELETE FROM dispatch_worker_building WHERE worker_id=:id").param("id", id).update();
        for (String value : skills.stream().distinct().toList()) {
            db.sql("INSERT INTO dispatch_worker_skill(worker_id,category_id) VALUES (:id,:value)")
                    .param("id", id).param("value", id(value)).update();
        }
        for (String value : buildings.stream().distinct().toList()) {
            db.sql("INSERT INTO dispatch_worker_building(worker_id,building_code) VALUES (:id,:value)")
                    .param("id", id).param("value", value).update();
        }
        dispatch.audit(admin, "DISPATCH_WORKER_SETUP", "WORKER", id, "{\"maxLoad\":" + setup.maxLoad() + "}");
        events.publishEvent(new DispatchDelivery.CapacityChanged());
        return setup(id);
    }

    /** Return duty and configuration readiness separately. */
    public Map<String, Object> duty(long id) {
        return db.sql("""
                SELECT w.on_duty,w.version,w.max_load,
                    EXISTS(SELECT 1 FROM dispatch_worker_skill s JOIN category c ON c.id=s.category_id
                           WHERE s.worker_id=w.worker_id AND c.status='ENABLED')
                FROM dispatch_worker_profile w WHERE w.worker_id=:id
                """).param("id", id).query((row, n) -> Map.<String, Object>of("onDuty", row.getBoolean(1),
                        "version", row.getInt(2), "maxLoad", row.getInt(3), "configured", row.getBoolean(4)))
                .optional().orElse(Map.of("onDuty", false, "version", -1, "maxLoad", 5, "configured", false));
    }

    /** A worker changes only their own duty status. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> changeDuty(long id, Boolean onDuty) {
        DispatchService.require(onDuty != null, "DUTY_INVALID", "请选择在岗状态");
        if (!"ACTIVE".equals(repository.lockAccount(id)) || !repository.hasRole(id, "WORKER")) {
            throw new BizException(BizCode.FORBIDDEN, "WORKER_REQUIRED", "仅启用的维修工可调整在岗状态");
        }
        Map<String, Object> current = duty(id);
        DispatchService.require(!onDuty || Boolean.TRUE.equals(current.get("configured")),
                "WORKER_NOT_CONFIGURED", "请联系管理员配置维修技能后再签到");
        if (current.get("onDuty").equals(onDuty)) {
            return current;
        }
        db.sql("""
                UPDATE dispatch_worker_profile SET on_duty=:duty,duty_changed_at=:at,version=version+1
                WHERE worker_id=:id
                """).param("duty", onDuty).param("at", dispatch.now()).param("id", id).update();
        if (Boolean.TRUE.equals(onDuty)) {
            events.publishEvent(new DispatchDelivery.CapacityChanged());
        }
        return duty(id);
    }

    /** Parse a positive record ID without accepting overflow or a client-chosen role. */
    public static long id(String raw) {
        try {
            if (raw != null && raw.matches("[0-9]{1,19}")) {
                long result = Long.parseLong(raw);
                if (result > 0) {
                    return result;
                }
            }
        } catch (NumberFormatException ignored) {
            // The response uses the standard validation code.
        }
        throw new BizException(BizCode.VALIDATION, "ID_INVALID", "编号无效");
    }
}
