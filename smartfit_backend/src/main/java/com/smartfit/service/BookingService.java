package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.common.result.PageVO;
import com.smartfit.entity.Booking;
import com.smartfit.entity.Coach;
import com.smartfit.entity.Member;
import com.smartfit.entity.Notification;
import com.smartfit.entity.Resource;
import com.smartfit.entity.TimeSlot;
import com.smartfit.entity.Transaction;
import com.smartfit.entity.User;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.CoachMapper;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.NotificationMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.mapper.TransactionMapper;
import com.smartfit.mapper.UserMapper;
import com.smartfit.vo.BookingVO;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 预约单核心服务:创建(校验+扣减+扣款/挂起)/支付/取消/审核/超时取消
 * 状态机: PENDING_PAY→PENDING_AUDIT→CONFIRMED→COMPLETED
 *         PENDING_PAY/PENDING_AUDIT→CANCELLED(主动/超时), PENDING_AUDIT→REJECTED
 */
@Service
@RequiredArgsConstructor
public class BookingService {

    public static final String ST_PENDING_PAY = "PENDING_PAY";
    public static final String ST_PENDING_AUDIT = "PENDING_AUDIT";
    public static final String ST_CONFIRMED = "CONFIRMED";
    public static final String ST_COMPLETED = "COMPLETED";
    public static final String ST_CANCELLED = "CANCELLED";
    public static final String ST_REJECTED = "REJECTED";
    public static final String ST_NOSHOW = "NOSHOW";

    /** 支付截止:下单后15分钟 */
    private static final int PAY_TIMEOUT_MINUTES = 15;

    /** 非终态集合(终态置active_flag=null,配合唯一索引防重复预约) */
    private static final Set<String> ACTIVE_STATUSES =
            Set.of(ST_PENDING_PAY, ST_PENDING_AUDIT, ST_CONFIRMED, ST_COMPLETED, ST_NOSHOW);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final BookingMapper bookingMapper;
    private final TimeSlotMapper timeSlotMapper;
    private final ResourceMapper resourceMapper;
    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;
    private final UserMapper userMapper;
    private final TransactionMapper transactionMapper;
    private final NotificationMapper notificationMapper;
    private final com.smartfit.mapper.AuditRecordMapper auditRecordMapper;
    private final com.smartfit.mapper.ReviewMapper reviewMapper;
    private final BenefitService benefitService;
    private final WaitlistService waitlistService;

    /* ==================== 创建预约 ==================== */

