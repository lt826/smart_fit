package com.smartfit.vo;

import lombok.Data;

/**
 * 登录结果
 */
@Data
public class LoginVO {

    /** JWT令牌,后续请求放请求头: Authorization: Bearer {token} */
    private String token;

    private UserInfoVO user;
}
