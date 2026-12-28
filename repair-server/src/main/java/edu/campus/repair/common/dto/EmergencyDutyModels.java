package edu.campus.repair.common.dto;

import java.time.Instant;
import java.util.List;

/** 正式险情值班安排的数据合同，与维修工接单配置分离。 */
public final class EmergencyDutyModels {
    private EmergencyDutyModels() { }

    /** 新建或更新班次；更新必须携带原版本。 */
    public record Command(List<Integer> days, String start, String end, String primaryId,
                          String backupId, Boolean enabled, Integer version) { }

    /** 周内班次投影，账号 ID 使用字符串避免前端精度损失。 */
    public record Shift(String id, List<Integer> days, String start, String end, String primaryId,
                        String primaryName, boolean primaryEligible, String backupId, String backupName,
                        boolean backupEligible, boolean enabled, int version) { }

    /** 本地星期和起止时间表示的无人完整覆盖区间。 */
    public record Gap(int day, String start, String end) { }

    /** 排班分页及全周覆盖情况；缺口不随列表筛选变化。 */
    public record Page(List<Shift> items, int page, int size, long total, List<Gap> gaps, String zone) { }

    /** 管理员可选择的启用维修工。 */
    public record Worker(String id, String name) { }

    /** 实际班次发生时刻及可用责任人，失效账号明确置空。 */
    public record Roster(long shiftId, int shiftVersion, Instant startsAt, Instant endsAt,
                         Long primaryId, Long backupId) { }
}
