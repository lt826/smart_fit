package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 候补队列表 (满员场次排队,取消释放时按序递补)
 */
@Data
@TableName("waitlist")
public class Waitlist {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 逻辑外键→time_slot.id */
    private Long slotId;

    /** 逻辑外键→member.user_id */
    private Long memberId;

    /** WAITING排队/PROMOTED已递补/EXPIRED过期/CANCELLED取消 */
    private String status;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
