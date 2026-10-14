package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.entity.TimeSlot;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.vo.TimeSlotVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 场次查询
 */
@Service
@RequiredArgsConstructor
public class SlotService {

    private final TimeSlotMapper timeSlotMapper;
    private final com.smartfit.mapper.ResourceMapper resourceMapper;
    private final com.smartfit.mapper.UserMapper userMapper;

    /** 按资源+日期区间查询场次(默认近7天),按开始时间升序 */
    public List<TimeSlotVO> listByResource(Long resourceId, LocalDate startDate, LocalDate endDate) {
        LocalDateTime start = startDate.atStartOfDay();
        LocalDateTime end = endDate.plusDays(1).atStartOfDay();
        List<TimeSlot> slots = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                .eq(TimeSlot::getResourceId, resourceId)
                .ge(TimeSlot::getStartTime, start)
                .lt(TimeSlot::getStartTime, end)
                .orderByAsc(TimeSlot::getStartTime));
        return slots.stream().map(this::toVO).toList();
    }

    /** 未来7天全部团课场次(跨资源,课程与场地页"本周团课一览"用) */
    public List<Map<String, Object>> weekGroupSlots() {
        LocalDateTime dayStart = LocalDate.now().atStartOfDay();
        LocalDateTime end = dayStart.plusDays(7);
        List<TimeSlot> slots = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                .ge(TimeSlot::getStartTime, dayStart)
                .lt(TimeSlot::getStartTime, end)
                .ne(TimeSlot::getStatus, 2)
                .orderByAsc(TimeSlot::getStartTime));
        var resources = new java.util.HashMap<Long, com.smartfit.entity.Resource>();
        resourceMapper.selectList(new LambdaQueryWrapper<com.smartfit.entity.Resource>()
                        .eq(com.smartfit.entity.Resource::getType, "group"))
                .forEach(r -> resources.put(r.getId(), r));
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (TimeSlot s : slots) {
            var r = resources.get(s.getResourceId());
            if (r == null || r.getStatus() == null || r.getStatus() != 1) {
                continue;
            }
            Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("slotId", s.getId());
            row.put("resourceId", r.getId());
            row.put("resourceName", r.getName());
            row.put("date", s.getStartTime().toLocalDate().toString());
            row.put("startTime", s.getStartTime());
            row.put("endTime", s.getEndTime());
            row.put("remaining", Math.max(0, s.getCapacity() - s.getBookedCount()));
            row.put("capacity", s.getCapacity());
            row.put("basePrice", s.getBasePrice());
            if (s.getCoachId() != null) {
                var u = userMapper.selectById(s.getCoachId());
                row.put("coachName", u != null ? u.getNickname() : null);
            }
            out.add(row);
        }
        return out;
    }

    private TimeSlotVO toVO(TimeSlot s) {
        TimeSlotVO vo = new TimeSlotVO();
        vo.setId(s.getId());
        vo.setResourceId(s.getResourceId());
        vo.setCoachId(s.getCoachId());
        vo.setStartTime(s.getStartTime());
        vo.setEndTime(s.getEndTime());
        vo.setCapacity(s.getCapacity());
        vo.setBookedCount(s.getBookedCount());
        vo.setRemaining(Math.max(0, s.getCapacity() - s.getBookedCount()));
        vo.setBasePrice(s.getBasePrice());
        vo.setMinLevel(s.getMinLevel());
        vo.setStatus(s.getStatus());
        return vo;
    }
}
