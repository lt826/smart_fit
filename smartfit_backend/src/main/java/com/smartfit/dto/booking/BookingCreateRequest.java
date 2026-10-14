package com.smartfit.dto.booking;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 创建预约请求
 */
@Data
public class BookingCreateRequest {

    @NotNull(message = "场次不能为空")
    private Long slotId;

    /** 场地号(仅venue类预约必填,1..capacity;课程/私教忽略) */
    private Integer courtNo;
}
