package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 开放时段规则表 (每周重复的模板,可批量生成场次)
 */
@Data
@TableName("slot_template")
public class SlotTemplate {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 物理外键→resource.id */
    private Long resourceId;

    /** 逻辑外键→user.id(团课/私教模板必填) */
    private Long coachId;

    /** 周几: 1周一 ... 7周日 */
    private Integer weekday;

    /** 开始时刻 */
    private LocalTime startTime;

    /** 结束时刻 */
    private LocalTime endTime;

    /** 每场容量 */
    private Integer capacity;

    /** 基准价 */
    private BigDecimal basePrice;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
