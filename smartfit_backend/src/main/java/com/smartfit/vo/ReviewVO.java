package com.smartfit.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 评价信息
 */
@Data
public class ReviewVO {

    private Long id;

    private Long bookingId;

    private String resourceName;

    private String coachName;

    private String memberName;

    private Integer score;

    private String content;

    private LocalDateTime createdAt;
}
