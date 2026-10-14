package com.smartfit.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.stp.StpUtil;
import com.smartfit.common.result.Result;
import com.smartfit.common.log.Log;
import com.smartfit.dto.slot.SlotPublishRequest;
import com.smartfit.service.CoachSlotService;
import com.smartfit.vo.CoachSlotVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 教练排班(仅教练角色)
 */
@RestController
@RequestMapping("/coach/slots")
@RequiredArgsConstructor
@SaCheckRole("coach")
public class CoachSlotController {

    private final CoachSlotService coachSlotService;

    /** 我的场次列表 */
    @GetMapping
    public Result<List<CoachSlotVO>> mine() {
        return Result.ok(coachSlotService.listMine(StpUtil.getLoginIdAsLong()));
    }

    /** 发布场次(即时上架) */
    @Log(module = "教练排班", action = "发布场次")
    @PostMapping
    public Result<CoachSlotVO> publish(@Valid @RequestBody SlotPublishRequest req) {
        LocalDateTime start = LocalDateTime.of(req.getDate(), req.getStartTime());
        LocalDateTime end = LocalDateTime.of(req.getDate(), req.getEndTime());
        return Result.ok(coachSlotService.publish(
                StpUtil.getLoginIdAsLong(),
                req.getResourceId(), start, end,
                req.getCapacity(), req.getBasePrice()));
    }

    /** 取消自己未来且无人预约的场次 */
    @Log(module = "教练排班", action = "取消场次")
    @PostMapping("/{id}/cancel")
    public Result<Void> cancel(@PathVariable Long id) {
        coachSlotService.cancel(StpUtil.getLoginIdAsLong(), id);
        return Result.ok();
    }

    /** 删除自己已结束/已取消的场次(软删除) */
    @Log(module = "教练排班", action = "删除历史场次")
    @PostMapping("/{id}/hide")
    public Result<Void> hide(@PathVariable Long id) {
        coachSlotService.hideSlot(StpUtil.getLoginIdAsLong(), id);
        return Result.ok();
    }

    /** 一键清理全部已结束/已取消场次,返回清理条数 */
    @Log(module = "教练排班", action = "清空历史场次")
    @PostMapping("/clear-ended")
    public Result<Integer> clearEnded() {
        return Result.ok(coachSlotService.clearEnded(StpUtil.getLoginIdAsLong()));
    }
}
