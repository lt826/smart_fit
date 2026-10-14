package com.smartfit;

import com.smartfit.common.exception.BusinessException;
import com.smartfit.entity.Booking;
import com.smartfit.entity.Resource;
import com.smartfit.entity.TimeSlot;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.service.BookingService;
import com.smartfit.service.CoachSlotService;
import com.smartfit.common.result.PageVO;
import com.smartfit.vo.BookingVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 历史记录软删除测试:会员隐藏终态预约 / 教练隐藏与一键清理过期场次
 */
@SpringBootTest
class HistoryHideTest {

    private static final Long LI = 4L;
    private static final Long GOLD_COACH = 2L;

    @Autowired
    private BookingService bookingService;
    @Autowired
    private CoachSlotService coachSlotService;
    @Autowired
    private BookingMapper bookingMapper;
    @Autowired
    private TimeSlotMapper timeSlotMapper;
    @Autowired
    private ResourceMapper resourceMapper;

    private Booking insertTerminalBooking(String status) {
        Resource r = new Resource();
        r.setName("软删测试场地");
        r.setType("venue");
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);
        TimeSlot s = new TimeSlot();
        s.setResourceId(r.getId());
        s.setCoachId(null);
        s.setStartTime(LocalDateTime.now().minusDays(1));
        s.setEndTime(LocalDateTime.now().minusDays(1).plusHours(1));
        s.setCapacity(2);
        s.setBookedCount(0);
        s.setVersion(0);
        s.setBasePrice(new BigDecimal("30"));
        s.setMinLevel(0);
        s.setStatus(3);
        timeSlotMapper.insert(s);
        Booking b = new Booking();
        b.setBookingNo("HD" + System.nanoTime() % 100000);
        b.setMemberId(LI);
        b.setSlotId(s.getId());
        b.setStatus(status);
        b.setActiveFlag(null);
        b.setBasePriceSnapshot(new BigDecimal("30"));
        b.setDiscount(BigDecimal.ONE);
        b.setPayAmount(new BigDecimal("30"));
        b.setCheckinCode(String.format("%06d", System.nanoTime() % 1000000));
        bookingMapper.insert(b);
        return b;
    }

    @Test
    @Transactional
    void memberHideTerminalBooking() {
        Booking done = insertTerminalBooking("COMPLETED");
        bookingService.hideMyBooking(LI, done.getId());
        // 列表不再可见
        PageVO<BookingVO> page = bookingService.myBookings(LI, 1, 50, null);
        assertFalse(page.getRecords().stream().anyMatch(v -> v.getId().equals(done.getId())));
        // 数据仍在库(审计保留)
        assertEquals("COMPLETED", bookingMapper.selectById(done.getId()).getStatus());

        // 未生效状态不可删
        Booking active = insertTerminalBooking("PENDING_AUDIT");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> bookingService.hideMyBooking(LI, active.getId()));
        assertTrue(ex.getMessage().contains("仅已结束"));
    }

    @Test
    @Transactional
    void coachHideAndClearEnded() {
        // 手动造一条已结束的教练场次
        Resource r = new Resource();
        r.setName("教练软删测试课");
        r.setType("group");
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);
        TimeSlot s = new TimeSlot();
        s.setResourceId(r.getId());
        s.setCoachId(GOLD_COACH);
        s.setStartTime(LocalDateTime.now().minusDays(1));
        s.setEndTime(LocalDateTime.now().minusDays(1).plusHours(1));
        s.setCapacity(5);
        s.setBookedCount(0);
        s.setVersion(0);
        s.setBasePrice(new BigDecimal("50"));
        s.setMinLevel(0);
        s.setStatus(3);
        timeSlotMapper.insert(s);

        coachSlotService.hideSlot(GOLD_COACH, s.getId());
        assertFalse(coachSlotService.listMine(GOLD_COACH).stream()
                .anyMatch(v -> v.getId().equals(s.getId())));

        // 开放中的场次不可删
        TimeSlot open = new TimeSlot();
        open.setResourceId(r.getId());
        open.setCoachId(GOLD_COACH);
        open.setStartTime(LocalDateTime.now().plusDays(1).withSecond(41));
        open.setEndTime(LocalDateTime.now().plusDays(1).plusHours(1).withSecond(41));
        open.setCapacity(5);
        open.setBookedCount(0);
        open.setVersion(0);
        open.setBasePrice(new BigDecimal("50"));
        open.setMinLevel(0);
        open.setStatus(0);
        timeSlotMapper.insert(open);
        assertThrows(BusinessException.class, () -> coachSlotService.hideSlot(GOLD_COACH, open.getId()));

        // 一键清理不报错
        int n = coachSlotService.clearEnded(GOLD_COACH);
        assertTrue(n >= 0);
    }
}
