package edu.campus.repair.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 用户资料实体，对应 user_profile 表。
 */
@TableName("user_profile")
@Getter
@Setter
@NoArgsConstructor
public class UserProfile {
    /** 用户 ID，与 user_account.id 一致。 */
    @TableId(value = "user_id", type = IdType.INPUT)
    private Long userId;

    /** 姓名。 */
    private String displayName;

    /** 手机号，展示时脱敏。 */
    private String phone;

    /** 学号/工号，唯一。 */
    private String employeeNo;

    /** 部门/院系。 */
    private String department;

    /** 负责楼栋；空表示不限。 */
    private String building;

    /** 技能分类 ID 数组（JSON 字符串）。 */
    private String skills;

    /** 并行工单上限。 */
    private Integer maxLoad = 5;
}