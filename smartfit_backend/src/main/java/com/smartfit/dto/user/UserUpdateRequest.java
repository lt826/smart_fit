package com.smartfit.dto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理端编辑用户请求
 */
@Data
public class UserUpdateRequest {

    @NotBlank(message = "昵称不能为空")
    @Size(max = 50, message = "昵称最长50字符")
    private String nickname;

    @NotBlank(message = "手机号不能为空")
    @Pattern(regexp = "1[3-9]\\d{9}", message = "手机号格式不正确")
    private String phone;

    /** member/coach/admin */
    @NotBlank(message = "角色不能为空")
    @Pattern(regexp = "member|coach|admin", message = "角色不合法")
    private String role;

    /** 1正常 0禁用 */
    private Integer status;
}
