package com.smartfit.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.stp.StpUtil;
import com.smartfit.common.log.Log;
import com.smartfit.common.result.Result;
import com.smartfit.service.WaitlistService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 候补接口:满员场次排队/取消,空位释放时后端自动提醒
 */
@RestController
@RequestMapping("/waitlist")
@RequiredArgsConstructor
public class WaitlistController {

    private final WaitlistService waitlistService;

    /** 加入候补 */
    @SaCheckRole("member")
    @Log(module = "候补", action = "加入候补")
    @PostMapping
    public Result<Void> join(@org.springframework.validation.annotation.Validated @RequestBody JoinBody body) {
        waitlistService.join(StpUtil.getLoginIdAsLong(), body.getSlotId());
        return Result.ok();
    }

    /** 取消候补(开课前任意时间) */
    @SaCheckRole("member")
    @Log(module = "候补", action = "取消候补")
    @DeleteMapping("/{slotId}")
    public Result<Void> cancel(@PathVariable Long slotId) {
        waitlistService.cancel(StpUtil.getLoginIdAsLong(), slotId);
        return Result.ok();
    }

    /** 我的候补状态:正在候补的场次 + 已有生效预约的场次(前端按钮状态用) */
    @SaCheckRole("member")
    @GetMapping("/mine")
    public Result<Map<String, List<Long>>> mine() {
        long uid = StpUtil.getLoginIdAsLong();
        return Result.ok(Map.of(
                "waiting", waitlistService.myWaitingSlotIds(uid),
                "booked", waitlistService.myBookedSlotIds(uid)));
    }

    @Data
    public static class JoinBody {
        @jakarta.validation.constraints.NotNull(message = "场次不能为空")
        private Long slotId;
    }
}