    /**
     * 会员预约场次:应用层校验(等级/权益/冲突) → 条件更新扣名额 → 生成预约单 → 余额扣款或挂起待支付
     * 整体一个事务:任何一步失败全部回滚(名额自动释放)
     * venue类预约需指定场地号,支付后直接生效(免审核);课程/私教支付后进教练确认
     */
    @Transactional
    public BookingVO create(Long memberId, Long slotId, Integer courtNo) {
        Member member = memberMapper.selectById(memberId);
        if (member == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员账户不存在");
        }

        TimeSlot slot = timeSlotMapper.selectById(slotId);
        if (slot == null || slot.getStatus() == null || slot.getStatus() != 0) {
            throw new BusinessException(ErrorCode.SLOT_NOT_BOOKABLE);
        }
        LocalDateTime now = LocalDateTime.now();
        if (!slot.getStartTime().isAfter(now)) {
            throw new BusinessException(ErrorCode.SLOT_NOT_BOOKABLE, "该场次已开始");
        }
        Resource resource = resourceMapper.selectById(slot.getResourceId());
        if (resource == null || resource.getStatus() == null || resource.getStatus() != 1) {
            throw new BusinessException(ErrorCode.SLOT_NOT_BOOKABLE, "课程已停用");
        }
        boolean venue = "venue".equals(resource.getType());

        // --- 场地号校验:仅venue类;范围1..capacity;同场次同号仅一单生效 ---
        Integer court = null;
        if (venue) {
            if (courtNo == null) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择场地号");
            }
            if (courtNo < 1 || courtNo > slot.getCapacity()) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "场地号不合法");
            }
            Long taken = bookingMapper.selectCount(new LambdaQueryWrapper<Booking>()
                    .eq(Booking::getSlotId, slotId)
                    .eq(Booking::getCourtNo, courtNo)
                    .eq(Booking::getActiveFlag, 1));
            if (taken != null && taken > 0) {
                throw new BusinessException(ErrorCode.SLOT_FULL, "该场地号已被预约");
            }
            court = courtNo;
        }

        // 有效等级:VIP须在有效期内(时长制)
        int vipLevel = benefitService.effectiveLevel(member);

        // --- 等级与权益校验 ---
        if (slot.getMinLevel() != null && slot.getMinLevel() > vipLevel) {
            throw new BusinessException(ErrorCode.LEVEL_NOT_ENOUGH);
        }
        if (slot.getCoachId() != null) {
            Coach coach = coachMapper.selectById(slot.getCoachId());
            if (coach != null && coach.getTier() != null && coach.getTier() == 1
                    && !benefitService.goldCoachAccess(vipLevel)) {
                throw new BusinessException(ErrorCode.GOLD_COACH_FORBIDDEN);
            }
        }
        if (slot.getStartTime().toLocalDate().isAfter(now.toLocalDate().plusDays(benefitService.advanceDays(vipLevel)))) {
            throw new BusinessException(ErrorCode.ADVANCE_LIMIT);
        }

        // --- 并行预约上限 ---
        Long activeCount = bookingMapper.selectCount(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getMemberId, memberId)
                .eq(Booking::getActiveFlag, 1));
        if (activeCount != null && activeCount >= benefitService.maxActiveOrders(vipLevel)) {
            throw new BusinessException(ErrorCode.ACTIVE_ORDERS_LIMIT);
        }

        // --- 会员重复预约/时间冲突(自己的生效预约) ---
        List<Booking> activeBookings = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getMemberId, memberId)
                .eq(Booking::getActiveFlag, 1));
        if (activeBookings.stream().anyMatch(b -> b.getSlotId().equals(slotId))) {
            throw new BusinessException(ErrorCode.DUPLICATE_BOOKING);
        }
        if (!activeBookings.isEmpty()) {
            List<TimeSlot> activeSlots = timeSlotMapper.selectBatchIds(
                    activeBookings.stream().map(Booking::getSlotId).toList());
            boolean overlap = activeSlots.stream().anyMatch(s ->
                    s.getStartTime().isBefore(slot.getEndTime()) && s.getEndTime().isAfter(slot.getStartTime()));
            if (overlap) {
                throw new BusinessException(ErrorCode.MEMBER_TIME_CONFLICT);
            }
        }

        // --- 容量:先快速失败,再条件更新兜底并发 ---
        if (slot.getBookedCount() >= slot.getCapacity()) {
            throw new BusinessException(ErrorCode.SLOT_FULL);
        }
        int updated = timeSlotMapper.update(null, new LambdaUpdateWrapper<TimeSlot>()
                .setSql("booked_count = booked_count + 1")
                .setSql("version = version + 1")
                .eq(TimeSlot::getId, slotId)
                .apply("booked_count < capacity"));
        if (updated == 0) {
            throw new BusinessException(ErrorCode.SLOT_FULL);
        }
        // 扣满后状态置满员
        if (slot.getBookedCount() + 1 >= slot.getCapacity()) {
            timeSlotMapper.update(null, new LambdaUpdateWrapper<TimeSlot>()
                    .set(TimeSlot::getStatus, 1)
                    .eq(TimeSlot::getId, slotId));
        }

        // --- 价格快照:基准价×等级折扣 ---
        BigDecimal discount = benefitService.priceDiscount(vipLevel);
        BigDecimal payAmount = slot.getBasePrice().multiply(discount).setScale(2, RoundingMode.HALF_UP);

        // --- 余额扣款:限定本人的条件更新,防并发超扣;不足则挂起待支付 ---
        boolean paid = memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                .setSql("balance = balance - {0}", payAmount)
                .eq(Member::getUserId, memberId)
                .apply("balance >= {0}", payAmount)) > 0;

        Booking booking = new Booking();
        booking.setBookingNo(generateBookingNo());
        booking.setMemberId(memberId);
        booking.setSlotId(slotId);
        booking.setCourtNo(court);
        booking.setBasePriceSnapshot(slot.getBasePrice());
        booking.setDiscount(discount);
        booking.setPayAmount(payAmount);
        // 签到码仅用于教练课到店核销;场地类无人核销,不生成
        booking.setCheckinCode(venue ? null : generateCheckinCode());
        booking.setActiveFlag(1);
        if (paid) {
            // 场地类免审核:支付即生效;课程/私教进教练确认
            booking.setStatus(venue ? ST_CONFIRMED : ST_PENDING_AUDIT);
            recordTransaction(memberId, TransactionType.DEDUCT, payAmount, null, booking.getBookingNo());
        } else {
            booking.setStatus(ST_PENDING_PAY);
            booking.setPayDeadline(now.plusMinutes(PAY_TIMEOUT_MINUTES));
        }
        try {
            bookingMapper.insert(booking);
        } catch (DuplicateKeyException e) {
            // uk_member_slot_active/uk_slot_court_active兜底:并发下同场次仅一单生效
            if (venue) {
                throw new BusinessException(ErrorCode.SLOT_FULL, "手慢了,该场地号刚被抢走,请换一个");
            }
            throw new BusinessException(ErrorCode.DUPLICATE_BOOKING);
        }

        // 预约成功:终结该场次候补(不再排队/不再收提醒)
        if (paid) {
            waitlistService.settleOnBooked(memberId, slotId);
        }

        notify(memberId, "SYSTEM",
                paid ? (venue ? "预约成功" : "预约成功，等待确认") : "预约待支付",
                (paid ? (venue
                        ? "您已成功预约「" + resource.getName() + "」" + courtNo + "号场，直接生效。"
                        : "您已成功预约「" + resource.getName() + "」，等待教练确认。")
                        : "您预约的「" + resource.getName() + "」需在15分钟内完成支付，超时将自动取消。"),
                "BOOKING", booking.getId());

        // 教练通知:课程/私教已支付的新预约(待确认);课程满员时一并提醒
        if (!venue && paid) {
            notify(slot.getCoachId(), "SYSTEM", "新预约提醒",
                    "会员 " + memberName(memberId) + " 预约了您的「" + resource.getName() + "」"
                            + slot.getStartTime().format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                            + " 场次，请及时确认。",
                    "BOOKING", booking.getId());
        }
        if (slot.getBookedCount() + 1 >= slot.getCapacity() && !venue) {
            notify(slot.getCoachId(), "SYSTEM", "课程已满员",
                    "您的「" + resource.getName() + "」"
                            + slot.getStartTime().format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                            + " 场次已约满（" + slot.getCapacity() + "人）。",
                    "BOOKING", booking.getId());
        }

        return toVO(booking, slot, resource, null);
    }

    /** 场地号占用情况:返回容量与已占用的场地号列表(前端据此渲染可选场地号) */
    public Map<String, Object> courtMap(Long slotId) {
        TimeSlot slot = timeSlotMapper.selectById(slotId);
        if (slot == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        Resource resource = resourceMapper.selectById(slot.getResourceId());
        if (resource == null || !"venue".equals(resource.getType())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "仅场地类预约需要选择场地号");
        }
        List<Integer> taken = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getSlotId, slotId)
                .eq(Booking::getActiveFlag, 1)
                .isNotNull(Booking::getCourtNo))
                .stream().map(Booking::getCourtNo).sorted().toList();
        return Map.of("capacity", slot.getCapacity(), "taken", taken);
    }

    /* ==================== 支付(余额) ==================== */

    @Transactional
    public void pay(Long memberId, Long bookingId) {
        Booking booking = requireOwnBooking(memberId, bookingId);
        if (!ST_PENDING_PAY.equals(booking.getStatus())) {
            throw new BusinessException(ErrorCode.BOOKING_STATUS_ERROR);
        }
        if (booking.getPayDeadline() != null && booking.getPayDeadline().isBefore(LocalDateTime.now())) {
            throw new BusinessException(ErrorCode.BOOKING_STATUS_ERROR, "支付已超时,预约单已自动取消");
        }
        Member member = memberMapper.selectById(memberId);
        int updated = memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                .setSql("balance = balance - {0}", booking.getPayAmount())
                .eq(Member::getUserId, memberId)
                .apply("balance >= {0}", booking.getPayAmount()));
        if (updated == 0) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
        }
        TimeSlot slot = timeSlotMapper.selectById(booking.getSlotId());
        boolean venue = slot == null || slot.getCoachId() == null;
        String next = venue ? ST_CONFIRMED : ST_PENDING_AUDIT;
        booking.setStatus(next);
        booking.setPayDeadline(null);
        // 显式置空支付截止(updateById默认忽略null字段)
        bookingMapper.update(null, new LambdaUpdateWrapper<Booking>()
                .set(Booking::getStatus, next)
                .set(Booking::getPayDeadline, null)
                .eq(Booking::getId, booking.getId()));
        recordTransaction(memberId, TransactionType.DEDUCT, booking.getPayAmount(), booking.getId(), booking.getBookingNo());
        waitlistService.settleOnBooked(memberId, booking.getSlotId());
        notify(memberId, "SYSTEM", "支付成功",
                venue ? "预约单 " + booking.getBookingNo() + " 已支付，预约生效。"
                        : "预约单 " + booking.getBookingNo() + " 已支付，等待教练确认。",
                "BOOKING", bookingId);
        if (!venue) {
            notify(slot.getCoachId(), "SYSTEM", "新预约提醒",
                    "会员 " + memberName(memberId) + " 已支付「"
                            + slot.getStartTime().format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                            + " 场次的预约，请及时确认。",
                    "BOOKING", bookingId);
        }
    }

    /* ==================== 会员取消 ==================== */

    @Transactional
    public void cancel(Long memberId, Long bookingId) {
        Booking booking = requireOwnBooking(memberId, bookingId);
        // 未生效状态(待支付/待确认/已确认)均可取消,已支付按规则退款
        if (!ST_PENDING_PAY.equals(booking.getStatus()) && !ST_PENDING_AUDIT.equals(booking.getStatus())
                && !ST_CONFIRMED.equals(booking.getStatus())) {
            throw new BusinessException(ErrorCode.BOOKING_STATUS_ERROR);
        }
        TimeSlot slot = timeSlotMapper.selectById(booking.getSlotId());
        int deadlineMin = benefitService.cancelDeadlineMin(benefitService.effectiveLevel(memberMapper.selectById(memberId)));
        if (slot != null && slot.getStartTime().isBefore(LocalDateTime.now().plusMinutes(deadlineMin))) {
            throw new BusinessException(ErrorCode.CANCEL_DEADLINE_PASSED);
        }
        String prevStatus = booking.getStatus();
        doCancel(booking, slot, "会员主动取消", true, ST_CANCELLED);
        // 教练通知:已进入确认环节的课程预约被取消(场地类无教练)
        if (slot != null && slot.getCoachId() != null
                && (ST_PENDING_AUDIT.equals(prevStatus) || ST_CONFIRMED.equals(prevStatus))) {
            Resource resource = resourceMapper.selectById(slot.getResourceId());
            notify(slot.getCoachId(), "SYSTEM", "会员取消预约",
                    "会员 " + memberName(memberId) + " 取消了「"
                            + (resource != null ? resource.getName() : "课程") + "」"
                            + slot.getStartTime().format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                            + " 场次的预约，名额已释放。",
                    "BOOKING", bookingId);
        }
    }

    /* ==================== 审核(教练确认/驳回,管理员审场地) ==================== */

    /** 待审核列表:教练看自己场次的,管理员看场地类(无教练)的 */
    public List<BookingVO> pendingAudits(Long operatorId, boolean admin) {
        List<Booking> bookings = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStatus, ST_PENDING_AUDIT)
                .orderByAsc(Booking::getCreatedAt));
        return bookings.stream()
                .map(b -> {
                    TimeSlot slot = timeSlotMapper.selectById(b.getSlotId());
                    boolean mine = slot != null && slot.getCoachId() != null && slot.getCoachId().equals(operatorId);
                    boolean venue = slot != null && slot.getCoachId() == null;
                    if (admin ? venue : mine) return toVO(b, slot, resourceMapper.selectById(slot.getResourceId()), null);
                    return null;
                })
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    @Transactional
    public void audit(Long operatorId, boolean admin, Long bookingId, String action, String comment) {
        Booking booking = bookingMapper.selectById(bookingId);
        if (booking == null) {
            throw new BusinessException(ErrorCode.BOOKING_NOT_FOUND);
        }
        if (!ST_PENDING_AUDIT.equals(booking.getStatus())) {
            throw new BusinessException(ErrorCode.BOOKING_STATUS_ERROR);
        }
        TimeSlot slot = timeSlotMapper.selectById(booking.getSlotId());
        // 权限:团课/私教由该场次教练审,场地由管理员审
        boolean coachOwn = slot != null && slot.getCoachId() != null && slot.getCoachId().equals(operatorId);
        boolean venueAdmin = admin && slot != null && slot.getCoachId() == null;
        if (!coachOwn && !venueAdmin) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权审核该预约单");
        }

        Long auditorId = operatorId;
        if ("CONFIRM".equals(action)) {
            booking.setStatus(ST_CONFIRMED);
            bookingMapper.updateById(booking);
            insertAuditRecord(bookingId, auditorId, "CONFIRM", comment);
            notify(booking.getMemberId(), "AUDIT", "预约已确认",
                    "您的预约 " + booking.getBookingNo() + " 已被确认，请准时到店。", "BOOKING", bookingId);
        } else if ("REJECT".equals(action)) {
            // 驳回:退款+释放名额,状态置REJECTED(区别于会员主动取消)
            doCancel(booking, slot, comment != null ? comment : "审核驳回", false, ST_REJECTED);
            insertAuditRecord(bookingId, auditorId, "REJECT", comment);
            notify(booking.getMemberId(), "AUDIT", "预约被驳回",
                    "您的预约 " + booking.getBookingNo() + " 被驳回：" + (comment != null ? comment : "不符合条件") + "，费用已退回余额。", "BOOKING", bookingId);
        } else {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "审核动作不合法");
        }
    }

    /* ==================== 超时取消(定时任务调用) ==================== */

    /** 取消所有支付超时的待支付单,返回处理条数 */
    @Transactional
    public int cancelExpiredPay() {
        List<Booking> expired = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStatus, ST_PENDING_PAY)
                .lt(Booking::getPayDeadline, LocalDateTime.now()));
        for (Booking booking : expired) {
            TimeSlot slot = timeSlotMapper.selectById(booking.getSlotId());
            doCancel(booking, slot, "支付超时自动取消", false, ST_CANCELLED);
            notify(booking.getMemberId(), "SYSTEM", "预约已超时取消",
                    "您的预约 " + booking.getBookingNo() + " 因15分钟内未支付已自动取消。", "BOOKING", booking.getId());
        }
        return expired.size();
    }

    /* ==================== 我的预约 ==================== */

    public PageVO<BookingVO> myBookings(Long memberId, long page, long size, String status) {
        Page<Booking> result = bookingMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<Booking>()
                        .eq(Booking::getMemberId, memberId)
                        // 会员侧软删除的不展示
                        .and(w -> w.eq(Booking::getMemberHidden, 0).or().isNull(Booking::getMemberHidden))
                        .eq(status != null && !status.isEmpty(), Booking::getStatus, status)
                        .orderByDesc(Booking::getCreatedAt));
        // 批量带出本人已评星级
        List<Long> bookingIds = result.getRecords().stream().map(Booking::getId).toList();
        Map<Long, Integer> scoreMap = bookingIds.isEmpty() ? Map.of()
                : reviewMapper.selectList(new LambdaQueryWrapper<com.smartfit.entity.Review>()
                        .in(com.smartfit.entity.Review::getBookingId, bookingIds))
                .stream().collect(Collectors.toMap(com.smartfit.entity.Review::getBookingId,
                        com.smartfit.entity.Review::getScore));
        List<BookingVO> vos = result.getRecords().stream().map(b -> {
            TimeSlot slot = timeSlotMapper.selectById(b.getSlotId());
            Resource resource = slot != null ? resourceMapper.selectById(slot.getResourceId()) : null;
            String coachName = slot != null && slot.getCoachId() != null ? coachName(slot.getCoachId()) : null;
            BookingVO vo = toVO(b, slot, resource, coachName);
            vo.setReviewScore(scoreMap.get(b.getId()));
            return vo;
        }).toList();
        return new PageVO<>(vos, result.getTotal(), result.getCurrent(), result.getSize());
    }

    /** 会员隐藏自己的终态预约(软删除:列表不可见,数据保留供审计统计) */
    public void hideMyBooking(Long memberId, Long bookingId) {
        Booking booking = requireOwnBooking(memberId, bookingId);
        if (ST_PENDING_PAY.equals(booking.getStatus()) || ST_PENDING_AUDIT.equals(booking.getStatus())
                || ST_CONFIRMED.equals(booking.getStatus())) {
            throw new BusinessException(ErrorCode.BOOKING_STATUS_ERROR, "仅已结束的预约可删除");
        }
        bookingMapper.update(null, new LambdaUpdateWrapper<Booking>()
                .set(Booking::getMemberHidden, 1)
                .eq(Booking::getId, bookingId));
    }

    /* ==================== 内部工具 ==================== */

    /** 取消统一出口:退款(已支付)+释放名额+置终态;finalStatus区分CANCELLED/REJECTED */
    private void doCancel(Booking booking, TimeSlot slot, String reason, boolean notifyMember, String finalStatus) {
        boolean paid = ST_PENDING_AUDIT.equals(booking.getStatus()) || ST_CONFIRMED.equals(booking.getStatus());
        if (ST_PENDING_AUDIT.equals(booking.getStatus()) || ST_CONFIRMED.equals(booking.getStatus())) {
            memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                    .setSql("balance = balance + {0}", booking.getPayAmount())
                    .eq(Member::getUserId, booking.getMemberId()));
            recordTransaction(booking.getMemberId(), TransactionType.REFUND,
                    booking.getPayAmount(), booking.getId(), booking.getBookingNo());
        }
        if (slot != null) {
            timeSlotMapper.update(null, new LambdaUpdateWrapper<TimeSlot>()
                    .setSql("booked_count = GREATEST(booked_count - 1, 0)")
                    .setSql("version = version + 1")
                    .eq(TimeSlot::getId, slot.getId()));
            if (slot.getStatus() != null && slot.getStatus() == 1) {
                timeSlotMapper.update(null, new LambdaUpdateWrapper<TimeSlot>()
                        .set(TimeSlot::getStatus, 0)
                        .eq(TimeSlot::getId, slot.getId()));
            }
            // 名额已释放:提醒候补队列(先到先得)
            waitlistService.onVacancy(slot.getId());
        }
        booking.setStatus(finalStatus);
        booking.setActiveFlag(null);
        booking.setCancelReason(reason);
        booking.setPayDeadline(null);
        // 终态落库:active_flag必须显式置NULL(腾出唯一索引,允许该会员再次预约同一场次)
        bookingMapper.update(null, new LambdaUpdateWrapper<Booking>()
                .set(Booking::getStatus, finalStatus)
                .set(Booking::getActiveFlag, null)
                .set(Booking::getCancelReason, reason)
                .set(Booking::getPayDeadline, null)
                .eq(Booking::getId, booking.getId()));
        if (notifyMember) {
            notify(booking.getMemberId(), "SYSTEM", "预约已取消",
                    "您的预约 " + booking.getBookingNo() + " 已取消" + (paid ? "，费用已退回余额。" : "。"), "BOOKING", booking.getId());
        }
    }

    private Booking requireOwnBooking(Long memberId, Long bookingId) {
        Booking booking = bookingMapper.selectById(bookingId);
        if (booking == null || !booking.getMemberId().equals(memberId)) {
            throw new BusinessException(ErrorCode.BOOKING_NOT_FOUND);
        }
        return booking;
    }

    private void recordTransaction(Long memberId, String type, BigDecimal amount, Long bookingId, String bookingNo) {
        Transaction tx = new Transaction();
        tx.setMemberId(memberId);
        tx.setType(type);
        tx.setAmount(amount);
        tx.setBalanceAfter(memberMapper.selectById(memberId).getBalance());
        tx.setPayMethod("BALANCE");
        tx.setBookingId(bookingId);
        tx.setStatus(1);
        transactionMapper.insert(tx);
    }

    private void insertAuditRecord(Long bookingId, Long auditorId, String action, String comment) {
        com.smartfit.entity.AuditRecord record = new com.smartfit.entity.AuditRecord();
        record.setBookingId(bookingId);
        record.setAuditorId(auditorId);
        record.setAction(action);
        record.setComment(comment);
        // 复用Mapper:直接通过容器内已有Mapper避免新增文件?AuditRecordMapper已由批量生成存在
        auditRecordMapper.insert(record);
    }

    private void notify(Long userId, String type, String title, String content, String relatedType, Long relatedId) {
        Notification n = new Notification();
        n.setUserId(userId);
        n.setType(type);
        n.setTitle(title);
        n.setContent(content);
        n.setRelatedType(relatedType);
        n.setRelatedId(relatedId);
        notificationMapper.insert(n);
    }

    private String coachName(Long coachId) {
        User user = userMapper.selectById(coachId);
        return user != null ? user.getNickname() : null;
    }

    private String memberName(Long memberId) {
        User user = userMapper.selectById(memberId);
        return user != null ? user.getNickname() : ("会员#" + memberId);
    }

    private String generateBookingNo() {
        return "GR" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + String.format("%03d", RANDOM.nextInt(1000));
    }

    private String generateCheckinCode() {
        return String.format("%06d", RANDOM.nextInt(1000000));
    }

    private BookingVO toVO(Booking b, TimeSlot slot, Resource resource, String coachName) {
        BookingVO vo = new BookingVO();
        vo.setId(b.getId());
        vo.setBookingNo(b.getBookingNo());
        vo.setSlotId(b.getSlotId());
        vo.setCourtNo(b.getCourtNo());
        if (slot != null) {
            vo.setResourceId(slot.getResourceId());
            vo.setCoachId(slot.getCoachId());
            vo.setCoachName(coachName != null ? coachName : (slot.getCoachId() != null ? coachName(slot.getCoachId()) : null));
            vo.setStartTime(slot.getStartTime());
            vo.setEndTime(slot.getEndTime());
        }
        if (resource != null) {
            vo.setResourceName(resource.getName());
            vo.setResourceType(resource.getType());
        }
        vo.setStatus(b.getStatus());
        vo.setBasePrice(b.getBasePriceSnapshot());
        vo.setDiscount(b.getDiscount());
        vo.setPayAmount(b.getPayAmount());
        boolean coachLed = slot != null && slot.getCoachId() != null;
        vo.setCheckinCode(coachLed && (ST_CONFIRMED.equals(b.getStatus()) || ST_COMPLETED.equals(b.getStatus()))
                ? b.getCheckinCode() : null);
        vo.setPayDeadline(b.getPayDeadline());
        vo.setCancelReason(b.getCancelReason());
        vo.setCreatedAt(b.getCreatedAt());
        return vo;
    }

    /** 交易类型常量 */
    private static final class TransactionType {
        static final String DEDUCT = "DEDUCT";
        static final String REFUND = "REFUND";
    }

    /** 终态判断供外部使用 */
    public static boolean isActive(String status) {
        return ACTIVE_STATUSES.contains(status);
    }
}
