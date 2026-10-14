package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.entity.Booking;
import com.smartfit.entity.Coach;
import com.smartfit.entity.Resource;
import com.smartfit.entity.Review;
import com.smartfit.entity.TimeSlot;
import com.smartfit.entity.User;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.CoachMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.ReviewMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.mapper.UserMapper;
import com.smartfit.vo.ReviewVO;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 服务评价:仅已核销(COMPLETED)可评,一单一评(唯一索引兜底),评分后维护教练冗余均分
 */
@Service
@RequiredArgsConstructor
public class ReviewService {

    private final ReviewMapper reviewMapper;
    private final BookingMapper bookingMapper;
    private final TimeSlotMapper timeSlotMapper;
    private final ResourceMapper resourceMapper;
    private final CoachMapper coachMapper;
    private final UserMapper userMapper;

    /** 会员评价自己的预约单 */
    @Transactional
    public void create(Long memberId, Long bookingId, Integer score, String content) {
        if (score == null || score < 1 || score > 5) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "评分需在1-5星之间");
        }
        Booking booking = bookingMapper.selectById(bookingId);
        if (booking == null || !booking.getMemberId().equals(memberId)) {
            throw new BusinessException(ErrorCode.BOOKING_NOT_FOUND);
        }
        if (!BookingService.ST_COMPLETED.equals(booking.getStatus())) {
            throw new BusinessException(ErrorCode.BOOKING_STATUS_ERROR, "只有已核销的预约才能评价");
        }
        Long exist = reviewMapper.selectCount(new LambdaQueryWrapper<Review>()
                .eq(Review::getBookingId, bookingId));
        if (exist > 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该预约已评价过");
        }

        TimeSlot slot = timeSlotMapper.selectById(booking.getSlotId());
        if (slot == null || slot.getCoachId() == null) {
            // 场地类为包场,无教练无服务,不参与评价
            throw new BusinessException(ErrorCode.PARAM_ERROR, "场地预约无需评价");
        }
        Review review = new Review();
        review.setBookingId(bookingId);
        review.setMemberId(memberId);
        review.setCoachId(slot != null ? slot.getCoachId() : null);
        review.setResourceId(slot != null ? slot.getResourceId() : null);
        review.setScore(score);
        review.setContent(content);
        try {
            reviewMapper.insert(review);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该预约已评价过");
        }

        if (review.getCoachId() != null) {
            refreshCoachAvgScore(review.getCoachId());
        }
    }

    /**
     * 重算教练评分(评价增删后调用)
     * 10分制:会员1-5星评价×2;8分及以上自动晋升金牌教练,不足自动降级
     */
    public void refreshCoachAvgScore(Long coachId) {
        List<Review> reviews = reviewMapper.selectList(new LambdaQueryWrapper<Review>()
                .eq(Review::getCoachId, coachId));
        Double avg = reviews.isEmpty() ? null
                : Math.round(reviews.stream().mapToInt(Review::getScore).average().orElse(0) * 2 * 10) / 10.0;
        coachMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Coach>()
                .set(Coach::getAvgScore, avg)
                .set(Coach::getTier, avg != null && avg >= 8 ? 1 : 0)
                .eq(Coach::getUserId, coachId));
    }

    /** 教练的被评列表(会员匿名:不返回会员身份) */
    public List<ReviewVO> listByCoach(Long coachId) {
        List<ReviewVO> vos = toVOs(reviewMapper.selectList(new LambdaQueryWrapper<Review>()
                .eq(Review::getCoachId, coachId)
                .orderByDesc(Review::getCreatedAt)));
        vos.forEach(v -> v.setMemberName(null));
        return vos;
    }

    /** 会员的已评价列表 */
    public List<ReviewVO> listByMember(Long memberId) {
        return toVOs(reviewMapper.selectList(new LambdaQueryWrapper<Review>()
                .eq(Review::getMemberId, memberId)
                .orderByDesc(Review::getCreatedAt)));
    }

    /** 资源的最近评价(课程详情展示用) */
    public List<ReviewVO> listByResource(Long resourceId) {
        return toVOs(reviewMapper.selectList(new LambdaQueryWrapper<Review>()
                .eq(Review::getResourceId, resourceId)
                .orderByDesc(Review::getCreatedAt)
                .last("limit 20")));
    }

    private List<ReviewVO> toVOs(List<Review> reviews) {
        if (reviews.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> bookingSlot = bookingMapper.selectBatchIds(
                        reviews.stream().map(Review::getBookingId).distinct().toList())
                .stream().collect(Collectors.toMap(Booking::getId, Booking::getSlotId));
        Map<Long, TimeSlot> slotMap = timeSlotMapper.selectBatchIds(bookingSlot.values().stream().distinct().toList())
                .stream().collect(Collectors.toMap(TimeSlot::getId, Function.identity()));
        Map<Long, Resource> resourceMap = resourceMapper.selectList(null).stream()
                .collect(Collectors.toMap(Resource::getId, Function.identity()));
        Map<Long, User> userMap = userMapper.selectList(null).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        return reviews.stream().map(r -> {
            ReviewVO vo = new ReviewVO();
            vo.setId(r.getId());
            vo.setBookingId(r.getBookingId());
            vo.setScore(r.getScore());
            vo.setContent(r.getContent());
            vo.setCreatedAt(r.getCreatedAt());
            TimeSlot slot = slotMap.get(bookingSlot.get(r.getBookingId()));
            if (slot != null) {
                Resource res = resourceMap.get(slot.getResourceId());
                if (res != null) {
                    vo.setResourceName(res.getName());
                }
                if (slot.getCoachId() != null) {
                    User coach = userMap.get(slot.getCoachId());
                    vo.setCoachName(coach != null ? coach.getNickname() : null);
                }
            }
            User member = userMap.get(r.getMemberId());
            vo.setMemberName(member != null ? member.getNickname() : ("会员#" + r.getMemberId()));
            return vo;
        }).toList();
    }
}
