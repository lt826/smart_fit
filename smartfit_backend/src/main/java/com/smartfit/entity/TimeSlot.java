package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 场次/时段实例表 (预约的直接目标)
 * 并发安全: booked_count 条件更新 + version 乐观锁兜底
 */
@Data
@TableName("time_slot")
public class TimeSlot {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 物理外键→resource.id */
    private Long resourceId;

    /** 逻辑外键→user.id(团课/私教必填,场地为空) */
    private Long coachId;

    /** 逻辑外键→slot_template.id(手动场次为空) */
    private Long templateId;

    /** 开始时间 */
    private LocalDateTime startTime;

    /** 结束时间 */
    private LocalDateTime endTime;

    /** 总名额 */
    private Integer capacity;

    /** 已约名额 */
    private Integer bookedCount;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 基准价 */
    private BigDecimal basePrice;

    /** 准入等级: 0全部 1仅VIP */
    private Integer minLevel;

    /** 状态: 0开放 1满员 2已取消 3已结束 */
    private Integer status;

    /** 教练侧隐藏(软删除) */
    private Integer coachHidden;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
