package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 会员扩展表 (1:1 user)
 */
@Data
@TableName("member")
public class Member {

    /** 用户ID,与user.id相同 */
    @TableId(value = "user_id", type = IdType.INPUT)
    private Long userId;

    /** 等级: 0普通 1VIP */
    private Integer level;

    /** VIP到期时间(时长制:非NULL且大于当前时间才是有效VIP) */
    private LocalDateTime vipExpireTime;

    /** 余额(余额制计费) */
    private BigDecimal balance;

    /** 信用分(默认100) */
    private Integer creditScore;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
