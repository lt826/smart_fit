package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 预约留言表 (会员↔教练异步咨询,挂预约单)
 */
@Data
@TableName("message")
public class Message {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 逻辑外键→booking.id */
    private Long bookingId;

    /** 逻辑外键→user.id(发送方) */
    private Long senderId;

    /** 逻辑外键→user.id(接收方) */
    private Long receiverId;

    /** 留言内容 */
    private String content;

    /** 0未读 1已读 */
    private Integer isRead;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
