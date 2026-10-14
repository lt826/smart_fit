package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审核记录表 (确认/驳回留痕,审核人兼容教练和管理员)
 */
@Data
@TableName("audit_record")
public class AuditRecord {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 物理外键→booking.id */
    private Long bookingId;

    /** 逻辑外键→user.id(教练或管理员) */
    private Long auditorId;

    /** 动作: CONFIRM确认/REJECT驳回 */
    private String action;

    /** 审核意见 */
    private String comment;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
