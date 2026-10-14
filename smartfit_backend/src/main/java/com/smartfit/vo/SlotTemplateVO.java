package com.smartfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalTime;

/**
 * 时段模板(管理端展示,带资源名称)
 */
@Data
public class SlotTemplateVO {

    private Long id;

    private Long resourceId;

    private String resourceName;

    /** group团课/pt私教/venue场地 */
    private String resourceType;

    /** 教练user.id,场地模板为空 */
    private Long coachId;

    /** 周几: 1周一 ... 7周日 */
    private Integer weekday;

    private LocalTime startTime;

    private LocalTime endTime;

    private Integer capacity;

    private BigDecimal basePrice;
}
