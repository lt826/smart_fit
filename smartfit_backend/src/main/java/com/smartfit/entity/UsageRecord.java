package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 使用记录表 (核销与爽约,利用率/工作量统计的数据源)
 */
@Data
@TableName("usage_record")
public class UsageRecord {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 物理外键→booking.id */
    private Long bookingId;

    /** 逻辑外键→user.id(核销人,场地可空) */
    private Long coachId;

    /** 签到核销时间 */
    private LocalDateTime checkinTime;

    /** 状态: 1正常核销 0爽约(超时未签到) */
    private Integer status;

    /** 备注 */
    private String remark;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
