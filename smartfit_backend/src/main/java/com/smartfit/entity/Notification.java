package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 站内通知表 (审核结果/课前提醒/停课/信用变动统一收口)
 */
@Data
@TableName("notification")
public class Notification {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 逻辑外键→user.id */
    private Long userId;

    /** AUDIT审核/REMIND课前提醒/SUSPEND停课/CREDIT信用/SYSTEM系统 */
    private String type;

    /** 标题 */
    private String title;

    /** 内容 */
    private String content;

    /** 关联业务类型(如BOOKING/SLOT) */
    private String relatedType;

    /** 关联业务ID */
    private Long relatedId;

    /** 0未读 1已读 */
    private Integer isRead;

    /** 聚合条数(未读期间同类通知合并计数) */
    private Integer aggCount;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
