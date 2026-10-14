package com.smartfit.vo;

import lombok.Data;

/**
 * 管理端用户列表项:账号+角色扩展信息聚合(不含余额,管理员不可见)
 */
@Data
public class UserAdminVO {

    private Long id;

    private String username;

    private String nickname;

    /** 头像地址 */
    private String avatar;

    private String phone;

    private String role;

    /** 1正常 0禁用 */
    private Integer status;

    private String createdAt;

    /** 会员扩展 */
    private Integer level;

    private Integer creditScore;

    /** 教练扩展 */
    private Integer tier;

    /** 教练评分(10分制,8分及以上为金牌) */
    private java.math.BigDecimal coachScore;

    private String specialty;
}
