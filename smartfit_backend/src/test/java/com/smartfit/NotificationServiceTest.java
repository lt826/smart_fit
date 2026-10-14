package com.smartfit;

import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.result.PageVO;
import com.smartfit.entity.Booking;
import com.smartfit.entity.Notification;
import com.smartfit.entity.Resource;
import com.smartfit.entity.TimeSlot;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.NotificationMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 通知服务测试:已读/未读数 + 课前提醒去重
 */
@SpringBootTest
class NotificationServiceTest {

    private static final Long LI = 4L;
    private static final Long ZHANG = 5L;

    @Autowired
    private NotificationService notificationService;
    @Autowired
    private NotificationMapper notificationMapper;
    @Autowired
    private BookingMapper bookingMapper;
    @Autowired
    private TimeSlotMapper timeSlotMapper;
    @Autowired
    private ResourceMapper resourceMapper;

    @Test
    @Transactional
    void readAndUnreadCount() {
        Long before = notificationService.unreadCount(LI);
        Notification n = new Notification();
        n.setUserId(LI);
        n.setType("SYSTEM");
        n.setTitle("测试通知");
        n.setContent("内容");
        notificationMapper.insert(n);

        assertEquals(before + 1, notificationService.unreadCount(LI));

        // 别人不能标已读
        assertThrows(BusinessException.class, () -> notificationService.markRead(ZHANG, n.getId()));
        notificationService.markRead(LI, n.getId());
        assertEquals(before, notificationService.unreadCount(LI));
    }

    @Test
    @Transactional
    void markAllRead() {
        for (int i = 0; i < 3; i++) {
            Notification n = new Notification();
            n.setUserId(ZHANG);
            n.setType("SYSTEM");
            n.setTitle("批量" + i);
            n.setContent("x");
            notificationMapper.insert(n);
        }
        notificationService.markAllRead(ZHANG);
        assertEquals(0, notificationService.unreadCount(ZHANG));
        // 分页仍可见(只是已读)
        PageVO<Notification> page = notificationService.my(ZHANG, 1, 10, null);
        assertTrue(page.getTotal() >= 3);
    }

    @Test
    @Transactional
    void deleteOwnNotification() {
        Notification n = new Notification();
        n.setUserId(LI);
        n.setType("SYSTEM");
        n.setTitle("待删除");
        n.setContent("x");
        notificationMapper.insert(n);

        // 他人不可删
        assertThrows(BusinessException.class, () -> notificationService.delete(ZHANG, n.getId()));
        notificationService.delete(LI, n.getId());
        assertEquals(0, notificationMapper.selectCount(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Notification>()
                        .eq(Notification::getId, n.getId())));
    }

    @Test
    @Transactional
    void courseReminderSentOnce() {
        // 1.5小时后开课的已确认单 → 应触发提醒
        Resource r = new Resource();
        r.setName("提醒测试课");
        r.setType("group");
        r.setStatus(1);
        r.setMinLevel(0);
        resourceMapper.insert(r);
        TimeSlot s = new TimeSlot();
        s.setResourceId(r.getId());
        s.setCoachId(2L);
        s.setStartTime(LocalDateTime.now().plusMinutes(90).withSecond(11));
        s.setEndTime(LocalDateTime.now().plusMinutes(150).withSecond(11));
        s.setCapacity(5);
        s.setBookedCount(1);
        s.setVersion(0);
        s.setBasePrice(new BigDecimal("30"));
        s.setMinLevel(0);
        s.setStatus(0);
        timeSlotMapper.insert(s);
        Booking b = new Booking();
        b.setBookingNo("RM" + System.nanoTime() % 100000);
        b.setMemberId(LI);
        b.setSlotId(s.getId());
        b.setStatus("CONFIRMED");
        b.setActiveFlag(1);
        b.setBasePriceSnapshot(new BigDecimal("30"));
        b.setDiscount(BigDecimal.ONE);
        b.setPayAmount(new BigDecimal("30"));
        b.setCheckinCode(String.format("%06d", System.nanoTime() % 1000000));
        bookingMapper.insert(b);

        int first = notificationService.sendCourseReminders();
        assertTrue(first >= 1, "应至少发出1条提醒(含测试单)");
        // 第二轮扫描:同一单不重复发
        int second = notificationService.sendCourseReminders();
        Long reminders = notificationMapper.selectCount(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Notification>()
                        .eq(Notification::getType, "REMIND")
                        .eq(Notification::getRelatedId, b.getId()));
        assertEquals(1, reminders.longValue(), "同一预约只提醒一次");
        assertTrue(second <= first);
    }
}
