package com.smartfit.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.stp.StpUtil;
import com.smartfit.common.result.PageVO;
import com.smartfit.common.result.Result;
import com.smartfit.common.log.Log;
import com.smartfit.dto.user.UserUpdateRequest;
import com.smartfit.service.UserAdminService;
import com.smartfit.vo.UserAdminVO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 管理端用户管理(仅管理员)
 */
@Validated
@RestController
@RequestMapping("/admin/users")
@RequiredArgsConstructor
@SaCheckRole("admin")
public class UserAdminController {

    private final UserAdminService userAdminService;
    private final com.smartfit.service.ExcelService excelService;

    /** 用户分页:role/status/keyword */
    @GetMapping
    public Result<PageVO<UserAdminVO>> page(@RequestParam(defaultValue = "1") long page,
                                            @RequestParam(defaultValue = "10") long size,
                                            @RequestParam(required = false) String role,
                                            @RequestParam(required = false) Integer status,
                                            @RequestParam(required = false) String keyword) {
        return Result.ok(userAdminService.page(page, size, role, status, keyword));
    }

    /** 编辑用户(昵称/手机/角色/状态) */
    @Log(module = "用户管理", action = "编辑用户")
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody UserUpdateRequest req) {
        userAdminService.update(StpUtil.getLoginIdAsLong(), id, req);
        return Result.ok();
    }

    /** 启用/禁用 */
    @Log(module = "用户管理", action = "启用/禁用账号")
    @PostMapping("/{id}/status")
    public Result<Void> changeStatus(@PathVariable Long id, @RequestBody @Valid StatusBody body) {
        userAdminService.applyStatus(StpUtil.getLoginIdAsLong(), id, body.getStatus());
        return Result.ok();
    }

    /** 重置密码 */
    @Log(module = "用户管理", action = "重置密码")
    @PostMapping("/{id}/reset-password")
    public Result<Void> resetPassword(@PathVariable Long id, @RequestBody @Valid PwdBody body) {
        userAdminService.resetPassword(StpUtil.getLoginIdAsLong(), id, body.getNewPassword());
        return Result.ok();
    }

    @Data
    public static class StatusBody {
        @NotNull(message = "状态不能为空")
        private Integer status;
    }

    @Data
    public static class PwdBody {
        @NotBlank(message = "新密码不能为空")
        @Size(min = 6, max = 32, message = "密码长度需在6-32之间")
        private String newPassword;
    }

    /* ==================== Excel导入导出 ==================== */

    /** 导出用户列表(与列表页同条件) */
    @Log(module = "用户管理", action = "导出用户Excel")
    @GetMapping("/export")
    public org.springframework.http.ResponseEntity<byte[]> exportUsers(
            @org.springframework.web.bind.annotation.RequestParam(required = false) String role,
            @org.springframework.web.bind.annotation.RequestParam(required = false) Integer status,
            @org.springframework.web.bind.annotation.RequestParam(required = false) String keyword) {
        byte[] data = excelService.exportUsers(role, status, keyword);
        return download(data, "用户列表_" + java.time.LocalDate.now() + ".xlsx");
    }

    /** 下载用户导入模板 */
    @GetMapping("/import-template")
    public org.springframework.http.ResponseEntity<byte[]> importTemplate() {
        return download(excelService.userImportTemplate(), "用户导入模板.xlsx");
    }

    /** 批量导入用户 */
    @Log(module = "用户管理", action = "导入用户Excel")
    @PostMapping("/import")
    public Result<java.util.Map<String, Object>> importUsers(
            @org.springframework.web.bind.annotation.RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new com.smartfit.common.exception.BusinessException(com.smartfit.common.exception.ErrorCode.PARAM_ERROR, "请选择xlsx文件");
        }
        return Result.ok(excelService.importUsers(file));
    }

    private org.springframework.http.ResponseEntity<byte[]> download(byte[] data, String filename) {
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=" + java.net.URLEncoder.encode(filename, java.nio.charset.StandardCharsets.UTF_8))
                .header("Content-Type", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .body(data);
    }
}
