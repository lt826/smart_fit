package com.smartfit;

import com.smartfit.common.exception.BusinessException;
import com.smartfit.service.CoachSlotService;
import com.smartfit.vo.CoachSlotVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 教练排班测试:发布/冲突拒绝/取消后可重发
 * 使用演示教练王教练(coachId=2)与私教资源(resourceId=2,无模板场次,避免干扰)
 * 日期取+20天:超出模板生成窗口(7天)与演示数据范围,避免与既有场次撞期
 */
@SpringBootTest
class CoachSlotServiceTest {

    private static final Long COACH_ID = 2L;
    private static final Long PT_RESOURCE_ID = 2L;

    @Autowired
    private CoachSlotService coachSlotService;

    private CoachSlotVO publishAt(int daysLater, int hour) {
        return coachSlotService.publish(COACH_ID, PT_RESOURCE_ID,
                LocalDate.now().plusDays(daysLater).atTime(hour, 0),
                LocalDate.now().plusDays(daysLater).atTime(hour + 1, 0),
                1, new BigDecimal("199"));
    }

    @Test
    void publishAndConflictDetection() {
        // 首次发布成功
        CoachSlotVO vo = publishAt(20, 15);
        assertTrue(vo.getId() > 0);
        assertEquals("一对一定制私教", vo.getResourceName());

        // 同教练同时间段再次发布 → 教练冲突拒绝
        assertThrows(BusinessException.class, () -> publishAt(20, 15));

        // 取消后时间段释放,可重新发布
        coachSlotService.cancel(COACH_ID, vo.getId());
        CoachSlotVO republished = publishAt(20, 15);
        assertTrue(republished.getId() > 0);

        // 清理测试数据:把两条测试场次取消,保持演示库干净
        coachSlotService.cancel(COACH_ID, republished.getId());
    }

    @Test
    void pastTimeRejected() {
        assertThrows(BusinessException.class, () ->
                coachSlotService.publish(COACH_ID, PT_RESOURCE_ID,
                        LocalDate.now().atTime(LocalTime.now().minusHours(2)),
                        LocalDate.now().atTime(LocalTime.now().plusHours(1)),
                        1, new BigDecimal("99")));
    }
}
