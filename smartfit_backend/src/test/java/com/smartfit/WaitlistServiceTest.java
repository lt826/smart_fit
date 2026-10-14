package com.smartfit;

import com.smartfit.common.exception.BusinessException;
import com.smartfit.entity.Booking;
import com.smartfit.entity.Member;
import com.smartfit.entity.Notification;
import com.smartfit.entity.Resource;
import com.smartfit.entity.TimeSlot;
import com.smartfit.entity.Waitlist;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.NotificationMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.mapper.WaitlistMapper;
import com.smartfit.service.BookingService;
import com.smartfit.service.WaitlistService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 候补队列测试:加入去重/取消/空位释放提醒(取消预约触发)
 */
@SpringBootTest
class WaitlistServiceTest {

    private static final Long LI = 4L;
    private static final Long ZHANG = 5L;

    @Autowired
    private WaitlistService waitlistService;
    @Autowired
    private BookingService bookingService;
    @Autowired
    private WaitlistMapper waitlistMapper;
    @Autowired
    private TimeSlotMapper timeSlotMapper;
    @Autowired
    private ResourceMapper resourceMapper;
    @Autowired
    private BookingMapper bookingMapper;
    @Autowired
    private NotificationMapper notificationMapper;
    @Autowired
    private MemberMapper memberMapper;

    /** 未来的满员羽毛球场(容量1已订满) + 小李的生效预约 */
    private TimeSlot fullVenueSlot() {
        Resource r = new Resource();
        r.setName("候补测试羽毛球场");
        r.setType("venue");
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);
        TimeSlot s = new TimeSlot();
        s.setResourceId(r.getId());
        s.setCoachId(null);
        s.setStartTime(LocalDateTime.now().plusDays(1).withHour(18).withMinute(0).withSecond(0).withNano(0));
        s.setEndTime(LocalDateTime.now().plusDays(1).withHour(19).withMinute(0).withSecond(0).withNano(0));
        s.setCapacity(1);
        s.setBookedCount(1);
        s.setVersion(0);
        s.setBasePrice(new BigDecimal("30"));
        s.setMinLevel(0);
        s.setStatus(1); // 满员
        timeSlotMapper.insert(s);

        resetBalance(LI, new BigDecimal("50"));
        Booking b = new Booking();
        b.setBookingNo("WL" + System.nanoTime() % 100000);
        b.setMemberId(LI);
        b.setSlotId(s.getId());
        b.setCourtNo(1);
        b.setStatus(BookingService.ST_CONFIRMED);
        b.setActiveFlag(1);
        b.setBasePriceSnapshot(new BigDecimal("30"));
        b.setDiscount(BigDecimal.ONE);
        b.setPayAmount(new BigDecimal("30"));
        bookingMapper.insert(b);
        return s;
    }

    private void resetBalance(Long id, BigDecimal v) {
        memberMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Member>()
                .set(Member::getBalance, v).eq(Member::getUserId, id));
    }

    @Test
    @Transactional
    void joinDedupAndCancelAnytimeBeforeStart() {
        TimeSlot s = fullVenueSlot();
        waitlistService.join(ZHANG, s.getId());
        assertThrows(BusinessException.class, () -> waitlistService.join(ZHANG, s.getId()));
        assertEquals(1, waitingRows(s.getId()).size());
        assertTrue(waitlistService.myWaitingSlotIds(ZHANG).contains(s.getId()));

        waitlistService.cancel(ZHANG, s.getId());
        assertTrue(waitlistService.myWaitingSlotIds(ZHANG).isEmpty());
        // 取消后可重新加入
        waitlistService.join(ZHANG, s.getId());
        assertEquals(1, waitingRows(s.getId()).size());
    }

    @Test
    @Transactional
    void cancelBookingNotifiesAllWaiting() {
        TimeSlot s = fullVenueSlot();
        waitlistService.join(ZHANG, s.getId());
        Long before = countReminders(ZHANG);

        // 小李取消该预约 → 释放名额 → 候补的小张收到提醒
        Booking mine = bookingMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Booking>()
                .eq(Booking::getSlotId, s.getId()).eq(Booking::getMemberId, LI)).get(0);
        bookingService.cancel(LI, mine.getId());

        assertEquals(countReminders(ZHANG) - before, 1);
        // 场次回到可约
        assertEquals(0, timeSlotMapper.selectById(s.getId()).getStatus());
    }

    private long countReminders(Long memberId) {
        return notificationMapper.selectCount(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, memberId)
                .eq(Notification::getTitle, "候补提醒"));
    }

    private List<Waitlist> waitingRows(Long slotId) {
        return waitlistMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Waitlist>()
                .eq(Waitlist::getSlotId, slotId)
                .eq(Waitlist::getStatus, "WAITING"));
    }

    @Test
    @Transactional
    void bookingSettlesWaitlist() {
        // 候补后成功预约同一场次 → 候补终结,不再收空位提醒
        TimeSlot s = fullVenueSlot();
        resetBalance(ZHANG, new BigDecimal("50"));
        waitlistService.join(ZHANG, s.getId());

        // 小李取消 → 空位 → 小张(候补中)收到提醒,然后小张下单成功
        Booking mine = bookingMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Booking>()
                .eq(Booking::getSlotId, s.getId()).eq(Booking::getMemberId, LI)).get(0);
        bookingService.cancel(LI, mine.getId());
        Long reminded = countReminders(ZHANG);
        assertEquals(1, reminded);

        bookingService.create(ZHANG, s.getId(), 1);
        assertTrue(waitlistService.myWaitingSlotIds(ZHANG).isEmpty(), "预约成功应终结候补");

        // 小张已持有该场次预约,再次空位也不应再被提醒
        bookingService.cancel(ZHANG, bookingMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Booking>()
                .eq(Booking::getSlotId, s.getId()).eq(Booking::getMemberId, ZHANG)).get(0).getId());
        assertEquals(reminded, countReminders(ZHANG), "候补终结后不再收提醒");
    }
}
