package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 智能排课邀请:管理员触发生成未来一周团课草案,系统逐教练派单
 * 草案聚合键=(resource_id,start_time),同键多条=顺延出的多位候选教练(seq递增)
 */
@Data
@TableName("slot_invite")
public class SlotInvite {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long resourceId;

    private Long coachId;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    private Integer capacity;

    private BigDecimal basePrice;

    /** 该草案第几位候选教练 */
    private Integer seq;

    /** PENDING待响应/ACCEPTED已接受/REJECTED已拒绝/EXPIRED已过期/CANCELLED已取消 */
    private String status;

    private LocalDateTime respondedAt;

    /** 邀请截止(min(now+12h,start-2h)),超时视为拒绝自动顺延 */
    private LocalDateTime expireAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
