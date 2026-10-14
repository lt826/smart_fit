package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.entity.Booking;
import com.smartfit.entity.CreditLog;
import com.smartfit.entity.Member;
import com.smartfit.entity.Notification;
import com.smartfit.entity.TimeSlot;
import com.smartfit.entity.UsageRecord;
import com.smartfit.entity.User;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.CoachMapper;
import com.smartfit.mapper.CreditLogMapper;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.NotificationMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.mapper.UsageRecordMapper;
import com.smartfit.mapper.UserMapper;
import com.smartfit.vo.CheckinResultVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 到店核销:教练输入会员签到码完成核销;开课后未核销的判定爽约
 */
@Service
@RequiredArgsConstructor
public class CheckinService {

    private final BookingMapper bookingMapper;
    private final TimeSlotMapper timeSlotMapper;
    private final UsageRecordMapper usageRecordMapper;
    private final UserMapper userMapper;
    private final ResourceMapper resourceMapper;
    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;
    private final CreditLogMapper creditLogMapper;
    private final NotificationMapper notificationMapper;

    /** 爽约扣分 */
    private static final int NOSHOW_DEDUCTION = 20;
    /** 正常核销恢复分 */
    private static final int CHECKIN_RECOVERY = 2;
    /** 信用分下限 */
    private static final int CREDIT_FLOOR = 0;
    /** 信用分上限 */
    private static final int CREDIT_CEILING = 100;

