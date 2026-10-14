package com.smartfit;

import com.smartfit.entity.Booking;
import com.smartfit.entity.CreditLog;
import com.smartfit.entity.Member;
import com.smartfit.entity.Resource;
import com.smartfit.entity.TimeSlot;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.CreditLogMapper;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.service.CheckinService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 信用分体系测试:爽约扣分/名额释放/核销恢复/钳位/流水
 */
@SpringBootTest
class CreditScoreTest {

    private static final Long LIU = 8L; // 普通会员,余额0

    @Autowired
    private CheckinService checkinService;
    @Autowired
    private BookingMapper bookingMapper;
    @Autowired
    private TimeSlotMapper timeSlotMapper;
    @Autowired
    private ResourceMapper resourceMapper;
    @Autowired
    private MemberMapper memberMapper;
    @Autowired
    private CreditLogMapper creditLogMapper;

    /** 创建一个已确认的预约,挂在指定结束时间的场次上 */
    private Booking createConfirmed(LocalDateTime slotEnd) {
        Resource r = new Resource();
        r.setName("信用分测试课");
        r.setType("group");
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);
        TimeSlot s = new TimeSlot();
        s.setResourceId(r.getId());
        s.setCoachId(2L);
        s.setStartTime(slotEnd.minusHours(1));
        s.setEndTime(slotEnd);
        s.setCapacity(5);
        s.setBookedCount(1);
        s.setVersion(0);
        s.setBasePrice(new BigDecimal("30"));
        s.setMinLevel(0);
        s.setStatus(0);
        timeSlotMapper.insert(s);
        Booking b = new Booking();
        b.setBookingNo("CS" + System.nanoTime() % 100000);
        b.setMemberId(LIU);
        b.setSlotId(s.getId());
        b.setStatus("CONFIRMED");
        b.setActiveFlag(1);
        b.setBasePriceSnapshot(new BigDecimal("30"));
        b.setDiscount(BigDecimal.ONE);
        b.setPayAmount(new BigDecimal("30"));
        b.setCheckinCode(String.format("%06d", System.nanoTime() % 1000000));
        bookingMapper.insert(b);
        return b;
    }

    @Test
    @Transactional
    void noshowDeductsCreditAndReleasesSlot() {
        // 造一个结束超2小时的已确认单
        Booking b = createConfirmed(LocalDateTime.now().minusHours(3));
        TimeSlot slot = timeSlotMapper.selectById(b.getSlotId());
        int beforeCredit = memberMapper.selectById(LIU).getCreditScore();

        int count = checkinService.markNoshow();
        assertTrue(count >= 1);

        // 爽约扣20分
        Member after = memberMapper.selectById(LIU);
        assertEquals(Math.max(0, beforeCredit - 20), after.getCreditScore());

        // 名额释放: booked_count从1回到0
        TimeSlot afterSlot = timeSlotMapper.selectById(slot.getId());
        assertEquals(0, afterSlot.getBookedCount());

        // 信用分流水
        CreditLog log = creditLogMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<CreditLog>()
                        .eq(CreditLog::getMemberId, LIU)
                        .eq(CreditLog::getBookingId, b.getId()))
                .stream().findFirst().orElse(null);
        assertNotNull(log, "应有信用分流水");
        assertEquals(-20, log.getChange());
        assertEquals("爽约扣分", log.getReason());
    }

    @Test
    @Transactional
    void creditClampedAtFloor() {
        // 把信用分设为10,爽约一次应扣到0(不是-10)
        memberMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Member>()
                .set(Member::getCreditScore, 10)
                .eq(Member::getUserId, LIU));
        createConfirmed(LocalDateTime.now().minusHours(3));
        checkinService.markNoshow();
        assertEquals(0, memberMapper.selectById(LIU).getCreditScore());
    }

    @Test
    @Transactional
    void checkinRecoversCredit() {
        // 设信用分为80,核销一次+2=82
        memberMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Member>()
                .set(Member::getCreditScore, 80)
                .eq(Member::getUserId, LIU));
        Booking b = createConfirmed(LocalDateTime.now().minusMinutes(30));
        checkinService.checkinById(2L, b.getId());
        assertEquals(82, memberMapper.selectById(LIU).getCreditScore());
    }

    @Test
    @Transactional
    void checkinCreditCeiling() {
        // 设信用分为99,核销+2应钳位到100
        memberMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Member>()
                .set(Member::getCreditScore, 99)
                .eq(Member::getUserId, LIU));
        Booking b = createConfirmed(LocalDateTime.now().minusMinutes(30));
        checkinService.checkinById(2L, b.getId());
        assertEquals(100, memberMapper.selectById(LIU).getCreditScore());
    }
}
