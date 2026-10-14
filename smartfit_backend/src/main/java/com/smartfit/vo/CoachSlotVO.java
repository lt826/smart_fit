package com.smartfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 教练视角的自己的场次(带资源名称)
 */
@Data
public class CoachSlotVO {

    private Long id;

    private Long resourceId;

    private String resourceName;

    /** group团课/pt私教/venue场地 */
    private String resourceType;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    private Integer capacity;

    private Integer bookedCount;

    private BigDecimal basePrice;

    /** 状态: 0开放 1满员 2已取消 3已结束 */
    private Integer status;
}
