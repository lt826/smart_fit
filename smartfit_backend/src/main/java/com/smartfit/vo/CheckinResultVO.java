package com.smartfit.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 核销/待核销信息
 */
@Data
public class CheckinResultVO {

    private Long bookingId;

    private String bookingNo;

    private String memberName;

    private String resourceName;

    /** 场次id(名单查询用) */
    private Long slotId;

    private LocalDateTime slotTime;

    /** 实际核销时间(核销成功后返回) */
    private LocalDateTime checkinTime;
}
