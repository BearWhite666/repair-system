package edu.campus.repair.service;

import edu.campus.repair.common.dto.EmergencyDutyModels.Gap;
import edu.campus.repair.mapper.EmergencyDutyMapper.Row;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** 周重复值班区间的纯计算，不读取数据库或改变维修工状态。 */
public final class EmergencyDutyCalendar {
    private static final int DAY = 1440;
    private static final int WEEK = 7 * DAY;

    private EmergencyDutyCalendar() { }

    private record Interval(int start, int end) { }

    /** 转换 ISO 星期为数据库位掩码，拒绝重复、越界或空的星期列表。 */
    public static int daysMask(List<Integer> days) {
        DispatchService.require(days != null && !days.isEmpty() && days.size() <= 7,
                "DUTY_DAYS_INVALID", "请选择值班工作日");
        int mask = 0;
        for (Integer day : days) {
            DispatchService.require(day != null && day >= 1 && day <= 7 && (mask & (1 << (day - 1))) == 0,
                    "DUTY_DAYS_INVALID", "值班星期无效或重复");
            mask |= 1 << (day - 1);
        }
        return mask;
    }

    /** 将数据库位掩码转换回按 ISO 星期排序的列表。 */
    public static List<Integer> days(int mask) {
        return java.util.stream.IntStream.rangeClosed(1, 7)
                .filter(day -> (mask & (1 << (day - 1))) != 0).boxed().toList();
    }

    /** 解析严格 HH:mm 格式；午夜 00:00 合法，24:00 只用于缺口展示。 */
    public static int minute(String value) {
        DispatchService.require(value != null && value.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"),
                "DUTY_TIME_INVALID", "请使用 HH:mm 时间格式");
        var time = LocalTime.parse(value);
        return time.getHour() * 60 + time.getMinute();
    }

    /** 将整数分钟转换为规范显示值。 */
    public static String time(int minute) {
        return String.format(java.util.Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
    }

    /** 判断新启用班次与其他启用班次是否重叠；端点相接允许。 */
    public static boolean conflicts(Row candidate, List<Row> existing) {
        if (!candidate.enabled()) {
            return false;
        }
        var slots = intervals(candidate);
        for (Row row : existing) {
            if (row.id() != candidate.id() && row.enabled()) {
                for (Interval a : slots) {
                    for (Interval b : intervals(row)) {
                        if (overlap(a, b)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /** 返回未被完整有效双岗覆盖的每日区间，包括周日跨周的情况。 */
    public static List<Gap> gaps(List<Row> eligibleRows) {
        boolean[] covered = new boolean[WEEK];
        for (Row row : eligibleRows) {
            if (row.enabled()) {
                for (Interval slot : intervals(row)) {
                    java.util.Arrays.fill(covered, slot.start(), slot.end(), true);
                }
            }
        }
        List<Gap> result = new ArrayList<>();
        for (int day = 0; day < 7; day++) {
            int from = day * DAY;
            int end = from + DAY;
            int point = from;
            while (point < end) {
                if (covered[point]) {
                    point++;
                } else {
                    int start = point;
                    while (point < end && !covered[point]) {
                        point++;
                    }
                    result.add(new Gap(day + 1, time(start - from), time(point - from)));
                }
            }
        }
        return List.copyOf(result);
    }

    private static List<Interval> intervals(Row row) {
        List<Interval> slots = new ArrayList<>();
        for (int day : days(row.daysMask())) {
            int start = (day - 1) * DAY + row.start();
            int end = (day - 1) * DAY + row.end() + (row.end() < row.start() ? DAY : 0);
            slots.add(new Interval(start, Math.min(end, WEEK)));
            if (end > WEEK) {
                slots.add(new Interval(0, end - WEEK));
            }
        }
        return slots;
    }

    private static boolean overlap(Interval a, Interval b) {
        return a.start() < b.end() && b.start() < a.end();
    }
}
