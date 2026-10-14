package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 信用分变动表 (爽约扣分/核销恢复,可关联预约单审计)
 */
@Data
@TableName("credit_log")
public class CreditLog {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 逻辑外键→member.user_id */
    private Long memberId;

    /** 分值变化(正负)。change为MySQL保留字,SQL中需反引号 */
    @TableField("`change`")
    private Integer change;

    /** 原因: 爽约/超期取消/正常核销等 */
    private String reason;

    /** 关联预约单(可空) */
    private Long bookingId;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
