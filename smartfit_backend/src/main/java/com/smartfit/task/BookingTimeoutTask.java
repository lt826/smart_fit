package com.smartfit.task;

import com.smartfit.service.BookingService;
import com.smartfit.service.CheckinService;
import com.smartfit.service.NotificationService;
import com.smartfit.service.PayService;
import com.smartfit.service.SlotGenerateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 周期性状态维护:每分钟扫描
 * 1) 支付超时:15分钟未支付的待支付单自动取消并释放名额
 * 2) 使用超时:已确认但结束超2小时未核销 → 判定爽约
 * 3) 场次过期:结束时间已过的开放/满员场次 → 置已结束
 * 4) 课前提醒:2小时内开课的已确认预约 → 发站内提醒
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingTimeoutTask {

    private final BookingService bookingService;
    private final CheckinService checkinService;
    private final SlotGenerateService slotGenerateService;
    private final NotificationService notificationService;
    private final PayService payService;

    @Scheduled(fixedRate = 60_000)
    public void cancelExpired() {
        try {
            int count = bookingService.cancelExpiredPay();
            if (count > 0) {
                log.info("[超时取消] 本轮处理 {} 笔支付超时预约", count);
            }
        } catch (Exception e) {
            log.error("[超时取消] 执行失败", e);
        }
        try {
            int noshow = checkinService.markNoshow();
            if (noshow > 0) {
                log.info("[爽约判定] 本轮标记 {} 笔爽约", noshow);
            }
        } catch (Exception e) {
            log.error("[爽约判定] 执行失败", e);
        }
        try {
            int done = checkinService.completeEndedVenues();
            if (done > 0) {
                log.info("[场地收尾] 本轮完成 {} 笔场地预约", done);
            }
        } catch (Exception e) {
            log.error("[场地收尾] 执行失败", e);
        }
        try {
            int expired = slotGenerateService.markExpiredSlots();
            if (expired > 0) {
                log.info("[场次过期] 本轮置 {} 条场次为已结束", expired);
            }
        } catch (Exception e) {
            log.error("[场次过期] 执行失败", e);
        }
        try {
            int reminded = notificationService.sendCourseReminders();
            if (reminded > 0) {
                log.info("[课前提醒] 本轮发送 {} 条提醒", reminded);
            }
        } catch (Exception e) {
            log.error("[课前提醒] 执行失败", e);
        }
        try {
            int vipExpired = payService.expireVip();
            if (vipExpired > 0) {
                log.info("[VIP到期] 本轮降级 {} 位会员", vipExpired);
            }
        } catch (Exception e) {
            log.error("[VIP到期] 执行失败", e);
        }
    }
}
