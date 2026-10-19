package com.smartfit.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.stp.StpUtil;
import com.smartfit.common.result.Result;
import com.smartfit.service.StatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 统计接口:管理端看板(overview/trend/heat/rank) + 个人统计(工作台卡片)
 */
@RestController
@RequestMapping("/stats")
@RequiredArgsConstructor
public class StatsController {

    private final StatsService statsService;
    private final com.smartfit.service.ExcelService excelService;
    private final com.smartfit.service.RecommendService recommendService;

    /** 管理端:核心指标(今日预约/会员/教练/月营收/核销率/爽约率/利用率) */
    @SaCheckRole("admin")
    @GetMapping("/admin/overview")
    public Result<Map<String, Object>> overview() {
        var out = statsService.overview();
        out.put("utilization", statsService.utilization());
        return Result.ok(out);
    }

    /** 近N天预约趋势(所有登录用户,工作台共用) */
    @GetMapping("/admin/trend")
    public Result<?> trend(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "14") int days) {
        return Result.ok(statsService.bookingTrend(days));
    }

    /** 时段热度(所有登录用户,工作台共用) */
    @GetMapping("/admin/hourly-heat")
    public Result<?> hourlyHeat() {
        return Result.ok(statsService.hourlyHeat());
    }

    /** 教练评分榜(所有登录用户,工作台共用) */
    @GetMapping("/admin/coach-rank")
    public Result<?> coachRank() {
        return Result.ok(statsService.coachRank());
    }

    /** 课程/场地热度榜(所有登录用户,工作台共用) */
    @GetMapping("/admin/resource-rank")
    public Result<?> resourceRank() {
        return Result.ok(statsService.resourceRank());
    }

    /** 今日场次速览(所有登录用户,工作台共用) */
    @GetMapping("/today-sessions")
    public Result<?> todaySessions(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "8") int limit) {
        return Result.ok(statsService.todaySessions(limit));
    }

    /** 落地页真实数据(免登录,公开) */
    @GetMapping("/landing")
    public Result<?> landing() {
        return Result.ok(statsService.landingData());
    }

    /** 导出预约流水Excel(管理员) */
    @SaCheckRole("admin")
    @com.smartfit.common.log.Log(module = "运营统计", action = "导出预约流水")
    @GetMapping("/admin/export-bookings")
    public org.springframework.http.ResponseEntity<byte[]> exportBookings() {
        byte[] data = excelService.exportBookings();
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=" + java.net.URLEncoder.encode("预约流水_" + java.time.LocalDate.now() + ".xlsx", java.nio.charset.StandardCharsets.UTF_8))
                .header("Content-Type", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .body(data);
    }

    /** 个性化推荐(协同过滤,行为不足回退热度榜;登录用户) */
    @GetMapping("/recommendations")
    public Result<Map<String, Object>> recommendations(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "6") int n) {
        return Result.ok(recommendService.recommendForUser(StpUtil.getLoginIdAsLong(), n));
    }

    /** 个人统计(会员/教练工作台卡片) */
    @GetMapping("/my")
    public Result<Map<String, Object>> my() {
        long userId = StpUtil.getLoginIdAsLong();
        var user = statsService.userRole(userId);
        if ("member".equals(user)) {
            return Result.ok(statsService.memberStats(userId));
        }
        if ("coach".equals(user)) {
            return Result.ok(statsService.coachStats(userId));
        }
        return Result.ok(statsService.overview());
    }
}
