package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.entity.Resource;
import com.smartfit.entity.SlotTemplate;
import com.smartfit.entity.TimeSlot;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.SlotTemplateMapper;
import com.smartfit.mapper.TimeSlotMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 场次生成:课程类走周模板展开,场地类按营业时段每天切分
 * 幂等设计——先按(resource_id+start_time)预检跳过,唯一索引兜底并发,重复触发不产生重复数据
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SlotGenerateService {

    /** 每次生成未来N天(含当天) */
    public static final int GENERATE_DAYS = 7;

    /** 场地营业时段(工作日/周末不同,两小时一段) */
    private static final java.time.LocalTime WEEKDAY_OPEN = java.time.LocalTime.of(8, 0);
    private static final java.time.LocalTime WEEKDAY_CLOSE = java.time.LocalTime.of(22, 0);
    private static final java.time.LocalTime WEEKEND_OPEN = java.time.LocalTime.of(9, 0);
    private static final java.time.LocalTime WEEKEND_CLOSE = java.time.LocalTime.of(23, 0);
    private static final int SLOT_HOURS = 2;
    /** 场地无模板时的默认价格与容量 */
    private static final BigDecimal VENUE_DEFAULT_PRICE = new BigDecimal("30");
    private static final int VENUE_DEFAULT_CAPACITY = 4;

    private final SlotTemplateMapper slotTemplateMapper;
    private final TimeSlotMapper timeSlotMapper;
    private final ResourceMapper resourceMapper;

    /** 生成未来7天场次,返回本次新增条数 */
    public int generateNextWeek() {
        LocalDate today = LocalDate.now();
        return generateBetween(today, today.plusDays(GENERATE_DAYS - 1L));
    }

    /**
     * 生成[start, end]日期区间内的场次
     * 课程类(group/pt):按周模板的weekday匹配展开
     * 场地类(venue):每天按营业时段自动切分(工作日8-22/周末9-23,两小时一段)
     * 跳过过去时间;下架资源不生成;min_level从资源带入;已存在(资源+开始时间)跳过
     */
    public int generateBetween(LocalDate start, LocalDate end) {
        List<Resource> resources = resourceMapper.selectList(null);
        if (resources.isEmpty()) {
            return 0;
        }

        // 预取区间内已存在场次的键,避免逐条撞唯一索引
        Set<String> existing = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                        .ge(TimeSlot::getStartTime, start.atStartOfDay())
                        .lt(TimeSlot::getStartTime, end.plusDays(1).atStartOfDay()))
                .stream()
                .map(s -> slotKey(s.getResourceId(), s.getStartTime()))
                .collect(Collectors.toSet());

        Map<Long, List<SlotTemplate>> templatesByResource = slotTemplateMapper.selectList(null)
                .stream().collect(Collectors.groupingBy(SlotTemplate::getResourceId));

        LocalDateTime now = LocalDateTime.now();
        int created = 0;

        for (Resource resource : resources) {
            // 下架资源不生成
            if (resource.getStatus() == null || resource.getStatus() == 0) {
                continue;
            }
            if ("venue".equals(resource.getType())) {
                created += generateVenueSlots(resource, start, end, existing, now);
            } else {
                created += generateCourseSlots(resource,
                        templatesByResource.getOrDefault(resource.getId(), List.of()),
                        start, end, existing, now);
            }
        }
        log.info("场次生成完成 [{} ~ {}]: 新增 {} 条", start, end, created);
        return created;
    }

    /** 课程类(group/pt):按周模板展开 */
    private int generateCourseSlots(Resource resource, List<SlotTemplate> templates,
                                     LocalDate start, LocalDate end, Set<String> existing, LocalDateTime now) {
        int created = 0;
        for (SlotTemplate template : templates) {
            for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
                if (date.getDayOfWeek().getValue() != template.getWeekday()) {
                    continue;
                }
                LocalDateTime startTime = date.atTime(template.getStartTime());
                if (!startTime.isAfter(now)) {
                    continue;
                }
                String key = slotKey(resource.getId(), startTime);
                if (existing.contains(key)) {
                    continue;
                }
                LocalDateTime endTime = date.atTime(template.getEndTime());
                if (!endTime.isAfter(startTime)) {
                    endTime = endTime.plusDays(1);
                }
                created += insertSlot(resource, template.getCoachId(), template.getId(),
                        startTime, endTime, template.getCapacity(), template.getBasePrice(), existing);
            }
        }
        return created;
    }

    /** 场地类(venue):每天按营业时段切分(工作日8-22/周末9-23,两小时一段),价格容量从模板取(无则默认) */
    private int generateVenueSlots(Resource resource, LocalDate start, LocalDate end,
                                    Set<String> existing, LocalDateTime now) {
        // 从该场地的任意一条模板取价格/容量(模板在此作为配置载体,weekday字段被忽略)
        List<SlotTemplate> templates = slotTemplateMapper.selectList(
                new LambdaQueryWrapper<SlotTemplate>().eq(SlotTemplate::getResourceId, resource.getId()));
        BigDecimal price = VENUE_DEFAULT_PRICE;
        int capacity = VENUE_DEFAULT_CAPACITY;
        Long templateId = null;
        if (!templates.isEmpty()) {
            SlotTemplate t = templates.get(0);
            price = t.getBasePrice();
            capacity = t.getCapacity();
            templateId = t.getId();
        }

        int created = 0;
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            java.time.DayOfWeek dow = date.getDayOfWeek();
            boolean isWeekend = dow == java.time.DayOfWeek.SATURDAY || dow == java.time.DayOfWeek.SUNDAY;
            java.time.LocalTime open = isWeekend ? WEEKEND_OPEN : WEEKDAY_OPEN;
            java.time.LocalTime close = isWeekend ? WEEKEND_CLOSE : WEEKDAY_CLOSE;

            for (int h = open.getHour(); h + SLOT_HOURS <= close.getHour(); h += SLOT_HOURS) {
                java.time.LocalTime t = java.time.LocalTime.of(h, 0);
                LocalDateTime startTime = date.atTime(t);
                if (!startTime.isAfter(now)) {
                    continue;
                }
                LocalDateTime endTime = date.atTime(t.plusHours(SLOT_HOURS));
                created += insertSlot(resource, null, templateId, startTime, endTime, capacity, price, existing);
            }
        }
        return created;
    }

    /** 插入单条场次(幂等,唯一索引兜底) */
    private int insertSlot(Resource resource, Long coachId, Long templateId,
                            LocalDateTime startTime, LocalDateTime endTime,
                            Integer capacity, BigDecimal basePrice, Set<String> existing) {
        String key = slotKey(resource.getId(), startTime);
        if (existing.contains(key)) {
            return 0;
        }
        TimeSlot slot = new TimeSlot();
        slot.setResourceId(resource.getId());
        slot.setCoachId(coachId);
        slot.setTemplateId(templateId);
        slot.setStartTime(startTime);
        slot.setEndTime(endTime);
        slot.setCapacity(capacity);
        slot.setBookedCount(0);
        slot.setVersion(0);
        slot.setBasePrice(basePrice);
        slot.setMinLevel(resource.getMinLevel());
        slot.setStatus(0);
        try {
            timeSlotMapper.insert(slot);
            existing.add(key);
            return 1;
        } catch (DuplicateKeyException e) {
            // 预检与写入之间的并发窗口由唯一索引兜底,跳过即幂等
            return 0;
        }
    }

    private String slotKey(Long resourceId, LocalDateTime startTime) {
        return resourceId + "@" + startTime;
    }

    /** 过期场次置已结束:结束时间已过且仍为开放/满员的,置status=3 */
    public int markExpiredSlots() {
        return timeSlotMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<TimeSlot>()
                .set(TimeSlot::getStatus, 3)
                .in(TimeSlot::getStatus, 0, 1)
                .lt(TimeSlot::getEndTime, LocalDateTime.now()));
    }
}
