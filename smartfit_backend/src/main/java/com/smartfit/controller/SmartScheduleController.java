package com.smartfit.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.stp.StpUtil;
import com.smartfit.common.log.Log;
import com.smartfit.common.result.Result;
import com.smartfit.service.SmartScheduleService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 智能排课:管理员一键生成未来一周团课草案并派单教练;教练接受/拒绝邀请
 */
@RestController
@RequestMapping("/smart-schedule")
@RequiredArgsConstructor
public class SmartScheduleController {

    private final SmartScheduleService smartScheduleService;

    /** 管理员:一键智能排课(未来7天团课,每课每天至多1节) */
    @SaCheckRole("admin")
    @Log(module = "智能排课", action = "生成一周排课草案")
    @PostMapping("/generate")
    public Result<Map<String, Object>> generate() {
        return Result.ok(smartScheduleService.generateWeek());
    }

    /** 教练:我的待响应排课邀请 */
    @SaCheckRole("coach")
    @GetMapping("/invites")
    public Result<List<Map<String, Object>>> myInvites() {
        return Result.ok(smartScheduleService.myInvites(StpUtil.getLoginIdAsLong()));
    }

    /** 教练:接受邀请,场次立即上架 */
    @SaCheckRole("coach")
    @Log(module = "智能排课", action = "接受排课邀请")
    @PostMapping("/invites/{id}/accept")
    public Result<Void> accept(@PathVariable Long id) {
        smartScheduleService.accept(StpUtil.getLoginIdAsLong(), id);
        return Result.ok();
    }

    /** 教练:拒绝邀请,系统顺延下一位教练 */
    @SaCheckRole("coach")
    @Log(module = "智能排课", action = "拒绝排课邀请")
    @PostMapping("/invites/{id}/reject")
    public Result<Void> reject(@PathVariable Long id) {
        smartScheduleService.reject(StpUtil.getLoginIdAsLong(), id);
        return Result.ok();
    }
}
