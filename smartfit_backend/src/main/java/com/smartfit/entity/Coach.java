package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 教练扩展表 (1:1 user)
 */
@Data
@TableName("coach")
public class Coach {

    /** 用户ID,与user.id相同 */
    @TableId(value = "user_id", type = IdType.INPUT)
    private Long userId;

    /** 等级: 0普通 1金牌(仅VIP可约) */
    private Integer tier;

    /** 专长课程 */
    private String specialty;

    /** 个人简介 */
    private String intro;

    /** 评价均分(冗余统计,无评价为NULL) */
    private BigDecimal avgScore;
}
