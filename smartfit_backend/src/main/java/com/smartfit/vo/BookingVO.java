package com.smartfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 预约单(会员/教练/管理端通用展示)
 */
@Data
public class BookingVO {

    private Long id;

    private String bookingNo;

    private Long slotId;

    /** 场地号(仅venue类预约,1..capacity) */
    private Integer courtNo;

    private Long resourceId;

    private String resourceName;

    /** group团课/pt私教/venue场地 */
    private String resourceType;

    private Long coachId;

    private String coachName;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    /** PENDING_PAY/PENDING_AUDIT/CONFIRMED/COMPLETED/CANCELLED/REJECTED/NOSHOW */
    private String status;

    private BigDecimal basePrice;

    private BigDecimal discount;

    private BigDecimal payAmount;

    /** 6位签到码,待支付阶段不展示 */
    private String checkinCode;

    private LocalDateTime payDeadline;

    private String cancelReason;

    private LocalDateTime createdAt;

    /** 本人已评的星级(未评为null,前端据此切换评价按钮/星级回显) */
    private Integer reviewScore;
}
