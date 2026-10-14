package com.smartfit;

import com.smartfit.common.exception.BusinessException;
import com.smartfit.entity.Booking;
import com.smartfit.entity.Member;
import com.smartfit.entity.Resource;
import com.smartfit.entity.TimeSlot;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.service.BookingService;
import com.smartfit.vo.BookingVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 预约核心流程测试
 * 全部用例使用事务内自建的测试资源/场次(@Transactional自动回滚),不依赖演示数据状态
 * 演示会员: 小李(4,普通,余额50) 小张(5,VIP,余额200) 王教练(2,金牌) 管理员(1)
 */
@SpringBootTest
class BookingServiceTest {

    private static final Long LI = 4L;      // 普通会员
    private static final Long ZHANG = 5L;   // VIP
    private static final Long GOLD_COACH = 2L;
    private static final Long ADMIN = 1L;

    @Autowired
    private BookingService bookingService;
    @Autowired
    private TimeSlotMapper timeSlotMapper;
    @Autowired
    private ResourceMapper resourceMapper;
    @Autowired
    private BookingMapper bookingMapper;
    @Autowired
    private MemberMapper memberMapper;
    @Autowired
    private com.smartfit.mapper.UserMapper userMapper;
    @Autowired
    private com.smartfit.mapper.CoachMapper coachMapper;

