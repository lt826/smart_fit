package com.smartfit.dto.slot;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 教练发布场次请求(排班)
 */
@Data
public class SlotPublishRequest {

    @NotNull(message = "课程资源不能为空")
    private Long resourceId;

    @NotNull(message = "日期不能为空")
    private LocalDate date;

    @NotNull(message = "开始时间不能为空")
    private LocalTime startTime;

    @NotNull(message = "结束时间不能为空")
    private LocalTime endTime;

    @NotNull(message = "容量不能为空")
    @Min(value = 1, message = "容量至少为1")
    @Max(value = 200, message = "容量不能超过200")
    private Integer capacity;

    @NotNull(message = "价格不能为空")
    @Min(value = 0, message = "价格不能为负")
    private BigDecimal basePrice;
}
