package com.smartfit.controller;

import com.smartfit.common.result.Result;
import com.smartfit.common.log.Log;
import com.smartfit.dto.auth.LoginRequest;
import com.smartfit.dto.auth.RegisterRequest;
import com.smartfit.service.AuthService;
import com.smartfit.vo.LoginVO;
import com.smartfit.vo.UserInfoVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口(登录/注册为公开路径,见SaTokenConfig.PUBLIC_PATHS)
 */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Log(module = "认证", action = "注册")
    @PostMapping("/register")
    public Result<UserInfoVO> register(@Valid @RequestBody RegisterRequest req) {
        return Result.ok(authService.register(req));
    }

    @Log(module = "认证", action = "登录")
    @PostMapping("/login")
    public Result<LoginVO> login(@Valid @RequestBody LoginRequest req) {
        return Result.ok(authService.login(req));
    }

    @Log(module = "认证", action = "登出")
    @PostMapping("/logout")
    public Result<Void> logout() {
        authService.logout();
        return Result.ok();
    }

    @GetMapping("/me")
    public Result<UserInfoVO> me() {
        return Result.ok(authService.currentUser());
    }

    /** 修改自己的密码(需验证旧密码) */
    @Log(module = "认证", action = "修改密码")
    @PostMapping("/change-password")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordRequest req) {
        authService.changePassword(cn.dev33.satoken.stp.StpUtil.getLoginIdAsLong(), req);
        return Result.ok();
    }

    /** 修改自己的昵称/头像 */
    @PostMapping("/profile")
    public Result<UserInfoVO> updateProfile(@RequestBody ProfileRequest req) {
        return Result.ok(authService.updateProfile(cn.dev33.satoken.stp.StpUtil.getLoginIdAsLong(), req));
    }

    public record ChangePasswordRequest(
            @jakarta.validation.constraints.NotBlank(message = "旧密码不能为空") String oldPassword,
            @jakarta.validation.constraints.NotBlank(message = "新密码不能为空")
            @jakarta.validation.constraints.Size(min = 6, max = 32, message = "新密码长度需在6-32之间") String newPassword) {
    }

    public record ProfileRequest(String nickname, String avatar) {
    }
}
