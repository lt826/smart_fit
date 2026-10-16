package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.common.result.PageVO;
import com.smartfit.entity.Booking;
import com.smartfit.entity.Notification;
import com.smartfit.entity.TimeSlot;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.NotificationMapper;
import com.smartfit.mapper.TimeSlotMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 站内通知:查询/已读/未读数 + 课前提醒发送
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationMapper notificationMapper;
    private final BookingMapper bookingMapper;
    private final TimeSlotMapper timeSlotMapper;

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    /**
     * 统一通知入口:同用户同类型同标题的未读通知聚合成一条(计数累加,内容显示最新)
     * 避免教练端被"新预约/排课邀请"刷屏;用户读过即重置,下一条重新起算
     */
    public void notify(Long userId, String type, String title, String content, String relatedType, Long relatedId) {
        Notification exist = notificationMapper.selectOne(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(Notification::getType, type)
                .eq(Notification::getTitle, title)
                .eq(Notification::getIsRead, 0)
                .orderByDesc(Notification::getCreatedAt)
                .last("limit 1"));
        if (exist != null) {
            notificationMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Notification>()
                    .set(Notification::getContent, content)
                    .set(Notification::getRelatedType, relatedType)
                    .set(Notification::getRelatedId, relatedId)
                    .set(Notification::getAggCount, (exist.getAggCount() == null ? 1 : exist.getAggCount()) + 1)
                    .set(Notification::getCreatedAt, LocalDateTime.now())
                    .eq(Notification::getId, exist.getId()));
            return;
        }
        Notification n = new Notification();
        n.setUserId(userId);
        n.setType(type);
        n.setTitle(title);
        n.setContent(content);
        n.setRelatedType(relatedType);
        n.setRelatedId(relatedId);
        n.setAggCount(1);
        notificationMapper.insert(n);
    }

    /** 我的通知分页,可按类型筛选(AUDIT/REMIND/SUSPEND/CREDIT/SYSTEM) */
    public PageVO<Notification> my(Long userId, long page, long size, String type) {
        Page<Notification> result = notificationMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<Notification>()
                        .eq(Notification::getUserId, userId)
                        .eq(type != null && !type.isEmpty(), Notification::getType, type)
                        .orderByDesc(Notification::getCreatedAt));
        return PageVO.of(result);
    }

    /** 单条已读(仅自己的) */
    public void markRead(Long userId, Long id) {
        Notification n = notificationMapper.selectById(id);
        if (n == null || !n.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "通知不存在");
        }
        if (n.getIsRead() == null || n.getIsRead() == 0) {
            notificationMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Notification>()
                    .set(Notification::getIsRead, 1)
                    .eq(Notification::getId, id));
        }
    }

    /** 全部已读 */
    public void markAllRead(Long userId) {
        notificationMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Notification>()
                .set(Notification::getIsRead, 1)
                .eq(Notification::getUserId, userId)
                .eq(Notification::getIsRead, 0));
    }

    /** 未读数(顶栏角标) */
    public long unreadCount(Long userId) {
        return notificationMapper.selectCount(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(Notification::getIsRead, 0));
    }

    /** 删除自己的通知(消息无审计依赖,物理删除) */
    public void delete(Long userId, Long id) {
        Notification n = notificationMapper.selectById(id);
        if (n == null || !n.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "通知不存在");
        }
        notificationMapper.deleteById(id);
    }

    /**
     * 课前提醒:2小时内开课的已确认预约,给会员发REMIND通知
     * 去重:同一预约单只提醒一次(related_type=BOOKING + related_id 唯一判定)
     * 不加事务:逐条独立提交,避免大批量循环时长事务占用DB连接
     */
    public int sendCourseReminders() {
        LocalDateTime now = LocalDateTime.now();
        List<Booking> confirmed = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStatus, BookingService.ST_CONFIRMED));
        int sent = 0;
        for (Booking booking : confirmed) {
            TimeSlot slot = timeSlotMapper.selectById(booking.getSlotId());
            if (slot == null) {
                continue;
            }
            // 开课时间在[now, now+2h]内才提醒
            if (slot.getStartTime().isBefore(now) || slot.getStartTime().isAfter(now.plusHours(2))) {
                continue;
            }
            // 去重:该预约单已发过REMIND
            Long exist = notificationMapper.selectCount(new LambdaQueryWrapper<Notification>()
                    .eq(Notification::getType, "REMIND")
                    .eq(Notification::getRelatedType, "BOOKING")
                    .eq(Notification::getRelatedId, booking.getId()));
            if (exist != null && exist > 0) {
                continue;
            }
            Notification n = new Notification();
            n.setUserId(booking.getMemberId());
            n.setType("REMIND");
            n.setTitle("课前提醒");
            n.setContent("您预约的课程将于 " + slot.getStartTime().format(DTF) + " 开始，记得准时到店。");
            n.setRelatedType("BOOKING");
            n.setRelatedId(booking.getId());
            notificationMapper.insert(n);
            sent++;
        }
        return sent;
    }
}
