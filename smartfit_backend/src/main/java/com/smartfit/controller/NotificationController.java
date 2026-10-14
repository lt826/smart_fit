package com.smartfit.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.smartfit.common.result.PageVO;
import com.smartfit.common.result.Result;
import com.smartfit.entity.Notification;
import com.smartfit.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 站内通知(登录用户)
 */
@RestController
@RequestMapping("/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    /** 我的通知分页,按类型筛选 */
    @GetMapping("/my")
    public Result<PageVO<Notification>> my(@RequestParam(defaultValue = "1") long page,
                                           @RequestParam(defaultValue = "15") long size,
                                           @RequestParam(required = false) String type) {
        return Result.ok(notificationService.my(StpUtil.getLoginIdAsLong(), page, size, type));
    }

    /** 未读数 */
    @GetMapping("/unread-count")
    public Result<Map<String, Long>> unreadCount() {
        return Result.ok(Map.of("count", notificationService.unreadCount(StpUtil.getLoginIdAsLong())));
    }

    /** 单条已读 */
    @PostMapping("/{id}/read")
    public Result<Void> read(@PathVariable Long id) {
        notificationService.markRead(StpUtil.getLoginIdAsLong(), id);
        return Result.ok();
    }

    /** 全部已读 */
    @PostMapping("/read-all")
    public Result<Void> readAll() {
        notificationService.markAllRead(StpUtil.getLoginIdAsLong());
        return Result.ok();
    }

    /** 删除自己的通知 */
    @org.springframework.web.bind.annotation.DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        notificationService.delete(StpUtil.getLoginIdAsLong(), id);
        return Result.ok();
    }
}
