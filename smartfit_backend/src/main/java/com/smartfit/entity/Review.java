package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 服务评价表 (一单一评: booking_id 唯一;仅已核销可评-应用层校验)
 */
@Data
@TableName("review")
public class Review {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 物理外键→booking.id(唯一,一单一评) */
    private Long bookingId;

    /** 逻辑外键→member.user_id */
    private Long memberId;

    /** 逻辑外键→user.id(场地类为空) */
    private Long coachId;

    /** 逻辑外键→resource.id */
    private Long resourceId;

    /** 评分1-5星 */
    private Integer score;

    /** 评价内容 */
    private String content;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
