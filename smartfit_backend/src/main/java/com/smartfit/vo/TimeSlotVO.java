package com.smartfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 场次信息(对游客/会员展示,剩余名额=容量-已约)
 */
@Data
public class TimeSlotVO {

    private Long id;

    private Long resourceId;

    private Long coachId;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    private Integer capacity;

    private Integer bookedCount;

    private Integer remaining;

    private BigDecimal basePrice;

    /** 准入等级: 0全部 1仅VIP */
    private Integer minLevel;

    /** 状态: 0开放 1满员 2已取消 3已结束 */
    private Integer status;
}
