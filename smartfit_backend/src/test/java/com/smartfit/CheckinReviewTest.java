package com.smartfit;

import com.smartfit.common.exception.BusinessException;
import com.smartfit.entity.Booking;
import com.smartfit.entity.Coach;
import com.smartfit.entity.Resource;
import com.smartfit.entity.TimeSlot;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.CoachMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.service.BookingService;
import com.smartfit.service.CheckinService;
import com.smartfit.service.ReviewService;
import com.smartfit.vo.CheckinResultVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 核销与评价测试:闭环最后两环
 * 自建测试夹具(资源/场次/预约),@Transactional回滚
 */
@SpringBootTest
class CheckinReviewTest {

    private static final Long LI = 4L;        // 普通会员
    private static final Long GOLD_COACH = 2L;

    @Autowired
    private CheckinService checkinService;
    @Autowired
    private ReviewService reviewService;
    @Autowired
    private BookingService bookingService;
    @Autowired
    private TimeSlotMapper timeSlotMapper;
    @Autowired
    private ResourceMapper resourceMapper;
    @Autowired
    private BookingMapper bookingMapper;
    @Autowired
    private com.smartfit.mapper.MemberMapper memberMapper;
    @Autowired
    private CoachMapper coachMapper;

    /** 已开始30分钟的教练场次 + 小李已确认的预约(静态计数器偏移,严格避开教练唯一索引) */
    private static final java.util.concurrent.atomic.AtomicLong SEQ = new java.util.concurrent.atomic.AtomicLong(1);

    private Booking confirmedStartedBooking() {
        long offset = SEQ.getAndIncrement() * 7;
        Resource r = new Resource();
        r.setName("核销测试团课");
        r.setType("group");
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);
        TimeSlot s = new TimeSlot();
        s.setResourceId(r.getId());
        s.setCoachId(GOLD_COACH);
        s.setStartTime(LocalDateTime.now().minusMinutes(30).plusSeconds(offset));
        s.setEndTime(LocalDateTime.now().plusMinutes(30).plusSeconds(offset));
        s.setCapacity(10);
        s.setBookedCount(1);
        s.setVersion(0);
        s.setBasePrice(new BigDecimal("30"));
        s.setMinLevel(0);
        s.setStatus(0);
        timeSlotMapper.insert(s);