    /** 夹具金牌教练计数器(用户名/手机号唯一) */
    private static final java.util.concurrent.atomic.AtomicLong GOLD_SEQ = new java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis() % 100000);

    /** 自建金牌教练(事务回滚自动清理),与库内tier解耦 */
    private Long newGoldCoach() {
        long seq = GOLD_SEQ.getAndIncrement();
        com.smartfit.entity.User u = new com.smartfit.entity.User();
        u.setUsername("test_gold_" + seq);
        u.setPasswordHash("x");
        u.setPhone("139" + String.format("%08d", seq));
        u.setNickname("测试金牌教练");
        u.setRole("coach");
        u.setStatus(1);
        userMapper.insert(u);
        com.smartfit.entity.Coach c = new com.smartfit.entity.Coach();
        c.setUserId(u.getId());
        c.setTier(1);
        coachMapper.insert(c);
        return u.getId();
    }

    /**
     * 每个用例前重置演示会员状态(小李:普通50,小张:VIP200),
     * 隔离外部操作(管理员升级/充值/E2E消费)对断言的干扰;
     * 事务用例回滚自动还原,非事务用例在自己的finally中恢复
     */
    /** 演示会员生效预约快照(测试前释放,AfterEach恢复,兼容非事务用例) */
    private static final java.util.List<Long> demoActiveIds =
            java.util.Collections.synchronizedList(new java.util.ArrayList<>());

    @org.junit.jupiter.api.AfterEach
    void restoreDemoActiveFlag() {
        if (demoActiveIds.isEmpty()) return;
        bookingMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Booking>()
                .set(Booking::getActiveFlag, 1)
                .in(Booking::getId, demoActiveIds));
        demoActiveIds.clear();
    }

    @org.junit.jupiter.api.BeforeEach
    void resetDemoMembers() {
        memberMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Member>()
                .set(Member::getLevel, 0).set(Member::getBalance, new BigDecimal("50.00"))
                .eq(Member::getUserId, LI));
        memberMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Member>()
                .set(Member::getLevel, 1).set(Member::getBalance, new BigDecimal("200.00"))
                .eq(Member::getUserId, ZHANG));
        // 数据卫生:终态单本就不该占用active_flag(历史上限 Bug的存量清洗)
        bookingMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Booking>()
                .set(Booking::getActiveFlag, null)
                .in(Booking::getStatus, "COMPLETED", "NOSHOW", "CANCELLED", "REJECTED")
                .eq(Booking::getActiveFlag, 1));
        // 数据卫生:释放演示会员的存量生效预约(外部操作污染会占并行额度/触发冲突)
        // 快照→AfterEach恢复:非事务用例(并发测试)中Before的修改不回滚,必须显式还原
        demoActiveIds.clear();
        bookingMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Booking>()
                        .in(Booking::getMemberId, LI, ZHANG)
                        .eq(Booking::getActiveFlag, 1)
                        .in(Booking::getStatus, "PENDING_PAY", "PENDING_AUDIT", "CONFIRMED"))
                .forEach(b -> demoActiveIds.add(b.getId()));
        bookingMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Booking>()
                .set(Booking::getActiveFlag, null)
                .in(Booking::getMemberId, LI, ZHANG)
                .eq(Booking::getActiveFlag, 1));
    }

    /** 建一个开放的场地资源(无教练,普通会员可约),返回挂在其上的未来场次 */
    private TimeSlot venueSlotTomorrow(int hour, BigDecimal price, int capacity) {
        Resource r = new Resource();
        r.setName("测试羽毛球场");
        r.setType("venue");
        r.setLocation("测试");
        r.setDescription("测试");
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);

        TimeSlot s = new TimeSlot();
        s.setResourceId(r.getId());
        s.setCoachId(null);
        s.setStartTime(LocalDateTime.now().plusDays(1).withHour(hour).withMinute(0));
        s.setEndTime(LocalDateTime.now().plusDays(1).withHour(hour + 1).withMinute(0));
        s.setCapacity(capacity);
        s.setBookedCount(0);
        s.setVersion(0);
        s.setBasePrice(price);
        s.setMinLevel(0);
        s.setStatus(0);
        timeSlotMapper.insert(s);
        return s;
    }

    /** 自建金牌教练执教的团课场次(教练id放在字段lastGoldCoachId供audit用) */
    private Long lastGoldCoachId;

    private TimeSlot goldCoachSlot(int daysLater, BigDecimal price) {
        lastGoldCoachId = newGoldCoach();
        Resource r = new Resource();
        r.setName("测试金牌团课");
        r.setType("group");
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);
        TimeSlot s = new TimeSlot();
        s.setResourceId(r.getId());
        s.setCoachId(lastGoldCoachId);
        s.setStartTime(LocalDateTime.now().plusDays(daysLater).withHour(10).withMinute(0));
        s.setEndTime(LocalDateTime.now().plusDays(daysLater).withHour(11).withMinute(0));
        s.setCapacity(20);
        s.setBookedCount(0);
        s.setVersion(0);
        s.setBasePrice(price);
        s.setMinLevel(0);
        s.setStatus(0);
        timeSlotMapper.insert(s);
        return s;
    }

    @Test
    @Transactional
    void vipBookingWithDiscount() {
        TimeSlot slot = goldCoachSlot(3, new BigDecimal("89"));
        BigDecimal zhangBefore = memberMapper.selectById(ZHANG).getBalance();
        BookingVO vo = bookingService.create(ZHANG, slot.getId(), null);
        // VIP折扣0.8: 89*0.8=71.2
        assertEquals(0, vo.getPayAmount().compareTo(new BigDecimal("71.20")));
        assertEquals(BookingService.ST_PENDING_AUDIT, vo.getStatus());
        assertEquals(1, timeSlotMapper.selectById(slot.getId()).getBookedCount());
        assertEquals(0, memberMapper.selectById(ZHANG).getBalance()
                .compareTo(zhangBefore.subtract(new BigDecimal("71.20"))));
    }

    @Test
    @Transactional
    void normalMemberCannotBookGoldCoach() {
        TimeSlot slot = goldCoachSlot(2, new BigDecimal("89"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> bookingService.create(LI, slot.getId(), null));
        assertTrue(ex.getMessage().contains("金牌"));
    }

    @Test
    @Transactional
    void advanceLimitForNormalMember() {
        // 普通会员提前期3天:5天后的无教练场次应被拒
        Resource r = new Resource();
        r.setName("测试远期场地");
        r.setType("venue");
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);
        TimeSlot s = new TimeSlot();
        s.setResourceId(r.getId());
        s.setStartTime(LocalDateTime.now().plusDays(5).withHour(10));
        s.setEndTime(LocalDateTime.now().plusDays(5).withHour(11));
        s.setCapacity(5);
        s.setBookedCount(0);
        s.setVersion(0);
        s.setBasePrice(new BigDecimal("30"));
        s.setMinLevel(0);
        s.setStatus(0);
        timeSlotMapper.insert(s);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> bookingService.create(LI, s.getId(), 1));
        assertTrue(ex.getMessage().contains("提前期"));
    }

    @Test
    @Transactional
    void venueBookingNeedsCourtNoAndSkipsAudit() {
        // 场地预约必须带场地号;余额足够时支付即生效(免管理员审核)
        TimeSlot slot = venueSlotTomorrow(18, new BigDecimal("30"), 2);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> bookingService.create(LI, slot.getId(), null));
        assertTrue(ex.getMessage().contains("场地号"));
        assertThrows(BusinessException.class, () -> bookingService.create(LI, slot.getId(), 3));

        BigDecimal liBefore = memberMapper.selectById(LI).getBalance();
        BookingVO vo = bookingService.create(LI, slot.getId(), 1);
        assertEquals(BookingService.ST_CONFIRMED, vo.getStatus());
        assertEquals(1, vo.getCourtNo());
        assertEquals(0, memberMapper.selectById(LI).getBalance()
                .compareTo(liBefore.subtract(new BigDecimal("30.00"))));
    }

    @Test
    @Transactional
    void duplicateAndCourtConflictRejected() {
        TimeSlot slot = venueSlotTomorrow(18, new BigDecimal("30"), 2);
        bookingService.create(LI, slot.getId(), 1);
        // 同一场地号被他人/本人再订 → 该号已占
        BusinessException taken = assertThrows(BusinessException.class,
                () -> bookingService.create(LI, slot.getId(), 1));
        assertTrue(taken.getMessage().contains("场地号"));
        // 换场地号但同会员同场次 → 重复预约
        BusinessException dup = assertThrows(BusinessException.class,
                () -> bookingService.create(LI, slot.getId(), 2));
        assertTrue(dup.getMessage().contains("重复"));
        // 名额没有多扣
        assertEquals(1, timeSlotMapper.selectById(slot.getId()).getBookedCount());
    }

    @Test
    @Transactional
    void memberTimeConflictRejected() {
        TimeSlot a = venueSlotTomorrow(18, new BigDecimal("30"), 2);
        TimeSlot b = venueSlotTomorrow(18, new BigDecimal("40"), 2); // 同时段另一场地
        bookingService.create(LI, a.getId(), 1);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> bookingService.create(LI, b.getId(), 1));
        assertTrue(ex.getMessage().contains("时段"));
    }

    @Test
    @Transactional
    void insufficientBalanceGoesPendingPayThenTimeoutCancels() {
        // 显式设定小李余额50(防外部充值干扰),事务回滚还原
        memberMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Member>()
                .set(Member::getBalance, new BigDecimal("50.00"))
                .eq(Member::getUserId, LI));
        // 价格99>50 → 挂起待支付 → 伪造超时 → 自动取消释放名额
        TimeSlot slot = venueSlotTomorrow(18, new BigDecimal("99"), 2);
        BookingVO vo = bookingService.create(LI, slot.getId(), 1);
        assertEquals(BookingService.ST_PENDING_PAY, vo.getStatus());
        assertNotNull(vo.getPayDeadline());
        assertEquals(0, memberMapper.selectById(LI).getBalance().compareTo(new BigDecimal("50.00")));

        bookingMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Booking>()
                .set(Booking::getPayDeadline, LocalDateTime.now().minusMinutes(1))
                .eq(Booking::getId, vo.getId()));
        int cancelled = bookingService.cancelExpiredPay();
        assertTrue(cancelled >= 1);
        assertEquals(BookingService.ST_CANCELLED, bookingMapper.selectById(vo.getId()).getStatus());
        assertEquals(0, timeSlotMapper.selectById(slot.getId()).getBookedCount());
        assertNull_activeFlag(vo.getId());
    }

    private void assertNull_activeFlag(Long bookingId) {
        Booking b = bookingMapper.selectById(bookingId);
        assertTrue(b.getActiveFlag() == null, "终态单active_flag应为NULL以释放唯一索引");
    }

    @Test
    @Transactional
    void courseAuditConfirmAndRejectWithRefund() {
        // 课程/私教仍走教练确认:小张(VIP可约金牌教练)下单 → 教练确认/驳回
        TimeSlot slot = goldCoachSlot(3, new BigDecimal("89"));
        BigDecimal zhangBefore = memberMapper.selectById(ZHANG).getBalance();

        BookingVO vo = bookingService.create(ZHANG, slot.getId(), null);
        assertEquals(BookingService.ST_PENDING_AUDIT, vo.getStatus());
        bookingService.audit(lastGoldCoachId, false, vo.getId(), "CONFIRM", null);
        assertEquals(BookingService.ST_CONFIRMED, bookingMapper.selectById(vo.getId()).getStatus());
        // 重复审核拒绝;管理员越权审课程单拒绝
        assertThrows(BusinessException.class, () -> bookingService.audit(lastGoldCoachId, false, vo.getId(), "CONFIRM", null));
        assertThrows(BusinessException.class, () -> bookingService.audit(ADMIN, true, vo.getId(), "REJECT", "x"));

        // 小张再约一场 → 教练驳回:退款+释放名额(第一单已确认的费用不退)
        TimeSlot slot2 = goldCoachSlot(4, new BigDecimal("89"));
        BookingVO vo2 = bookingService.create(ZHANG, slot2.getId(), null);
        bookingService.audit(lastGoldCoachId, false, vo2.getId(), "REJECT", "档期调整");
        assertEquals(BookingService.ST_REJECTED, bookingMapper.selectById(vo2.getId()).getStatus());
        assertEquals(0, memberMapper.selectById(ZHANG).getBalance()
                .compareTo(zhangBefore.subtract(new BigDecimal("71.20"))));
        assertEquals(0, timeSlotMapper.selectById(slot2.getId()).getBookedCount());
    }

    @Test
    @Transactional
    void memberCancelRefunds() {
        TimeSlot slot = venueSlotTomorrow(18, new BigDecimal("30"), 2);
        BigDecimal liBefore = memberMapper.selectById(LI).getBalance();
        BookingVO vo = bookingService.create(LI, slot.getId(), 1);
        assertEquals(BookingService.ST_CONFIRMED, vo.getStatus());
        bookingService.cancel(LI, vo.getId());
        assertEquals(BookingService.ST_CANCELLED, bookingMapper.selectById(vo.getId()).getStatus());
        assertEquals(0, memberMapper.selectById(LI).getBalance().compareTo(liBefore));
        assertEquals(0, timeSlotMapper.selectById(slot.getId()).getBookedCount());
    }

    /**
     * 并发扣名额:容量1的场次,小李小张同时预约,只成功一笔(乐观条件更新)
     * 非事务用例,finally中手工清理
     */
    @Test
    void concurrentBookingOnlyOneWins() throws Exception {
        Resource r = new Resource();
        r.setName("并发测试场地");
        r.setType("venue");
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);
        TimeSlot slot = new TimeSlot();
        slot.setResourceId(r.getId());
        slot.setStartTime(LocalDateTime.now().plusDays(1).withHour(20));
        slot.setEndTime(LocalDateTime.now().plusDays(1).withHour(21));
        slot.setCapacity(1);
        slot.setBookedCount(0);
        slot.setVersion(0);
        slot.setBasePrice(new BigDecimal("30"));
        slot.setMinLevel(0);
        slot.setStatus(0);
        timeSlotMapper.insert(slot);
        try {
            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch latch = new CountDownLatch(2);
            AtomicInteger success = new AtomicInteger();
            List<String> failMsgs = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
            java.util.concurrent.atomic.AtomicLong seq = new java.util.concurrent.atomic.AtomicLong(0);
            Runnable task = () -> {
                try {
                    bookingService.create(seq.getAndIncrement() == 0 ? LI : ZHANG, slot.getId(), 1);
                    success.incrementAndGet();
                } catch (BusinessException e) {
                    failMsgs.add(e.getMessage());
                } finally {
                    latch.countDown();
                }
            };
            pool.submit(task);
            pool.submit(task);
            assertTrue(latch.await(10, TimeUnit.SECONDS));
            pool.shutdownNow();

            assertEquals(1, success.get(), "容量1应只成功1笔,失败原因:" + failMsgs);
            // 失败方:串行时场地号已被占,并发竞态时容量条件更新失败(满员)
            assertTrue(failMsgs.stream().anyMatch(m -> m.contains("满员") || m.contains("场地号")),
                    "失败原因应为场地号被占或容量不足:" + failMsgs);
            assertEquals(1, timeSlotMapper.selectById(slot.getId()).getBookedCount());
            assertEquals(1, timeSlotMapper.selectById(slot.getId()).getStatus(), "扣满后场次应置满员");
        } finally {
            List<Booking> created = bookingMapper.selectList(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Booking>()
                            .eq(Booking::getSlotId, slot.getId()));
            for (Booking b : created) {
                if (BookingService.ST_PENDING_AUDIT.equals(b.getStatus()) || BookingService.ST_CONFIRMED.equals(b.getStatus())) {
                    memberMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Member>()
                            .setSql("balance = balance + {0}", b.getPayAmount())
                            .eq(Member::getUserId, b.getMemberId()));
                }
                bookingMapper.deleteById(b.getId());
            }
            timeSlotMapper.deleteById(slot.getId());
            resourceMapper.deleteById(r.getId());
        }
    }
}
