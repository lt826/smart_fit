package com.smartfit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.entity.TimeSlot;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.service.SlotGenerateService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 场次生成测试:幂等性是核心验收点(重复触发不产生重复场次)
 */
@SpringBootTest
class SlotGenerateServiceTest {

    @Autowired
    private SlotGenerateService slotGenerateService;

    @Autowired
    private TimeSlotMapper timeSlotMapper;

    @Test
    void generateIsIdempotent() {
        int first = slotGenerateService.generateNextWeek();
        int second = slotGenerateService.generateNextWeek();
        // 第二次触发不应再产生新场次(已存在的自动跳过)
        assertEquals(0, second, "重复生成应新增0条,实际新增" + second);
        assertTrue(first >= 0);
    }

    @Test
    void generatedSlotsAreFutureAndValid() {
        slotGenerateService.generateNextWeek();
        List<TimeSlot> slots = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                .ge(TimeSlot::getStartTime, LocalDateTime.now()));
        for (TimeSlot slot : slots) {
            assertTrue(slot.getStartTime().isAfter(LocalDateTime.now().minusMinutes(1)), "存在过去场次:" + slot.getStartTime());
            assertTrue(slot.getCapacity() > 0, "容量必须为正");
            // 已约数在[0,容量]内(有真实预约后不必为0)
            assertTrue(slot.getBookedCount() >= 0 && slot.getBookedCount() <= slot.getCapacity(),
                    "已约数越界:" + slot.getId());
        }
    }
}
