package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.entity.Notification;
import com.smartfit.entity.Resource;
import com.smartfit.entity.TimeSlot;
import com.smartfit.entity.Waitlist;
import com.smartfit.mapper.NotificationMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.mapper.WaitlistMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 候补队列:满员场次排队,有空位释放时给候补会员发提醒(先到先得,不锁位)
 * 生命周期: WAITING排队(开课前可随时CANCELLED)
 */
@Service
@RequiredArgsConstructor
public class WaitlistService {

    private final WaitlistMapper waitlistMapper;
    private final TimeSlotMapper timeSlotMapper;
    private final ResourceMapper resourceMapper;
    private final NotificationMapper notificationMapper;
    private final com.smartfit.mapper.BookingMapper bookingMapper;

    private static final DateTimeFormatter DTf = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    /** 加入候补:场次须未开始,本人无生效预约且未在排队中 */
    @Transactional
    public void join(Long memberId, Long slotId) {
        TimeSlot slot = requireFutureSlot(slotId);
        Long waiting = waitlistMapper.selectCount(new LambdaQueryWrapper<Waitlist>()
                .eq(Waitlist::getSlotId, slotId)
                .eq(Waitlist::getMemberId, memberId)
                .eq(Waitlist::getStatus, "WAITING"));
        if (waiting != null && waiting > 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "您已在该场次的候补队列中");
        }
        Waitlist w = new Waitlist();
        w.setSlotId(slotId);
        w.setMemberId(memberId);
        w.setStatus("WAITING");
        waitlistMapper.insert(w);
    }

    /** 取消候补:开课前任意时间可退 */
    @Transactional
    public void cancel(Long memberId, Long slotId) {
        requireFutureSlot(slotId);
        waitlistMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Waitlist>()
                .set(Waitlist::getStatus, "CANCELLED")
                .eq(Waitlist::getSlotId, slotId)
                .eq(Waitlist::getMemberId, memberId)
                .eq(Waitlist::getStatus, "WAITING"));
    }

    /** 我正在候补的场次id列表(前端按钮状态用) */
    public List<Long> myWaitingSlotIds(Long memberId) {
        return waitlistMapper.selectList(new LambdaQueryWrapper<Waitlist>()
                        .eq(Waitlist::getMemberId, memberId)
                        .eq(Waitlist::getStatus, "WAITING"))
                .stream().map(Waitlist::getSlotId).toList();
    }

    /** 我有生效预约的场次id列表(前端"已预约"标记用) */
    public List<Long> myBookedSlotIds(Long memberId) {
        return bookingMapper.selectList(new LambdaQueryWrapper<com.smartfit.entity.Booking>()
                        .eq(com.smartfit.entity.Booking::getMemberId, memberId)
                        .eq(com.smartfit.entity.Booking::getActiveFlag, 1))
                .stream().map(com.smartfit.entity.Booking::getSlotId).distinct().toList();
    }

    /** 预约成功后终结候补:该场次不再排队,也不会再收到空位提醒 */
    @Transactional
    public void settleOnBooked(Long memberId, Long slotId) {
        waitlistMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Waitlist>()
                .set(Waitlist::getStatus, "CANCELLED")
                .eq(Waitlist::getSlotId, slotId)
                .eq(Waitlist::getMemberId, memberId)
                .eq(Waitlist::getStatus, "WAITING"));
    }

    /** 有名额释放(取消/超时/驳回后调用):给全部候补会员发提醒,先到先得 */
    public void onVacancy(Long slotId) {
        List<Waitlist> waiting = waitlistMapper.selectList(new LambdaQueryWrapper<Waitlist>()
                .eq(Waitlist::getSlotId, slotId)
                .eq(Waitlist::getStatus, "WAITING"));
        if (waiting.isEmpty()) {
            return;
        }
        TimeSlot slot = timeSlotMapper.selectById(slotId);
        if (slot == null || slot.getBookedCount() >= slot.getCapacity()) {
            return;
        }
        Resource resource = resourceMapper.selectById(slot.getResourceId());
        String name = resource != null ? resource.getName() : "课程";
        String time = slot.getStartTime().format(DTf);
        for (Waitlist w : waiting) {
            Notification n = new Notification();
            n.setUserId(w.getMemberId());
            n.setType("SYSTEM");
            n.setTitle("候补提醒");
            n.setContent("您候补的『" + name + " " + time + "』有空位释放，先到先得，请尽快前往「课程与场地」完成预约。");
            n.setRelatedType("SLOT");
            n.setRelatedId(slotId);
            notificationMapper.insert(n);
        }
    }

    private TimeSlot requireFutureSlot(Long slotId) {
        TimeSlot slot = timeSlotMapper.selectById(slotId);
        if (slot == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        if (!slot.getStartTime().isAfter(LocalDateTime.now())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该场次已开始,无法操作候补");
        }
        return slot;
    }
}
