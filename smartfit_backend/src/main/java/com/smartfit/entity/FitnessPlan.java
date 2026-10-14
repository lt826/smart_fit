package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI健身计划表 (VIP专享,计划与引用来源同存)
 */
@Data
@TableName("fitness_plan")
public class FitnessPlan {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 逻辑外键→member.user_id */
    private Long memberId;

    /** 目标: 增肌/减脂/塑形 */
    private String goal;

    /** 每周可练天数 */
    private Integer weeklyDays;

    /** 周计划内容(建议均需引用支撑) */
    private String planContent;

    /** 引用来源(JSON) */
    private String citations;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