        Booking b = new Booking();
        b.setBookingNo("TEST" + System.currentTimeMillis() % 100000);
        b.setMemberId(LI);
        b.setSlotId(s.getId());
        b.setStatus(BookingService.ST_CONFIRMED);
        b.setActiveFlag(1);
        b.setBasePriceSnapshot(new BigDecimal("30"));
        b.setDiscount(BigDecimal.ONE);
        b.setPayAmount(new BigDecimal("30"));
        b.setCheckinCode("9" + String.format("%05d", System.currentTimeMillis() % 100000));
        bookingMapper.insert(b);
        return b;
    }

    @Test
    @Transactional
    void checkinByCodeCompletesBooking() {
        Booking b = confirmedStartedBooking();
        CheckinResultVO vo = checkinService.checkinByCode(GOLD_COACH, b.getCheckinCode());
        assertEquals(b.getId(), vo.getBookingId());
        assertEquals(BookingService.ST_COMPLETED, bookingMapper.selectById(b.getId()).getStatus());
        assertNotNull(vo.getCheckinTime());
        // 开课前5分钟外不可核销
        Booking b2 = confirmedStartedBooking();
        timeSlotMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<TimeSlot>()
                .set(TimeSlot::getStartTime, LocalDateTime.now().plusMinutes(10))
                .set(TimeSlot::getEndTime, LocalDateTime.now().plusMinutes(70))
                .eq(TimeSlot::getId, b2.getSlotId()));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> checkinService.checkinByCode(GOLD_COACH, b2.getCheckinCode()));
        assertTrue(ex.getMessage().contains("5分钟"));

        // 开课前5分钟内可以核销(提前到店场景)
        Booking b3 = confirmedStartedBooking();
        timeSlotMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<TimeSlot>()
                .set(TimeSlot::getStartTime, LocalDateTime.now().plusMinutes(3))
                .set(TimeSlot::getEndTime, LocalDateTime.now().plusMinutes(63))
                .eq(TimeSlot::getId, b3.getSlotId()));
        CheckinResultVO early = checkinService.checkinByCode(GOLD_COACH, b3.getCheckinCode());
        assertEquals(BookingService.ST_COMPLETED, bookingMapper.selectById(b3.getId()).getStatus());
        assertNotNull(early.getCheckinTime());
    }

    @Test
    @Transactional
    void otherCoachCannotCheckin() {
        Booking b = confirmedStartedBooking();
        // 李教练(id=3)不是该场次教练
        assertThrows(BusinessException.class,
                () -> checkinService.checkinByCode(3L, b.getCheckinCode()));
    }

    @Test
    @Transactional
    void reviewOnlyOnceAndUpdatesAvg() {
        Booking b = confirmedStartedBooking();
        checkinService.checkinByCode(GOLD_COACH, b.getCheckinCode());

        reviewService.create(LI, b.getId(), 5, "很棒");
        // 重复评价拒绝
        assertThrows(BusinessException.class, () -> reviewService.create(LI, b.getId(), 4, "再评"));

        // 未核销的单不能评价
        Booking b2 = confirmedStartedBooking();
        BusinessException ex = assertThrows(BusinessException.class,
                () -> reviewService.create(LI, b2.getId(), 5, null));
        assertTrue(ex.getMessage().contains("核销"));

        // 教练均分已维护(>0)
        Coach coach = coachMapper.selectById(GOLD_COACH);
        assertNotNull(coach.getAvgScore());
        assertTrue(coach.getAvgScore().doubleValue() > 0);
    }

    @Test
    @Transactional
    void noshowMarking() {
        // 结束超过2小时的已确认单 → 爽约
        Booking b = confirmedStartedBooking();
        timeSlotMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<TimeSlot>()
                .set(TimeSlot::getStartTime, LocalDateTime.now().minusHours(4))
                .set(TimeSlot::getEndTime, LocalDateTime.now().minusHours(3))
                .eq(TimeSlot::getId, b.getSlotId()));
        int n = checkinService.markNoshow();
        assertTrue(n >= 1);
        assertEquals(BookingService.ST_NOSHOW, bookingMapper.selectById(b.getId()).getStatus());
    }

    @Test
    @Transactional
    void venueBookingNoNoshowAndAutoCompletes() {
        // 场地类(无教练)已确认且早已结束:不判爽约,由completeEndedVenues置为已完成
        Resource r = new Resource();
        r.setName("场地爽约测试场");
        r.setType("venue");
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);
        TimeSlot s = new TimeSlot();
        s.setResourceId(r.getId());
        s.setCoachId(null);
        s.setStartTime(LocalDateTime.now().minusHours(4));
        s.setEndTime(LocalDateTime.now().minusHours(3));
        s.setCapacity(4);
        s.setBookedCount(1);
        s.setVersion(0);
        s.setBasePrice(new BigDecimal("30"));
        s.setMinLevel(0);
        s.setStatus(3);
        timeSlotMapper.insert(s);
        Booking b = new Booking();
        b.setBookingNo("VT" + System.currentTimeMillis() % 100000);
        b.setMemberId(LI);
        b.setSlotId(s.getId());
        b.setStatus(BookingService.ST_CONFIRMED);
        b.setActiveFlag(1);
        b.setBasePriceSnapshot(new BigDecimal("30"));
        b.setDiscount(BigDecimal.ONE);
        b.setPayAmount(new BigDecimal("30"));
        b.setCheckinCode(null);
        bookingMapper.insert(b);
        int beforeCredit = memberMapper.selectById(LI) == null ? 100
                : java.util.Optional.ofNullable(memberMapper.selectById(LI).getCreditScore()).orElse(100);

        checkinService.markNoshow();
        assertEquals(BookingService.ST_CONFIRMED, bookingMapper.selectById(b.getId()).getStatus());

        int n = checkinService.completeEndedVenues();
        assertTrue(n >= 1);
        assertEquals(BookingService.ST_COMPLETED, bookingMapper.selectById(b.getId()).getStatus());
        assertTrue(bookingMapper.selectById(b.getId()).getActiveFlag() == null);
        int afterCredit = java.util.Optional.ofNullable(memberMapper.selectById(LI).getCreditScore()).orElse(100);
        assertEquals(beforeCredit, afterCredit, "场地爽约不应扣信用分");
    }

    @Test
    @Transactional
    void venueBookingCannotBeReviewed() {
        // 场地类(无教练)已完成单不可评价
        Resource r = new Resource();
        r.setName("场地评价测试场");
        r.setType("venue");
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);
        TimeSlot s = new TimeSlot();
        s.setResourceId(r.getId());
        s.setCoachId(null);
        s.setStartTime(LocalDateTime.now().minusHours(2));
        s.setEndTime(LocalDateTime.now().minusHours(1));
        s.setCapacity(4);
        s.setBookedCount(0);
        s.setVersion(0);
        s.setBasePrice(new BigDecimal("30"));
        s.setMinLevel(0);
        s.setStatus(3);
        timeSlotMapper.insert(s);
        Booking b = new Booking();
        b.setBookingNo("VR" + System.currentTimeMillis() % 100000);
        b.setMemberId(LI);
        b.setSlotId(s.getId());
        b.setStatus(BookingService.ST_COMPLETED);
        b.setActiveFlag(null);
        b.setBasePriceSnapshot(new BigDecimal("30"));
        b.setDiscount(BigDecimal.ONE);
        b.setPayAmount(new BigDecimal("30"));
        b.setCheckinCode(null);
        bookingMapper.insert(b);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> reviewService.create(LI, b.getId(), 5, "场地很好"));
        assertTrue(ex.getMessage().contains("场地"));
    }
}
