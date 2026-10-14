package com.smartfit.task;

import com.smartfit.service.SlotGenerateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 场次生成定时任务:每天凌晨1点滚动生成未来7天场次;
 * 应用启动时也补跑一次,保证演示环境随时有可约场次;
 * 每5分钟顺延超时的智能排课邀请(到期未响应视为拒绝)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SlotGenerateTask implements ApplicationRunner {

    private final SlotGenerateService slotGenerateService;
    private final com.smartfit.service.SmartScheduleService smartScheduleService;

    @Scheduled(cron = "0 0 1 * * ?", zone = "Asia/Shanghai")
    public void generateDaily() {
        int created = slotGenerateService.generateNextWeek();
        log.info("[定时] 场次生成完成,新增 {} 条", created);
    }

    /** 智能排课邀请到期顺延(每5分钟) */
    @Scheduled(fixedRate = 300_000, initialDelay = 120_000)
    public void expireSmartInvites() {
        try {
            int n = smartScheduleService.expirePending();
            if (n > 0) {
                log.info("[定时] 智能排课邀请超时顺延 {} 条", n);
            }
        } catch (Exception e) {
            log.error("[定时] 智能排课邀请顺延失败", e);
        }
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int created = slotGenerateService.generateNextWeek();
            log.info("[启动] 场次生成完成,新增 {} 条", created);
        } catch (Exception e) {
            log.error("[启动] 场次生成失败", e);
        }
    }
}
