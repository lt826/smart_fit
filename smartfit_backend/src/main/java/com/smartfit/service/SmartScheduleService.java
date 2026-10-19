package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.entity.Coach;
import com.smartfit.entity.Notification;
import com.smartfit.entity.Resource;
import com.smartfit.entity.SlotInvite;
import com.smartfit.entity.SlotTemplate;
import com.smartfit.entity.TimeSlot;
import com.smartfit.entity.User;
import com.smartfit.mapper.CoachMapper;
import com.smartfit.mapper.NotificationMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.SlotInviteMapper;
import com.smartfit.mapper.SlotTemplateMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 智能排课:管理员一键为未来7天的团课生成排期草案并逐教练派单
 * 流程:生成草案(避开已有场次)→按专长/负载推荐教练→邀请通知→
 *      教练接受即上架/拒绝或超时自动顺延下一位→无人可派通知管理员
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SmartScheduleService {

    private final ResourceMapper resourceMapper;
    private final TimeSlotMapper timeSlotMapper;
    private final SlotTemplateMapper slotTemplateMapper;
    private final SlotInviteMapper slotInviteMapper;
    private final CoachMapper coachMapper;
    private final UserMapper userMapper;
    private final NotificationMapper notificationMapper;
    private final NotificationService notificationService;

    /** 生成天数 */
    private static final int DAYS = 7;
    /** 团课默认容量/价格(资源无模板时) */
    private static final int DEFAULT_CAPACITY = 20;
    private static final BigDecimal DEFAULT_PRICE = new BigDecimal("60.00");
    /** 每节时长(分钟) */
    private static final int DURATION_MIN = 45;
    /** 可排小时窗口 */
    private static final int HOUR_FROM = 10;
    private static final int HOUR_TO = 20;
    /** 邀请有效期与开课前保护期 */
    private static final int INVITE_TTL_HOURS = 12;
    private static final int BEFORE_START_PROTECT_HOURS = 2;
    /** 教练排课配额(含待响应/已接受邀请,防止高分教练通吃整周) */
    private static final int MAX_PER_DAY = 3;
    private static final int MAX_PER_WEEK = 16;
    /** 教练接受排课的并发锁(按教练粒度) */
    private final Map<Long, Object> ACCEPT_LOCKS = new java.util.concurrent.ConcurrentHashMap<>();
    private final org.springframework.transaction.PlatformTransactionManager txManager;

    private static final DateTimeFormatter DTf = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    /* ==================== 生成未来一周草案 ==================== */

    /**
     * 为所有开放中的团课生成未来7天排期草案并派单首位教练
     * 每门课每天至多1节;该资源当天已有场次或已有待响应/已接受草案则跳过
     */
    @Transactional
    public Map<String, Object> generateWeek() {
        List<Resource> groups = resourceMapper.selectList(new LambdaQueryWrapper<Resource>()
                .eq(Resource::getType, "group")
                .eq(Resource::getStatus, 1)
                .orderByAsc(Resource::getId));
        LocalDateTime now = LocalDateTime.now();
        int created = 0;
        int skippedDay = 0;
        int noCoach = 0;

        for (int ri = 0; ri < groups.size(); ri++) {
            Resource resource = groups.get(ri);
            BigDecimal price = templatePrice(resource);
            int capacity = templateCapacity(resource);
            for (int di = 0; di < DAYS; di++) {
                LocalDate date = now.toLocalDate().plusDays(di);
                // 当天该资源已有场次(模板生成/教练发布) → 跳过
                boolean hasSlot = timeSlotMapper.selectCount(new LambdaQueryWrapper<TimeSlot>()
                        .eq(TimeSlot::getResourceId, resource.getId())
                        .ge(TimeSlot::getStartTime, date.atStartOfDay())
                        .lt(TimeSlot::getStartTime, date.plusDays(1).atStartOfDay())
                        .ne(TimeSlot::getStatus, 2)) > 0;
                // 当天已有待响应/已接受草案 → 跳过(幂等,重复点击不重复派单)
                boolean hasDraft = slotInviteMapper.selectCount(new LambdaQueryWrapper<SlotInvite>()
                        .eq(SlotInvite::getResourceId, resource.getId())
                        .apply("DATE(start_time) = {0}", date)
                        .in(SlotInvite::getStatus, "PENDING", "ACCEPTED")) > 0;
                if (hasSlot || hasDraft) {
                    skippedDay++;
                    continue;
                }
                // 时刻:窗口内确定性轮转铺开,避免所有课挤同一小时;今天须留2小时响应期
                int hour = HOUR_FROM + ((ri * 3 + di * 2) % (HOUR_TO - HOUR_FROM + 1));
                LocalDateTime start = date.atTime(LocalTime.of(hour, 0));
                if (!start.isAfter(now.plusHours(BEFORE_START_PROTECT_HOURS))) {
                    continue;
                }
                LocalDateTime end = start.plusMinutes(DURATION_MIN);
                Long coachId = recommendCoach(resource, start, end, draftExcluded(resource.getId(), start));
                if (coachId == null) {
                    noCoach++;
                    continue;
                }
                createInvite(resource, coachId, start, end, capacity, price, 1);
                created++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("drafts", created);
        out.put("skippedExisting", skippedDay);
        out.put("noCoach", noCoach);
        log.info("[智能排课] 生成草案{}个,跳过{}天次,无教练可用{}个", created, skippedDay, noCoach);
        return out;
    }

    /* ==================== 教练端:邀请列表与响应 ==================== */

    /** 教练的待响应邀请(含课程名,按开课时间升序) */
    public List<Map<String, Object>> myInvites(Long coachId) {
        List<SlotInvite> invites = slotInviteMapper.selectList(new LambdaQueryWrapper<SlotInvite>()
                .eq(SlotInvite::getCoachId, coachId)
                .eq(SlotInvite::getStatus, "PENDING")
                .gt(SlotInvite::getExpireAt, LocalDateTime.now())
                .orderByAsc(SlotInvite::getStartTime));
        List<Map<String, Object>> out = new ArrayList<>();
        for (SlotInvite inv : invites) {
            Resource r = resourceMapper.selectById(inv.getResourceId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", inv.getId());
            row.put("resourceId", inv.getResourceId());
            row.put("resourceName", r != null ? r.getName() : "未知课程");
            row.put("startTime", inv.getStartTime());
            row.put("endTime", inv.getEndTime());
            row.put("capacity", inv.getCapacity());
            row.put("basePrice", inv.getBasePrice());
            row.put("seq", inv.getSeq());
            row.put("expireAt", inv.getExpireAt());
            out.add(row);
        }
        return out;
    }

    /** 教练接受:场次立即上架(沿用教练排班即时上架规则),邀请置ACCEPTED,通知管理员
     * 按教练加锁串行化"冲突检查+插入+提交",消除同教练并发双接受的时间重叠竞态 */
    public void accept(Long coachId, Long inviteId) {
        Object lock = ACCEPT_LOCKS.computeIfAbsent(coachId, k -> new Object());
        synchronized (lock) {
            new TransactionTemplate(txManager).executeWithoutResult(status -> doAccept(coachId, inviteId));
        }
    }

    private void doAccept(Long coachId, Long inviteId) {
        SlotInvite invite = requireOwnPending(coachId, inviteId);
        // 资源仍在开放中
        Resource resource = resourceMapper.selectById(invite.getResourceId());
        if (resource == null || resource.getStatus() == null || resource.getStatus() != 1) {
            cancelInvite(invite, "课程已停用");
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该课程已停用,邀请已失效");
        }
        // 同资源同开始时间已有场次(模板/教练抢先) → 邀请取消
        Long exist = timeSlotMapper.selectCount(new LambdaQueryWrapper<TimeSlot>()
                .eq(TimeSlot::getResourceId, invite.getResourceId())
                .eq(TimeSlot::getStartTime, invite.getStartTime())
                .ne(TimeSlot::getStatus, 2));
        if (exist != null && exist > 0) {
            cancelInvite(invite, "该时段已被占用");
            throw new BusinessException(ErrorCode.PARAM_ERROR, "手慢了,该时段已被占用");
        }
        // 教练时间冲突:接受时情况可能已变(推荐后隔了数小时),重查本人生效场次与已接受邀请
        // 与该时段重叠 → 本邀请按拒绝处理并自动顺延下一位教练
        Long overlap = timeSlotMapper.selectCount(new LambdaQueryWrapper<TimeSlot>()
                .eq(TimeSlot::getCoachId, coachId)
                .ne(TimeSlot::getStatus, 2)
                .lt(TimeSlot::getStartTime, invite.getEndTime())
                .gt(TimeSlot::getEndTime, invite.getStartTime()));
        Long overlapInvite = slotInviteMapper.selectCount(new LambdaQueryWrapper<SlotInvite>()
                .eq(SlotInvite::getCoachId, coachId)
                .eq(SlotInvite::getStatus, "ACCEPTED")
                .lt(SlotInvite::getStartTime, invite.getEndTime())
                .gt(SlotInvite::getEndTime, invite.getStartTime()));
        if ((overlap != null && overlap > 0) || (overlapInvite != null && overlapInvite > 0)) {
            respond(invite, "REJECTED");
            forward(invite);
            throw new BusinessException(ErrorCode.PARAM_ERROR, "您该时段已有课程安排，这份邀请已顺延给其他教练");
        }
        TimeSlot slot = new TimeSlot();
        slot.setResourceId(invite.getResourceId());
        slot.setCoachId(coachId);
        slot.setTemplateId(null);
        slot.setStartTime(invite.getStartTime());
        slot.setEndTime(invite.getEndTime());
        slot.setCapacity(invite.getCapacity());
        slot.setBookedCount(0);
        slot.setVersion(0);
        slot.setBasePrice(invite.getBasePrice());
        slot.setMinLevel(resource.getMinLevel());
        slot.setStatus(0);
        timeSlotMapper.insert(slot);

        respond(invite, "ACCEPTED");
        notifyUser(coachId, "SYSTEM", "排课已确认",
                "您已接受《" + resource.getName() + "》" + invite.getStartTime().format(DTf) + " 的排课，场次已上架可约。",
                "INVITE", invite.getId());
        notifyAdmin("教练 " + coachName(coachId) + " 已接受《" + resource.getName() + "》"
                + invite.getStartTime().format(DTf) + " 的排课邀约。");
    }

    /** 教练拒绝:顺延给下一位匹配教练,无人可派则通知管理员 */
    @Transactional
    public void reject(Long coachId, Long inviteId) {
        SlotInvite invite = requireOwnPending(coachId, inviteId);
        respond(invite, "REJECTED");
        forward(invite);
    }

    /* ==================== 超时顺延(定时任务) ==================== */

    /** 到期未响应的邀请视为拒绝,自动顺延;返回处理条数
     * 开课保护期检查统一收口在forward():过期的已开课草案不再派下一手,
     * 否则新邀请expire_at仍在过去,定时任务每5分钟再顺延,形成"僵尸邀请永动机" */
    @Transactional
    public int expirePending() {
        List<SlotInvite> expired = slotInviteMapper.selectList(new LambdaQueryWrapper<SlotInvite>()
                .eq(SlotInvite::getStatus, "PENDING")
                .lt(SlotInvite::getExpireAt, LocalDateTime.now()));
        for (SlotInvite invite : expired) {
            respond(invite, "EXPIRED");
            forward(invite);
        }
        return expired.size();
    }

    /* ==================== 内部:推荐与派单 ==================== */

    /**
     * 推荐教练:专长匹配优先,其次当日负载少、评分高、id稳定
     * 过滤:该时段已有场次冲突/已接受或待响应邀请冲突/已被该草案排除
     */
    Long recommendCoach(Resource resource, LocalDateTime start, LocalDateTime end, Set<Long> excluded) {
        List<Coach> coaches = coachMapper.selectList(null);
        // 整周负载窗口:从现在起未来7天(排课生成的目标区间)
        LocalDateTime winStart = LocalDateTime.now().withNano(0);
        LocalDateTime winEnd = winStart.plusDays(DAYS);
        // 周负载=生效场次+待响应邀请(已接受邀约已生成场次,只算一次防重复计数)
        List<TimeSlot> weekSlots = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                .ne(TimeSlot::getStatus, 2)
                .ge(TimeSlot::getStartTime, winStart)
                .lt(TimeSlot::getStartTime, winEnd));
        List<SlotInvite> weekInvites = slotInviteMapper.selectList(new LambdaQueryWrapper<SlotInvite>()
                .eq(SlotInvite::getStatus, "PENDING")
                .ge(SlotInvite::getStartTime, winStart)
                .lt(SlotInvite::getStartTime, winEnd));
        Map<Long, Long> workload = new LinkedHashMap<>();
        Map<Long, Map<LocalDate, Long>> dayLoad = new HashMap<>();
        for (TimeSlot s : weekSlots) {
            if (s.getCoachId() == null) {
                continue;
            }
            workload.merge(s.getCoachId(), 1L, Long::sum);
            dayLoad.computeIfAbsent(s.getCoachId(), k -> new HashMap<>())
                    .merge(s.getStartTime().toLocalDate(), 1L, Long::sum);
        }
        for (SlotInvite i : weekInvites) {
            workload.merge(i.getCoachId(), 1L, Long::sum);
            dayLoad.computeIfAbsent(i.getCoachId(), k -> new HashMap<>())
                    .merge(i.getStartTime().toLocalDate(), 1L, Long::sum);
        }
        List<Coach> qualified = new ArrayList<>();
        for (Coach c : coaches) {
            if (excluded.contains(c.getUserId())) {
                continue;
            }
            // 周配额:整周已排(含在途邀约)达上限,本周不再派单
            if (workload.getOrDefault(c.getUserId(), 0L) >= MAX_PER_WEEK) {
                continue;
            }
            // 日配额:目标日期已排满,不再入围
            if (dayLoad.getOrDefault(c.getUserId(), Map.of())
                    .getOrDefault(start.toLocalDate(), 0L) >= MAX_PER_DAY) {
                continue;
            }
            // 时间冲突:已有生效场次重叠
            Long conflict = timeSlotMapper.selectCount(new LambdaQueryWrapper<TimeSlot>()
                    .eq(TimeSlot::getCoachId, c.getUserId())
                    .ne(TimeSlot::getStatus, 2)
                    .lt(TimeSlot::getStartTime, end)
                    .gt(TimeSlot::getEndTime, start));
            if (conflict != null && conflict > 0) {
                continue;
            }
            // 邀请占用:已接受/待响应的其它邀请重叠
            Long busy = slotInviteMapper.selectCount(new LambdaQueryWrapper<SlotInvite>()
                    .eq(SlotInvite::getCoachId, c.getUserId())
                    .in(SlotInvite::getStatus, "PENDING", "ACCEPTED")
                    .lt(SlotInvite::getStartTime, end)
                    .gt(SlotInvite::getEndTime, start));
            if (busy != null && busy > 0) {
                continue;
            }
            qualified.add(c);
        }
        if (qualified.isEmpty()) {
            return null;
        }
        String text = (resource.getName() + " " + (resource.getDescription() == null ? "" : resource.getDescription()));
        qualified.sort(Comparator
                .comparing((Coach c) -> specialtyMatch(c.getSpecialty(), text)).reversed()
                .thenComparing(c -> workload.getOrDefault(c.getUserId(), 0L))
                .thenComparing(c -> c.getAvgScore() == null ? BigDecimal.ZERO : c.getAvgScore(),
                        Comparator.reverseOrder())
                .thenComparing(Coach::getUserId));
        return qualified.get(0).getUserId();
    }

    /** 专长匹配打分:专长分词(token)出现在课程名/介绍里记1分(不含则0) */
    int specialtyMatch(String specialty, String courseText) {
        if (specialty == null || specialty.isBlank() || courseText == null) {
            return 0;
        }
        int score = 0;
        for (String token : specialty.split("[/,、\\s]+")) {
            if (token.length() >= 2 && courseText.contains(token)) {
                score++;
            }
        }
        return score;
    }

    /** 草案已排除的教练:该(resource,start)上已拒绝/过期的人,不再重复骚扰 */
    Set<Long> draftExcluded(Long resourceId, LocalDateTime start) {
        Set<Long> out = new HashSet<>();
        slotInviteMapper.selectList(new LambdaQueryWrapper<SlotInvite>()
                        .eq(SlotInvite::getResourceId, resourceId)
                        .eq(SlotInvite::getStartTime, start)
                        .in(SlotInvite::getStatus, "REJECTED", "EXPIRED"))
                .forEach(i -> out.add(i.getCoachId()));
        return out;
    }

    /** 顺延:推荐下一位教练继续邀请;无人可派→通知管理员人工安排 */
    private void forward(SlotInvite invite) {
        // 开课保护期已过不再派单(拒绝/超时统一收口):临近开课无人接,场次留给管理员人工处理
        if (!invite.getStartTime().isAfter(LocalDateTime.now().plusHours(BEFORE_START_PROTECT_HOURS))) {
            return;
        }
        Resource resource = resourceMapper.selectById(invite.getResourceId());
        String courseName = resource != null ? resource.getName() : "课程";
        Set<Long> excluded = draftExcluded(invite.getResourceId(), invite.getStartTime());
        Long next = recommendCoach(resource, invite.getStartTime(), invite.getEndTime(), excluded);
        if (next == null) {
            notifyAdmin("《" + courseName + "》" + invite.getStartTime().format(DTf)
                    + " 的排课邀约已被" + invite.getSeq() + "位教练拒绝且无其他可用教练，请人工安排。");
            return;
        }
        createInvite(resource, next, invite.getStartTime(), invite.getEndTime(),
                invite.getCapacity(), invite.getBasePrice(), invite.getSeq() + 1);
        notifyUser(next, "SYSTEM", "排课邀请",
                "系统推荐您执教《" + courseName + "》" + invite.getStartTime().format(DTf) + "-"
                        + invite.getEndTime().toLocalTime() + "（第" + (invite.getSeq() + 1) + "顺位），请到「排课邀请」接受或拒绝。",
                "INVITE", null);
    }

    private SlotInvite createInvite(Resource resource, Long coachId, LocalDateTime start, LocalDateTime end,
                                    int capacity, BigDecimal price, int seq) {
        LocalDateTime now = LocalDateTime.now();
        SlotInvite inv = new SlotInvite();
        inv.setResourceId(resource.getId());
        inv.setCoachId(coachId);
        inv.setStartTime(start);
        inv.setEndTime(end);
        inv.setCapacity(capacity);
        inv.setBasePrice(price);
        inv.setSeq(seq);
        inv.setStatus("PENDING");
        inv.setExpireAt(expireAt(now, start));
        slotInviteMapper.insert(inv);
        notifyUser(coachId, "SYSTEM", "排课邀请",
                "系统推荐您执教《" + resource.getName() + "》" + start.format(DTf) + "-"
                        + end.toLocalTime() + "，请在「排课邀请」中接受或拒绝（"
                        + Duration.between(now, inv.getExpireAt()).toHours() + "小时内有效）。",
                "INVITE", inv.getId());
        return inv;
    }

    /** 邀请截止:now+12h 与 开课前2h 取早,且不早于now+5分钟 */
    LocalDateTime expireAt(LocalDateTime now, LocalDateTime start) {
        LocalDateTime byTtl = now.plusHours(INVITE_TTL_HOURS);
        LocalDateTime byStart = start.minusHours(BEFORE_START_PROTECT_HOURS);
        LocalDateTime at = byTtl.isBefore(byStart) ? byTtl : byStart;
        LocalDateTime floor = now.plusMinutes(5);
        return at.isBefore(floor) ? floor : at;
    }

    private SlotInvite requireOwnPending(Long coachId, Long inviteId) {
        SlotInvite invite = slotInviteMapper.selectById(inviteId);
        if (invite == null || !invite.getCoachId().equals(coachId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "邀请不存在");
        }
        if (!"PENDING".equals(invite.getStatus())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该邀请已处理过");
        }
        if (invite.getExpireAt().isBefore(LocalDateTime.now())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该邀请已过期,系统已顺延给其他教练");
        }
        return invite;
    }

    private void respond(SlotInvite invite, String status) {
        invite.setStatus(status);
        slotInviteMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SlotInvite>()
                .set(SlotInvite::getStatus, status)
                .set(SlotInvite::getRespondedAt, LocalDateTime.now())
                .eq(SlotInvite::getId, invite.getId()));
    }

    private void cancelInvite(SlotInvite invite, String reason) {
        slotInviteMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SlotInvite>()
                .set(SlotInvite::getStatus, "CANCELLED")
                .set(SlotInvite::getRespondedAt, LocalDateTime.now())
                .eq(SlotInvite::getId, invite.getId()));
        log.info("[智能排课] 邀请{}取消: {}", invite.getId(), reason);
    }

    private BigDecimal templatePrice(Resource resource) {
        SlotTemplate t = firstTemplate(resource.getId());
        return t != null && t.getBasePrice() != null ? t.getBasePrice() : DEFAULT_PRICE;
    }

    private int templateCapacity(Resource resource) {
        SlotTemplate t = firstTemplate(resource.getId());
        return t != null && t.getCapacity() != null ? t.getCapacity() : DEFAULT_CAPACITY;
    }

    private SlotTemplate firstTemplate(Long resourceId) {
        List<SlotTemplate> list = slotTemplateMapper.selectList(new LambdaQueryWrapper<SlotTemplate>()
                .eq(SlotTemplate::getResourceId, resourceId));
        return list.isEmpty() ? null : list.get(0);
    }

    private String coachName(Long coachId) {
        User u = userMapper.selectById(coachId);
        return u != null ? u.getNickname() : ("教练#" + coachId);
    }

    private void notifyUser(Long userId, String type, String title, String content, String relatedType, Long relatedId) {
        notificationService.notify(userId, type, title, content, relatedType, relatedId);
    }

    private void notifyAdmin(String content) {
        User admin = userMapper.selectList(new LambdaQueryWrapper<User>()
                        .eq(User::getRole, "admin").last("LIMIT 1"))
                .stream().findFirst().orElse(null);
        if (admin != null) {
            notifyUser(admin.getId(), "SYSTEM", "智能排课通知", content, "INVITE", null);
        }
    }
}
