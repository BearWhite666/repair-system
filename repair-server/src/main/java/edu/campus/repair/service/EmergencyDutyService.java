package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.EmergencyDutyModels.Command;
import edu.campus.repair.common.dto.EmergencyDutyModels.Page;
import edu.campus.repair.common.dto.EmergencyDutyModels.Roster;
import edu.campus.repair.common.dto.EmergencyDutyModels.Shift;
import edu.campus.repair.common.dto.EmergencyDutyModels.Worker;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.EmergencyDutyMapper;
import edu.campus.repair.mapper.EmergencyDutyMapper.Row;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 正式主备排班，临时险情责任与维修派单资格互不影响。 */
@Service
public class EmergencyDutyService {
    private final EmergencyDutyMapper db;
    private final DispatchService dispatch;
    private final ZoneId zone;

    /** 统一使用校区时区解释周重复时间，不依赖服务器所在时区。 */
    public EmergencyDutyService(EmergencyDutyMapper db, DispatchService dispatch,
                                @Value("${emergency.duty-zone:Asia/Shanghai}") String timeZone) {
        this.db = db;
        this.dispatch = dispatch;
        this.zone = ZoneId.of(timeZone);
    }

    /** 管理员班次分页、筛选和独立于筛选的全周缺班情况。 */
    public Page list(CurrentUser user, Boolean enabled, Integer day, int page, int size) {
        requireAdmin(user);
        DispatchService.require(page > 0 && page <= 100000 && size > 0 && size <= 100,
                "PAGE_INVALID", "分页参数无效");
        DispatchService.require(day == null || day >= 1 && day <= 7, "DUTY_DAYS_INVALID", "值班星期无效");
        List<Row> all = db.all();
        Set<Long> available = db.workers().stream().map(w -> Long.parseLong(w.id())).collect(Collectors.toSet());
        var filtered = all.stream().filter(r -> enabled == null || enabled == r.enabled())
                .filter(r -> day == null || EmergencyDutyCalendar.days(r.daysMask()).contains(day)).toList();
        var items = filtered.stream().skip((long) (page - 1) * size).limit(size)
                .map(r -> view(r, available.contains(r.primaryId()), available.contains(r.backupId()))).toList();
        var valid = all.stream().filter(Row::enabled)
                .filter(r -> available.contains(r.primaryId()) && available.contains(r.backupId())).toList();
        return new Page(items, page, size, filtered.size(), EmergencyDutyCalendar.gaps(valid), zone.getId());
    }

    /** 管理员选岗目录只返回启用的维修工。 */
    public List<Worker> workers(CurrentUser user) {
        requireAdmin(user);
        return db.workers();
    }

    /** 已获事件交接权限的服务调用此最小名单，不额外授予排班管理权限。 */
    List<Worker> eligibleWorkers() {
        return db.workers();
    }

    /** 班次写入与重叠检查串行化；不修改账号角色、签到或负载。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Shift save(CurrentUser user, Long id, Command command) {
        requireAdmin(user);
        DispatchService.require(command != null && command.enabled() != null,
                "DUTY_INVALID", "请填写值班配置");
        int days = EmergencyDutyCalendar.daysMask(command.days());
        int start = EmergencyDutyCalendar.minute(command.start());
        int end = EmergencyDutyCalendar.minute(command.end());
        DispatchService.require(start != end, "DUTY_TIME_INVALID", "开始和结束时间不能相同");
        long primary = DispatchWorkerService.id(command.primaryId());
        long backup = DispatchWorkerService.id(command.backupId());
        DispatchService.require(primary != backup, "DUTY_WORKER_INVALID", "主岗和备岗不能相同");
        db.lockSchedule();
        Row previous = id == null ? null : db.get(id);
        if (id != null && previous == null) {
            throw new BizException(BizCode.NOT_FOUND, "DUTY_NOT_FOUND", "值班配置不存在");
        }
        if (previous != null && (command.version() == null || command.version() != previous.version())) {
            throw DispatchService.conflict();
        }
        // 停用原班次时允许名单已失效；启用及更换名单始终校验账号。
        if (command.enabled() || previous == null || primary != previous.primaryId() || backup != previous.backupId()) {
            boolean first = db.lockEligible(Math.min(primary, backup));
            boolean second = db.lockEligible(Math.max(primary, backup));
            DispatchService.require(first && second, "DUTY_WORKER_INVALID", "请选择两个启用的维修工");
        }
        Row row = new Row(id == null ? 0 : id, days, start, end, primary, null, backup, null,
                command.enabled(), previous == null ? 0 : previous.version());
        if (EmergencyDutyCalendar.conflicts(row, db.active())) {
            throw new BizException(BizCode.CONFLICT, "DUTY_OVERLAP", "该值班时段与现有班次重叠");
        }
        long saved;
        if (id == null) {
            saved = db.create(row, user.id(), dispatch.now());
        } else {
            if (!db.update(row, user.id(), dispatch.now())) {
                throw DispatchService.conflict();
            }
            saved = id;
        }
        dispatch.audit(user.id(), "EMERGENCY_DUTY_SAVE", "EMERGENCY_DUTY", saved,
                "{\"enabled\":" + row.enabled() + "}");
        Row result = db.get(saved);
        return view(result, db.eligible(result.primaryId()), db.eligible(result.backupId()));
    }

    /** 查询指定真实时刻所在班次；班次缺失返回 null，失效责任人返回空 ID。 */
    public Roster current(Instant now) {
        LocalDate today = now.atZone(zone).toLocalDate();
        for (Row shift : db.active()) {
            for (LocalDate date : List.of(today.minusDays(1), today)) {
                if ((shift.daysMask() & (1 << (date.getDayOfWeek().getValue() - 1))) == 0) {
                    continue;
                }
                Instant start = date.atTime(LocalTime.of(shift.start() / 60, shift.start() % 60)).atZone(zone).toInstant();
                LocalDate endDate = shift.end() < shift.start() ? date.plusDays(1) : date;
                Instant end = endDate.atTime(LocalTime.of(shift.end() / 60, shift.end() % 60)).atZone(zone).toInstant();
                if (!now.isBefore(start) && now.isBefore(end)) {
                    return new Roster(shift.id(), shift.version(), start, end,
                            db.eligible(shift.primaryId()) ? shift.primaryId() : null,
                            db.eligible(shift.backupId()) ? shift.backupId() : null);
                }
            }
        }
        return null;
    }

    /** 事件锁之后锁排班守卫与实际接管账号，与保存班次和账号资格修改串行化。 */
    boolean lockClaimEligibility(long worker) {
        db.lockSchedule();
        return db.lockEligible(worker);
    }

    /** 正式接管前核验当前账号仍为启用维修工，不查询派单容量、签到或维修技能。 */
    public boolean eligible(long id) {
        return db.eligible(id);
    }

    private static Shift view(Row row, boolean primaryEligible, boolean backupEligible) {
        return new Shift(Long.toString(row.id()), EmergencyDutyCalendar.days(row.daysMask()),
                EmergencyDutyCalendar.time(row.start()), EmergencyDutyCalendar.time(row.end()),
                Long.toString(row.primaryId()), row.primaryName(), primaryEligible,
                Long.toString(row.backupId()), row.backupName(), backupEligible, row.enabled(), row.version());
    }

    private static void requireAdmin(CurrentUser user) {
        if (user == null || !user.hasRole("ADMIN")) {
            throw new BizException(BizCode.FORBIDDEN, "ADMIN_REQUIRED", "仅管理员可维护值班安排");
        }
    }
}
