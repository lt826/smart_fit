package com.smartfit;

import com.smartfit.common.exception.BusinessException;
import com.smartfit.entity.Coach;
import com.smartfit.entity.Resource;
import com.smartfit.entity.SlotInvite;
import com.smartfit.entity.TimeSlot;
import com.smartfit.entity.User;
import com.smartfit.mapper.CoachMapper;
import com.smartfit.mapper.NotificationMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.SlotInviteMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.mapper.UserMapper;
import com.smartfit.service.SmartScheduleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 智能排课测试:草案生成/专长推荐/接受上架/拒绝顺延/超时顺延
 * 全部夹具自建(@Transactional回滚),专长用独占关键词避免与演示教练竞争
 */
@SpringBootTest
class SmartScheduleServiceTest {

    private static final java.util.concurrent.atomic.AtomicLong SEQ =
            new java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis() % 1000000);

    @Autowired
    private SmartScheduleService smartScheduleService;
    @Autowired
    private ResourceMapper resourceMapper;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private CoachMapper coachMapper;
    @Autowired
    private SlotInviteMapper slotInviteMapper;
    @Autowired
    private TimeSlotMapper timeSlotMapper;
    @Autowired
    private NotificationMapper notificationMapper;

    /**
     * 隔离演示数据:下架库中已有团课,generateWeek 只处理本测试自建课程
     * (测试事务内执行,结束后回滚不影响真实数据)
     */
    @BeforeEach
    void isolateFromDemoCourses() {
        resourceMapper.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Resource>()
                        .set(Resource::getStatus, 0)
                        .eq(Resource::getType, "group")
                        .eq(Resource::getStatus, 1));
    }

    private Long newCoach(String specialty) {
        long seq = SEQ.getAndIncrement();
        User u = new User();
        u.setUsername("ss_coach_" + seq);
        u.setPasswordHash("x");
        u.setPhone("137" + String.format("%08d", seq));
        u.setNickname("测试教练" + seq);
        u.setRole("coach");
        u.setStatus(1);
        userMapper.insert(u);
        Coach c = new Coach();
        c.setUserId(u.getId());
        c.setTier(0);
        c.setSpecialty(specialty);
        coachMapper.insert(c);
        return u.getId();
    }

    private Resource newGroupResource(String name, String desc) {
        Resource r = new Resource();
        r.setName(name);
        r.setType("group");
        r.setDescription(desc);
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);
        return r;
    }

    @Test
    @Transactional
    void specialtyCoachPreferredInDraft() {
        Long matched = newCoach("量子塑形/测试专属");
        Long other = newCoach("别的方向");
        Resource r = newGroupResource("测试专属精品课", "含测试专属关键词的团课");
        smartScheduleService.generateWeek();
        List<SlotInvite> mine = slotInviteMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SlotInvite>()
                        .eq(SlotInvite::getResourceId, r.getId())
                        .eq(SlotInvite::getStatus, "PENDING"));
        assertTrue(mine.size() >= 1, "应至少生成1个草案");
        assertTrue(mine.stream().allMatch(i -> i.getCoachId().equals(matched)),
                "专长匹配教练应被优先推荐");
        assertNull(slotInviteMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SlotInvite>()
                        .eq(SlotInvite::getResourceId, r.getId())
                        .eq(SlotInvite::getCoachId, other)).stream().findFirst().orElse(null),
                "不匹配教练不应收到该课邀请");
    }

    @Test
    @Transactional
    void acceptCreatesLiveSlot() {
        Long coach = newCoach("量子塑形/测试专属");
        Resource r = newGroupResource("测试专属精品课", "含测试专属关键词的团课");
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(15).withMinute(0).withSecond(0).withNano(0);
        SlotInvite inv = insertInvite(r, coach, start);

        smartScheduleService.accept(coach, inv.getId());

        SlotInvite after = slotInviteMapper.selectById(inv.getId());
        assertEquals("ACCEPTED", after.getStatus());
        TimeSlot slot = timeSlotMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<TimeSlot>()
                        .eq(TimeSlot::getResourceId, r.getId())
                        .eq(TimeSlot::getStartTime, start));
        assertNotNull(slot, "接受后应生成上架场次");
        assertEquals(coach, slot.getCoachId());
        assertEquals(0, slot.getStatus());
        assertEquals(0, slot.getBookedCount());
        // 重复接受拒绝
        assertThrows(BusinessException.class, () -> smartScheduleService.accept(coach, inv.getId()));
    }

    @Test
    @Transactional
    void rejectForwardsToNextCoachThenAdmin() {
        Long c1 = newCoach("量子塑形/测试专属");
        Long c2 = newCoach("量子塑形/测试专属");
        Resource r = newGroupResource("测试专属精品课", "含测试专属关键词的团课");
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(16).withMinute(0).withSecond(0).withNano(0);
        // 预置:把库里所有真实教练标记为该草案已拒绝,构造"仅剩两位候选"的确定性场景
        for (Coach real : coachMapper.selectList(null)) {
            if (!real.getUserId().equals(c1) && !real.getUserId().equals(c2)) {
                SlotInvite rejected = insertInvite(r, real.getUserId(), start);
                slotInviteMapper.update(null,
                        new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SlotInvite>()
                                .set(SlotInvite::getStatus, "REJECTED")
                                .set(SlotInvite::getRespondedAt, LocalDateTime.now())
                                .eq(SlotInvite::getId, rejected.getId()));
            }
        }
        SlotInvite inv = insertInvite(r, c1, start);

        // c1拒绝 → 顺延给c2(同专长,且c1已被该草案排除)
        smartScheduleService.reject(c1, inv.getId());
        assertEquals("REJECTED", slotInviteMapper.selectById(inv.getId()).getStatus());
        SlotInvite second = latestDraftInvite(r.getId(), start);
        assertEquals(c2, second.getCoachId());
        assertEquals(2, second.getSeq());

        // c2拒绝 → 无更多候选,管理员(id=1)收到人工处理通知
        // (通知按未读聚合,条数可能不变,按聚合计数agg_count合计断言)
        Long adminNotifiedBefore = adminScheduleAgg();
        smartScheduleService.reject(c2, second.getId());
        Long adminNotifiedAfter = adminScheduleAgg();
        assertTrue(adminNotifiedAfter > adminNotifiedBefore, "无人接单应通知管理员");
        // 草案不再有PENDING
        assertNull(latestDraftInvite(r.getId(), start));
    }

    @Test
    @Transactional
    void expiredInviteAutoForwards() {
        Long c1 = newCoach("量子塑形/测试专属");
        Long c2 = newCoach("量子塑形/测试专属");
        Resource r = newGroupResource("测试专属精品课", "含测试专属关键词的团课");
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(17).withMinute(0).withSecond(0).withNano(0);
        SlotInvite inv = insertInvite(r, c1, start);
        // 伪造已过期
        slotInviteMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SlotInvite>()
                .set(SlotInvite::getExpireAt, LocalDateTime.now().minusMinutes(1))
                .eq(SlotInvite::getId, inv.getId()));

        int n = smartScheduleService.expirePending();
        assertTrue(n >= 1);
        assertEquals("EXPIRED", slotInviteMapper.selectById(inv.getId()).getStatus());
        SlotInvite second = latestDraftInvite(r.getId(), start);
        assertEquals(2, second.getSeq(), "过期后应顺延给下一位");
        assertEquals(c2, second.getCoachId());
        // 过期邀请不可再接受
        assertThrows(BusinessException.class, () -> smartScheduleService.accept(c1, inv.getId()));
    }

    @Test
    @Transactional
    void startedSlotDoesNotForwardAnymore() {
        // 已过开课保护期(临近开课)的过期邀请:标记EXPIRED后不得再派下一手(僵尸邀请永动机回归)
        Long c1 = newCoach("量子塑形/测试专属");
        Long c2 = newCoach("量子塑形/测试专属");
        Resource r = newGroupResource("测试专属精品课", "含测试专属关键词的团课");
        // 开课前1小时(保护期2小时已过,但尚未开课)
        LocalDateTime start = LocalDateTime.now().plusHours(1).withNano(0);
        SlotInvite inv = insertInvite(r, c1, start);
        slotInviteMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SlotInvite>()
                .set(SlotInvite::getExpireAt, LocalDateTime.now().minusMinutes(1))
                .eq(SlotInvite::getId, inv.getId()));

        smartScheduleService.expirePending();
        assertEquals("EXPIRED", slotInviteMapper.selectById(inv.getId()).getStatus());
        assertNull(latestDraftInvite(r.getId(), start), "保护期已过的草案不应再产生新邀请");
    }

    /* ===== 夹具 ===== */

    private SlotInvite insertInvite(Resource r, Long coachId, LocalDateTime start) {
        SlotInvite inv = new SlotInvite();
        inv.setResourceId(r.getId());
        inv.setCoachId(coachId);
        inv.setStartTime(start);
        inv.setEndTime(start.plusMinutes(45));
        inv.setCapacity(20);
        inv.setBasePrice(new BigDecimal("60.00"));
        inv.setSeq(1);
        inv.setStatus("PENDING");
        inv.setExpireAt(LocalDateTime.now().plusHours(1));
        slotInviteMapper.insert(inv);
        return inv;
    }

    private SlotInvite latestDraftInvite(Long resourceId, LocalDateTime start) {
        List<SlotInvite> list = slotInviteMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SlotInvite>()
                        .eq(SlotInvite::getResourceId, resourceId)
                        .eq(SlotInvite::getStartTime, start)
                        .eq(SlotInvite::getStatus, "PENDING"));
        return list.isEmpty() ? null : list.get(list.size() - 1);
    }

    /** 管理员的智能排课通知聚合计数(未读合并后条数不变,agg_count合计恒增) */
    private Long adminScheduleAgg() {
        return notificationMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.smartfit.entity.Notification>()
                        .eq(com.smartfit.entity.Notification::getUserId, 1L)
                        .like(com.smartfit.entity.Notification::getTitle, "智能排课"))
                .stream().mapToLong(n -> n.getAggCount() == null ? 1 : n.getAggCount()).sum();
    }

    @Test
    @Transactional
    void acceptRejectedWhenCoachTimeOverlaps() {
        Long c1 = newCoach("量子塑形/测试专属");
        Long c2 = newCoach("量子塑形/测试专属");
        Resource r = newGroupResource("测试专属精品课", "含测试专属关键词的团课");
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(19).withMinute(0).withSecond(0).withNano(0);
        SlotInvite inv = insertInvite(r, c1, start);
        // c1 在重叠时段(18:30-19:30)已有生效场次 → 接受应被拒并顺延给c2
        Resource other = newGroupResource("测试重叠课", "x");
        TimeSlot clash = new TimeSlot();
        clash.setResourceId(other.getId());
        clash.setCoachId(c1);
        clash.setStartTime(start.minusMinutes(30));
        clash.setEndTime(start.plusMinutes(30));
        clash.setCapacity(10);
        clash.setBookedCount(0);
        clash.setVersion(0);
        clash.setBasePrice(new BigDecimal("50"));
        clash.setMinLevel(0);
        clash.setStatus(0);
        timeSlotMapper.insert(clash);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> smartScheduleService.accept(c1, inv.getId()));
        assertTrue(ex.getMessage().contains("顺延"));
        assertEquals("REJECTED", slotInviteMapper.selectById(inv.getId()).getStatus());
        SlotInvite second = latestDraftInvite(r.getId(), start);
        assertEquals(c2, second.getCoachId());
        // 未生成场次
        assertNull(timeSlotMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<TimeSlot>()
                        .eq(TimeSlot::getResourceId, r.getId())
                        .eq(TimeSlot::getStartTime, start)));
    }
}