    /**
     * 教练输码核销:签到码定位预约单
     * 规则:单必须已确认;场次须已开始(允许提前到店也核销不了,以开始时间为准);
     * 教练只能核销自己场次的单(场地类无教练,暂不开放自助核销)
     */
    @Transactional
    public CheckinResultVO checkinByCode(Long operatorId, String code) {
        Booking booking = bookingMapper.selectOne(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getCheckinCode, code));
        if (booking == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "签到码不存在,请会员在「我的预约」中核对");
        }
        TimeSlot slot = timeSlotMapper.selectById(booking.getSlotId());
        if (slot == null || slot.getCoachId() == null || !slot.getCoachId().equals(operatorId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "该预约不属于您的场次");
        }
        return doCheckin(booking, slot, operatorId);
    }

    /** 教练从待核销列表点确认(效果同输码) */
    @Transactional
    public CheckinResultVO checkinById(Long operatorId, Long bookingId) {
        Booking booking = bookingMapper.selectById(bookingId);
        if (booking == null) {
            throw new BusinessException(ErrorCode.BOOKING_NOT_FOUND);
        }
        TimeSlot slot = timeSlotMapper.selectById(booking.getSlotId());
        if (slot == null || slot.getCoachId() == null || !slot.getCoachId().equals(operatorId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "该预约不属于您的场次");
        }
        return doCheckin(booking, slot, operatorId);
    }

    private CheckinResultVO doCheckin(Booking booking, TimeSlot slot, Long operatorId) {
        if (!BookingService.ST_CONFIRMED.equals(booking.getStatus())) {
            throw new BusinessException(ErrorCode.BOOKING_STATUS_ERROR,
                    "当前状态不可核销(须为已确认)");
        }
        LocalDateTime now = LocalDateTime.now();
        // 允许提前5分钟核销(会员提前到店、教练课前集中扫码的真实场景)
        if (now.isBefore(slot.getStartTime().minusMinutes(5))) {
            throw new BusinessException(ErrorCode.BOOKING_STATUS_ERROR, "开课前5分钟才可核销");
        }
        if (now.isAfter(slot.getEndTime().plusMinutes(120))) {
            throw new BusinessException(ErrorCode.BOOKING_STATUS_ERROR, "已超过核销时限(课后2小时)");
        }

        booking.setStatus(BookingService.ST_COMPLETED);
        // 已完成为终态:释放active_flag,不再占用并行预约上限
        bookingMapper.update(null, new LambdaUpdateWrapper<Booking>()
                .set(Booking::getStatus, BookingService.ST_COMPLETED)
                .set(Booking::getActiveFlag, null)
                .eq(Booking::getId, booking.getId()));

        UsageRecord record = new UsageRecord();
        record.setBookingId(booking.getId());
        record.setCoachId(operatorId);
        record.setCheckinTime(now);
        record.setStatus(1);
        usageRecordMapper.insert(record);

        // 正常核销恢复信用分(+2,上限100)
        changeCredit(booking.getMemberId(), CHECKIN_RECOVERY, "正常核销", booking.getId());

        CheckinResultVO vo = new CheckinResultVO();
        vo.setBookingId(booking.getId());
        vo.setBookingNo(booking.getBookingNo());
        User member = userMapper.selectById(booking.getMemberId());
        vo.setMemberName(member != null ? member.getNickname() : ("会员#" + booking.getMemberId()));
        vo.setResourceName(resourceMapper.selectById(slot.getResourceId()).getName());
        vo.setSlotId(slot.getId());
        vo.setSlotTime(slot.getStartTime());
        vo.setCheckinTime(now);
        return vo;
    }

    /** 教练的待核销列表:自己场次已确认、进入核销窗口(开课前5分钟起)的预约 */
    public List<CheckinResultVO> pendingCheckins(Long operatorId) {
        List<Booking> bookings = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStatus, BookingService.ST_CONFIRMED)
                .orderByAsc(Booking::getCreatedAt));
        LocalDateTime now = LocalDateTime.now();
        return bookings.stream()
                .map(b -> {
                    TimeSlot slot = timeSlotMapper.selectById(b.getSlotId());
                    if (slot == null || slot.getCoachId() == null || !slot.getCoachId().equals(operatorId)) {
                        return null;
                    }
                    if (now.isBefore(slot.getStartTime().minusMinutes(5))) {
                        return null; // 未进入核销窗口
                    }
                    CheckinResultVO vo = new CheckinResultVO();
                    vo.setBookingId(b.getId());
                    vo.setBookingNo(b.getBookingNo());
                    User member = userMapper.selectById(b.getMemberId());
                    vo.setMemberName(member != null ? member.getNickname() : ("会员#" + b.getMemberId()));
                    vo.setResourceName(resourceMapper.selectById(slot.getResourceId()).getName());
                    vo.setSlotId(slot.getId());
                    vo.setSlotTime(slot.getStartTime());
                    return vo;
                })
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    /**
     * 使用超时判定:已确认但结束超2小时未核销 → 爽约(NOSHOW)
     * 爽约处理:释放名额 + 扣信用分20 + 记爽约使用记录 + 通知会员
     */
    @Transactional
    public int markNoshow() {
        LocalDateTime deadline = LocalDateTime.now().minusMinutes(120);
        List<Booking> confirmed = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStatus, BookingService.ST_CONFIRMED));
        int count = 0;
        for (Booking booking : confirmed) {
            TimeSlot slot = timeSlotMapper.selectById(booking.getSlotId());
            // 场地类无教练:包场已付费,不来也无损失,不判爽约(由completeEndedVenues收尾)
            if (slot == null || slot.getCoachId() == null) {
                continue;
            }
            if (slot.getEndTime().isBefore(deadline)) {
                bookingMapper.update(null, new LambdaUpdateWrapper<Booking>()
                        .set(Booking::getStatus, BookingService.ST_NOSHOW)
                        .set(Booking::getActiveFlag, null)
                        .set(Booking::getCancelReason, "开课未签到,系统判定爽约")
                        .eq(Booking::getId, booking.getId()));
                UsageRecord record = new UsageRecord();
                record.setBookingId(booking.getId());
                record.setCoachId(slot.getCoachId());
                record.setStatus(0);
                usageRecordMapper.insert(record);

                // 释放名额(保持booked_count与实际一致)
                timeSlotMapper.update(null, new LambdaUpdateWrapper<TimeSlot>()
                        .setSql("booked_count = GREATEST(booked_count - 1, 0)")
                        .setSql("version = version + 1")
                        .eq(TimeSlot::getId, slot.getId()));

                // 扣信用分(-20,下限0)
                changeCredit(booking.getMemberId(), -NOSHOW_DEDUCTION, "爽约扣分", booking.getId());

                // 通知会员
                notifyUser(booking.getMemberId(), "CREDIT", "爽约扣分",
                        "您的预约 " + booking.getBookingNo() + " 因未签到被判定爽约，信用分 -" + NOSHOW_DEDUCTION + "。",
                        "BOOKING", booking.getId());
                // 通知教练(场地类无教练)
                if (slot.getCoachId() != null) {
                    notifyUser(slot.getCoachId(), "CREDIT", "会员爽约提醒",
                            "会员 " + memberName(booking.getMemberId()) + " 未到场核销「"
                                    + timeSlotText(slot) + "」场次，已判定爽约（信用分-" + NOSHOW_DEDUCTION + "）。",
                            "BOOKING", booking.getId());
                }
                count++;
            }
        }
        return count;
    }

    /**
     * 场次核销名单:教练查看自己场次的已核销/未到两组名单
     * checked=已核销(COMPLETED,带核销时间); absent=未到(CONFIRMED待核销+NOSHOW已判爽约)
     */
    public Map<String, Object> roster(Long operatorId, Long slotId) {
        TimeSlot slot = timeSlotMapper.selectById(slotId);
        if (slot == null || slot.getCoachId() == null || !slot.getCoachId().equals(operatorId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "该场次不属于您");
        }
        List<Booking> bookings = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getSlotId, slotId)
                .in(Booking::getStatus, BookingService.ST_COMPLETED, BookingService.ST_CONFIRMED, BookingService.ST_NOSHOW)
                .orderByAsc(Booking::getCreatedAt));
        // 核销时间来自usage_record
        Map<Long, LocalDateTime> checkinTimes = Map.of();
        List<Long> bookingIds = bookings.stream().map(Booking::getId).toList();
        if (!bookingIds.isEmpty()) {
            checkinTimes = usageRecordMapper.selectList(new LambdaQueryWrapper<UsageRecord>()
                            .in(UsageRecord::getBookingId, bookingIds)
                            .eq(UsageRecord::getStatus, 1))
                    .stream().collect(Collectors.toMap(UsageRecord::getBookingId, UsageRecord::getCheckinTime, (a, b) -> a));
        }
        Map<Long, LocalDateTime> finalCheckinTimes = checkinTimes;
        List<Map<String, Object>> checked = new java.util.ArrayList<>();
        List<Map<String, Object>> absent = new java.util.ArrayList<>();
        for (Booking b : bookings) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("bookingId", b.getId());
            item.put("bookingNo", b.getBookingNo());
            item.put("memberName", memberName(b.getMemberId()));
            item.put("courtNo", b.getCourtNo());
            if (BookingService.ST_COMPLETED.equals(b.getStatus())) {
                item.put("checkinTime", finalCheckinTimes.get(b.getId()));
                checked.add(item);
            } else {
                item.put("noshow", BookingService.ST_NOSHOW.equals(b.getStatus()));
                absent.add(item);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("slotId", slotId);
        out.put("startTime", slot.getStartTime());
        out.put("endTime", slot.getEndTime());
        out.put("checked", checked);
        out.put("absent", absent);
        return out;
    }

    private String memberName(Long memberId) {
        User user = userMapper.selectById(memberId);
        return user != null ? user.getNickname() : ("会员#" + memberId);
    }

    private String timeSlotText(TimeSlot slot) {
        return slot.getStartTime().format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm"));
    }

    /**
     * 场地类预约收尾:时段结束超2小时后置为已完成
     * 包场语义:费用已付,到不到场都是会员自己的事;仅释放active_flag并行额度,不扣分不通知
     */
    @Transactional
    public int completeEndedVenues() {
        LocalDateTime deadline = LocalDateTime.now().minusMinutes(120);
        List<Booking> confirmed = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStatus, BookingService.ST_CONFIRMED));
        int count = 0;
        for (Booking booking : confirmed) {
            TimeSlot slot = timeSlotMapper.selectById(booking.getSlotId());
            if (slot == null || slot.getCoachId() != null || !slot.getEndTime().isBefore(deadline)) {
                continue;
            }
            bookingMapper.update(null, new LambdaUpdateWrapper<Booking>()
                    .set(Booking::getStatus, BookingService.ST_COMPLETED)
                    .set(Booking::getActiveFlag, null)
                    .eq(Booking::getId, booking.getId()));
            count++;
        }
        return count;
    }

    /**
     * 信用分变动:更新member.credit_score(钳位0-100) + 写credit_log
     * delta为正=恢复,为负=扣分
     */
    private void changeCredit(Long memberId, int delta, String reason, Long bookingId) {
        Member member = memberMapper.selectById(memberId);
        if (member == null) return;
        int current = member.getCreditScore() != null ? member.getCreditScore() : 100;
        int updated = Math.max(CREDIT_FLOOR, Math.min(CREDIT_CEILING, current + delta));
        if (updated == current && delta != 0) return;

        memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getCreditScore, updated)
                .eq(Member::getUserId, memberId));

        CreditLog log = new CreditLog();
        log.setMemberId(memberId);
        log.setChange(delta);
        log.setReason(reason);
        log.setBookingId(bookingId);
        creditLogMapper.insert(log);
    }

    private void notifyUser(Long userId, String type, String title, String content, String relatedType, Long relatedId) {
        Notification n = new Notification();
        n.setUserId(userId);
        n.setType(type);
        n.setTitle(title);
        n.setContent(content);
        n.setRelatedType(relatedType);
        n.setRelatedId(relatedId);
        notificationMapper.insert(n);
    }
}
