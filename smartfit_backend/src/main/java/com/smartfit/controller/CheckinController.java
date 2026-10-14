package com.smartfit.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.stp.StpUtil;
import com.smartfit.common.result.Result;
import com.smartfit.common.log.Log;
import com.smartfit.service.CheckinService;
import com.smartfit.service.ReviewService;
import com.smartfit.vo.CheckinResultVO;
import com.smartfit.vo.ReviewVO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 教练核销 + 会员评价
 */
@Validated
@RestController
@RequiredArgsConstructor
public class CheckinController {

    private final CheckinService checkinService;
    private final ReviewService reviewService;

    /* ==================== 教练核销 ==================== */

    /** 待核销列表(自己场次,已开始) */
    @SaCheckRole("coach")
    @GetMapping("/coach/checkins")
    public Result<List<CheckinResultVO>> pending() {
        return Result.ok(checkinService.pendingCheckins(StpUtil.getLoginIdAsLong()));
    }

    /** 输码核销 */
    @SaCheckRole("coach")
    @Log(module = "签到核销", action = "输码核销")
    @PostMapping("/coach/checkins/by-code")
    public Result<CheckinResultVO> byCode(@Valid @RequestBody CodeBody body) {
        return Result.ok(checkinService.checkinByCode(StpUtil.getLoginIdAsLong(), body.getCode()));
    }

    /** 列表点选核销 */
    @SaCheckRole("coach")
    @Log(module = "签到核销", action = "点选核销")
    @PostMapping("/coach/checkins/{bookingId}")
    public Result<CheckinResultVO> byId(@PathVariable Long bookingId) {
        return Result.ok(checkinService.checkinById(StpUtil.getLoginIdAsLong(), bookingId));
    }

    /** 场次核销名单:已核销+未到两组(教练自己的场次) */
    @SaCheckRole("coach")
    @GetMapping("/coach/checkins/roster")
    public Result<java.util.Map<String, Object>> roster(@org.springframework.web.bind.annotation.RequestParam Long slotId) {
        return Result.ok(checkinService.roster(StpUtil.getLoginIdAsLong(), slotId));
    }

    /* ==================== 评价 ==================== */

    /** 会员评价预约单(仅已核销,一单一评) */
    @SaCheckRole("member")
    @Log(module = "评价", action = "提交评价")
    @PostMapping("/bookings/{bookingId}/review")
    public Result<Void> review(@PathVariable Long bookingId, @Valid @RequestBody ReviewBody body) {
        reviewService.create(StpUtil.getLoginIdAsLong(), bookingId, body.getScore(), body.getContent());
        return Result.ok();
    }

    /** 教练的被评列表 */
    @SaCheckRole("coach")
    @GetMapping("/coach/reviews")
    public Result<List<ReviewVO>> myReviews() {
        return Result.ok(reviewService.listByCoach(StpUtil.getLoginIdAsLong()));
    }

    /** 会员的已评价列表 */
    @GetMapping("/my/reviews")
    public Result<List<ReviewVO>> memberReviews() {
        return Result.ok(reviewService.listByMember(StpUtil.getLoginIdAsLong()));
    }

    @Data
    public static class CodeBody {
        @NotNull(message = "签到码不能为空")
        @jakarta.validation.constraints.Pattern(regexp = "\\d{6}", message = "签到码为6位数字")
        private String code;
    }

    @Data
    public static class ReviewBody {
        @NotNull(message = "评分不能为空")
        @Min(value = 1, message = "评分最低1星")
        @Max(value = 5, message = "评分最高5星")
        private Integer score;

        @Size(max = 500, message = "评价内容最长500字符")
        private String content;
    }
}
