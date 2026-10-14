package com.smartfit.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 用户信息(密码哈希等敏感字段不外露)
 * member/coach 扩展字段按角色填充,非对应角色为null
 */
@Data
public class UserInfoVO {

    private Long id;
    private String username;
    private String nickname;
    private String avatar;
    private String phone;
    private String role;

    /** 会员扩展 */
    private Integer level;
    private java.time.LocalDateTime vipExpireTime;
    private BigDecimal balance;
    private Integer creditScore;

    /** 教练扩展 */
    private Integer tier;
    private BigDecimal avgScore;

    /** 教练专长 */
    private String specialty;
}
