package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.entity.Resource;
import com.smartfit.entity.TimeSlot;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.vo.CoachSlotVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 教练排班:发布/查询/取消自己的场次
 */
@Service
@RequiredArgsConstructor
public class CoachSlotService {

    private final TimeSlotMapper timeSlotMapper;
    private final ResourceMapper resourceMapper;

    /**
     * 发布场次(即时上架)
     * 校验:资源存在且开放、类型为团课/私教(场地无需教练发布)、时间在未来、
     *      教练时间不重叠、资源时段未被占用
     */
    public CoachSlotVO publish(Long coachId, Long resourceId, LocalDateTime startTime,
                               LocalDateTime endTime, Integer capacity, java.math.BigDecimal basePrice) {
        if (!startTime.isAfter(LocalDateTime.now())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "发布时间必须晚于当前时间");
        }
        if (!endTime.isAfter(startTime)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "结束时间必须晚于开始时间");
        }

        Resource resource = resourceMapper.selectById(resourceId);
        if (resource == null || resource.getStatus() == null || resource.getStatus() != 1) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "课程资源不存在或未开放");
        }
        if ("venue".equals(resource.getType())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "场地为自助使用,无需教练发布");
        }

        // 冲突检测一:该教练此时间段已有场次(已取消的不占用时间)
        if (hasOverlap(timeSlotMapper.selectCount(new LambdaQueryWrapper<TimeSlot>()
                .eq(TimeSlot::getCoachId, coachId)
                .ne(TimeSlot::getStatus, 2)
                .lt(TimeSlot::getStartTime, endTime)
                .gt(TimeSlot::getEndTime, startTime)))) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "您在该时间段已有课程安排");
        }
        // 冲突检测二:该资源此时间段已被占用
        if (hasOverlap(timeSlotMapper.selectCount(new LambdaQueryWrapper<TimeSlot>()
                .eq(TimeSlot::getResourceId, resourceId)
                .ne(TimeSlot::getStatus, 2)
                .lt(TimeSlot::getStartTime, endTime)
                .gt(TimeSlot::getEndTime, startTime)))) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该资源在此时间段已被占用");
        }

        TimeSlot slot = new TimeSlot();
        slot.setResourceId(resourceId);
        slot.setCoachId(coachId);
        slot.setTemplateId(null);
        slot.setStartTime(startTime);
        slot.setEndTime(endTime);
        slot.setCapacity(capacity);
        slot.setBookedCount(0);
        slot.setVersion(0);
        slot.setBasePrice(basePrice);
        slot.setMinLevel(resource.getMinLevel());
        slot.setStatus(0);
        timeSlotMapper.insert(slot);

        CoachSlotVO vo = new CoachSlotVO();
        vo.setId(slot.getId());
        vo.setResourceId(resourceId);
        vo.setResourceName(resource.getName());
        vo.setResourceType(resource.getType());
        vo.setStartTime(startTime);
        vo.setEndTime(endTime);
        vo.setCapacity(capacity);
        vo.setBookedCount(0);
        vo.setBasePrice(basePrice);
        vo.setStatus(0);
        return vo;
    }

    /** 我的全部场次,按开始时间倒序(教练侧隐藏的不展示) */
    public List<CoachSlotVO> listMine(Long coachId) {
        List<TimeSlot> slots = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                .eq(TimeSlot::getCoachId, coachId)
                .and(w -> w.eq(TimeSlot::getCoachHidden, 0).or().isNull(TimeSlot::getCoachHidden))
                .orderByDesc(TimeSlot::getStartTime));
        Map<Long, Resource> resourceMap = resourceMapper.selectList(null).stream()
                .collect(Collectors.toMap(Resource::getId, Function.identity()));
        return slots.stream().map(s -> {
            CoachSlotVO vo = new CoachSlotVO();
            vo.setId(s.getId());
            vo.setResourceId(s.getResourceId());
            Resource r = resourceMap.get(s.getResourceId());
            if (r != null) {
                vo.setResourceName(r.getName());
                vo.setResourceType(r.getType());
            }
            vo.setStartTime(s.getStartTime());
            vo.setEndTime(s.getEndTime());
            vo.setCapacity(s.getCapacity());
            vo.setBookedCount(s.getBookedCount());
            vo.setBasePrice(s.getBasePrice());
            vo.setStatus(s.getStatus());
            return vo;
        }).toList();
    }

    /**
     * 取消自己未来且无人预约的场次
     * 手动发布的场次直接删除(无定时再生的来源,删除后该时段可重新发布);
     * 模板生成的场次软取消(状态置2),否则会被次日凌晨的定时生成重建。
     * 有人预约的级联取消属于预约模块的停课流程,此处先限制
     */
    public void cancel(Long coachId, Long slotId) {
        TimeSlot slot = timeSlotMapper.selectById(slotId);
        if (slot == null || !slot.getCoachId().equals(coachId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        if (slot.getStatus() == 2) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该场次已取消");
        }
        if (!slot.getStartTime().isAfter(LocalDateTime.now())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "已开始的场次不能取消");
        }
        if (slot.getBookedCount() != null && slot.getBookedCount() > 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该场次已有会员预约,请通过停课流程处理");
        }
        if (slot.getTemplateId() == null) {
            timeSlotMapper.deleteById(slotId);
        } else {
            slot.setStatus(2);
            timeSlotMapper.updateById(slot);
        }
    }

    /** 教练隐藏自己已结束/已取消的场次(软删除,数据保留供统计) */
    public void hideSlot(Long coachId, Long slotId) {
        TimeSlot slot = timeSlotMapper.selectById(slotId);
        if (slot == null || !slot.getCoachId().equals(coachId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        if (slot.getStatus() == null || (slot.getStatus() != 2 && slot.getStatus() != 3)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "仅已结束或已取消的场次可删除");
        }
        timeSlotMapper.update(null, new LambdaUpdateWrapper<TimeSlot>()
                .set(TimeSlot::getCoachHidden, 1)
                .eq(TimeSlot::getId, slotId));
    }

    /** 一键隐藏教练名下全部已结束/已取消场次,返回隐藏条数 */
    public int clearEnded(Long coachId) {
        List<TimeSlot> ended = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                .eq(TimeSlot::getCoachId, coachId)
                .in(TimeSlot::getStatus, 2, 3)
                .and(w -> w.eq(TimeSlot::getCoachHidden, 0).or().isNull(TimeSlot::getCoachHidden)));
        for (TimeSlot slot : ended) {
            timeSlotMapper.update(null, new LambdaUpdateWrapper<TimeSlot>()
                    .set(TimeSlot::getCoachHidden, 1)
                    .eq(TimeSlot::getId, slot.getId()));
        }
        return ended.size();
    }

    private boolean hasOverlap(Long count) {
        return count != null && count > 0;
    }
}
