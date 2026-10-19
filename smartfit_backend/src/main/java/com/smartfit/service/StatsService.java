package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.entity.Booking;
import com.smartfit.entity.Coach;
import com.smartfit.entity.Member;
import com.smartfit.entity.Resource;
import com.smartfit.entity.Review;
import com.smartfit.entity.TimeSlot;
import com.smartfit.entity.Transaction;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.CoachMapper;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.ReviewMapper;
import com.smartfit.mapper.TimeSlotMapper;
import com.smartfit.mapper.TransactionMapper;
import com.smartfit.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 运营统计:管理端看板与工作台的真实数据源
 */
@Service
@RequiredArgsConstructor
public class StatsService {

    private final BookingMapper bookingMapper;
    private final TimeSlotMapper timeSlotMapper;
    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;
    private final UserMapper userMapper;
    private final ReviewMapper reviewMapper;
    private final TransactionMapper transactionMapper;
    private final com.smartfit.mapper.ResourceMapper resourceMapper;
    private final com.smartfit.mapper.KbDocumentMapper kbDocumentMapper;

    /** 用户角色(路由个人统计用) */
    public String userRole(Long userId) {
        var u = userMapper.selectById(userId);
        return u != null ? u.getRole() : "member";
    }

    private static final DateTimeFormatter KEY_FMT = DateTimeFormatter.ofPattern("M/d");

    /** 管理端看板:核心指标 */
    public Map<String, Object> overview() {
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        LocalDateTime todayEnd = LocalDate.now().plusDays(1).atStartOfDay();
        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();

        long todayBookings = bookingMapper.selectCount(new LambdaQueryWrapper<Booking>()
                .ge(Booking::getCreatedAt, todayStart).lt(Booking::getCreatedAt, todayEnd));
        long totalMembers = memberMapper.selectCount(null);
        long totalCoaches = coachMapper.selectCount(null);

        // 核销率 = 已完成 / (已完成+爽约)
        long completed = bookingMapper.selectCount(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStatus, "COMPLETED"));
        long noshow = bookingMapper.selectCount(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStatus, "NOSHOW"));
        double checkinRate = (completed + noshow) == 0 ? 0
                : Math.round(completed * 1000.0 / (completed + noshow)) / 10.0;

        // 本月营收 = 本月成功交易中 RECHARGE+DEDUCT 之和(消费视角)
        List<Transaction> monthTx = transactionMapper.selectList(new LambdaQueryWrapper<Transaction>()
                .ge(Transaction::getCreatedAt, monthStart)
                .eq(Transaction::getStatus, 1)
                .in(Transaction::getType, "RECHARGE", "DEDUCT"));
        BigDecimal monthRevenue = monthTx.stream()
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("todayBookings", todayBookings);
        out.put("totalMembers", totalMembers);
        out.put("totalCoaches", totalCoaches);
        out.put("monthRevenue", monthRevenue);
        out.put("checkinRate", checkinRate);
        out.put("noshowRate", Math.round(noshow * 1000.0 / Math.max(1, completed + noshow)) / 10.0);
        out.put("totalBookings", bookingMapper.selectCount(null));
        return out;
    }

    /** 近N天预约量趋势(按创建日) */
    public List<Map<String, Object>> bookingTrend(int days) {
        LocalDateTime start = LocalDate.now().minusDays(days - 1).atStartOfDay();
        List<Booking> bookings = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .ge(Booking::getCreatedAt, start));
        Map<String, long[]> byDay = new LinkedHashMap<>();
        for (int i = days - 1; i >= 0; i--) {
            byDay.put(LocalDate.now().minusDays(i).format(KEY_FMT), new long[2]);
        }
        for (Booking b : bookings) {
            String key = b.getCreatedAt().toLocalDate().format(KEY_FMT);
            long[] arr = byDay.get(key);
            if (arr != null) {
                arr[0]++;
                if ("COMPLETED".equals(b.getStatus())) arr[1]++;
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        byDay.forEach((k, v) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", k);
            row.put("bookings", v[0]);
            row.put("completed", v[1]);
            out.add(row);
        });
        return out;
    }

    /** 场馆利用率:未来7天场次的 booked/capacity */
    public double utilization() {
        List<TimeSlot> slots = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                .ge(TimeSlot::getStartTime, LocalDate.now().atStartOfDay())
                .le(TimeSlot::getStartTime, LocalDate.now().plusDays(7).atStartOfDay()));
        if (slots.isEmpty()) return 0;
        int cap = slots.stream().mapToInt(TimeSlot::getCapacity).sum();
        int booked = slots.stream().mapToInt(s -> s.getBookedCount() == null ? 0 : s.getBookedCount()).sum();
        return Math.round(booked * 1000.0 / cap) / 10.0;
    }

    /** 时段热度:历史+未来场次按小时段统计预约数 */
    public List<Map<String, Object>> hourlyHeat() {
        List<TimeSlot> slots = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                .ge(TimeSlot::getStartTime, LocalDate.now().minusDays(30).atStartOfDay()));
        // 两小时一档: 8-10,10-12,...,20-22
        Map<Integer, Integer> heat = new LinkedHashMap<>();
        for (int h = 8; h < 22; h += 2) {
            heat.put(h, 0);
        }
        for (TimeSlot s : slots) {
            int hour = s.getStartTime().getHour();
            int bucket = Math.min(20, Math.max(8, hour / 2 * 2));
            heat.merge(bucket, s.getBookedCount() == null ? 0 : s.getBookedCount(), Integer::sum);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        heat.forEach((h, v) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("range", String.format("%02d-%02d", h, h + 2));
            row.put("count", v);
            out.add(row);
        });
        return out;
    }

    /**
     * 落地页真实数据(免登录):计数指标/时段热度/场地/热门课程封面/最新动态
     */
    public Map<String, Object> landingData() {
        LocalDateTime now = LocalDateTime.now();
        Map<String, Object> m = new LinkedHashMap<>();
        // 计数
        m.put("coachCount", coachMapper.selectCount(null));
        m.put("memberCount", memberMapper.selectCount(null));
        var resources = resourceMapper.selectList(new LambdaQueryWrapper<Resource>()
                .eq(Resource::getStatus, 1));
        m.put("courseCount", resources.stream().filter(r -> !"venue".equals(r.getType())).count());
        m.put("totalBookings", bookingMapper.selectCount(null));
        m.put("todayBookings", bookingMapper.selectCount(new LambdaQueryWrapper<Booking>()
                .ge(Booking::getCreatedAt, now.toLocalDate().atStartOfDay())));
        // 好评率:4星及以上占比(总10分制按星级存1-5)
        var reviews = reviewMapper.selectList(null);
        long good = reviews.stream().filter(r -> r.getScore() != null && r.getScore() >= 4).count();
        m.put("reviewCount", reviews.size());
        m.put("goodRate", reviews.isEmpty() ? 0
                : Math.round(good * 1000.0 / reviews.size()) / 10.0);
        // 教练平均分(10分制)
        var coaches = coachMapper.selectList(null);
        m.put("coachAvgScore", coaches.isEmpty() ? 0
                : Math.round(coaches.stream().filter(c -> c.getAvgScore() != null)
                        .mapToDouble(c -> c.getAvgScore().doubleValue()).average().orElse(0) * 10) / 10.0);
        // 场馆设施(真实场地资源)
        m.put("venues", resources.stream().filter(r -> "venue".equals(r.getType()))
                .map(Resource::getName).toList());
        // 时段热度
        m.put("hourlyHeat", hourlyHeat());
        // 热门课程封面(按历史预约量取6)
        Map<Long, Long> bookingCount = new HashMap<>();
        bookingMapper.selectList(null).forEach(b ->
                bookingCount.merge(b.getSlotId(), 1L, Long::sum));
        Map<Long, Long> resourceBooked = new HashMap<>();
        timeSlotMapper.selectList(null).forEach(s -> {
            Long bc = bookingCount.get(s.getId());
            if (bc != null) {
                resourceBooked.merge(s.getResourceId(), bc, Long::sum);
            }
        });
        List<Map<String, Object>> hot = new ArrayList<>();
        resources.stream()
                .filter(r -> !"venue".equals(r.getType()) && r.getImageUrl() != null)
                .sorted((a, b) -> Long.compare(
                        resourceBooked.getOrDefault(b.getId(), 0L),
                        resourceBooked.getOrDefault(a.getId(), 0L)))
                .limit(6)
                .forEach(r -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("name", r.getName());
                    row.put("type", r.getType());
                    row.put("image", r.getImageUrl());
                    row.put("booked", resourceBooked.getOrDefault(r.getId(), 0L));
                    hot.add(row);
                });
        m.put("hotCourses", hot);
        // 最新动态(真实事件:预约/核销/评价)
        List<Map<String, Object>> events = new ArrayList<>();
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("MM-dd HH:mm");
        bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                        .in(Booking::getStatus, "CONFIRMED", "COMPLETED")
                        .orderByDesc(Booking::getCreatedAt).last("limit 6"))
                .forEach(b -> {
                    TimeSlot slot = timeSlotMapper.selectById(b.getSlotId());
                    Resource r = slot != null ? resourceMapper.selectById(slot.getResourceId()) : null;
                    String name = r != null ? r.getName() : "课程";
                    Map<String, Object> e = new LinkedHashMap<>();
                    boolean done = "COMPLETED".equals(b.getStatus());
                    e.put("tag", done ? "核销" : "预约");
                    e.put("type", done ? "t-success" : "t-primary");
                    e.put("text", "会员完成了『" + name + "』的"
                            + (done ? "到店核销" : "课程预约"));
                    e.put("time", b.getCreatedAt() != null ? b.getCreatedAt().format(dtf) : "");
                    events.add(e);
                });
        var latestReviews = reviewMapper.selectList(new LambdaQueryWrapper<Review>()
                .isNotNull(Review::getContent).orderByDesc(Review::getCreatedAt).last("limit 3"));
        for (Review rv : latestReviews) {
            TimeSlot slot = timeSlotMapper.selectById(
                    bookingMapper.selectById(rv.getBookingId()) != null
                            ? bookingMapper.selectById(rv.getBookingId()).getSlotId() : 0L);
            Resource r = slot != null ? resourceMapper.selectById(slot.getResourceId()) : null;
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("tag", "评价");
            e.put("type", "t-warning");
            e.put("text", "『" + (r != null ? r.getName() : "课程") + "』获得 " + rv.getScore() + " 星评价");
            e.put("time", rv.getCreatedAt() != null ? rv.getCreatedAt().format(dtf) : "");
            events.add(e);
        }
        events.sort((a, b) -> String.valueOf(b.get("time")).compareTo(String.valueOf(a.get("time"))));
        m.put("events", events.stream().limit(8).toList());
        return m;
    }

    /** 教练榜:评分+带课场次(核销单数) */
    /** RAG实时运营快照:管理员问答用,现查数据库保证数字实时 */
    public Map<String, Object> ragSnapshot() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime dayStart = LocalDate.now().atStartOfDay();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("用户总数(全部角色)", userMapper.selectCount(null));
        m.put("会员数(不含教练/管理员)", memberMapper.selectCount(null));
        m.put("VIP会员数(未到期)", memberMapper.selectCount(new LambdaQueryWrapper<Member>()
                .eq(Member::getLevel, 1).gt(Member::getVipExpireTime, now)));
        m.put("教练数", coachMapper.selectCount(null));
        var resources = resourceMapper.selectList(null);
        m.put("资源总数", resources.size());
        m.put("团课数", resources.stream().filter(r -> "group".equals(r.getType())).count());
        m.put("私教课数", resources.stream().filter(r -> "pt".equals(r.getType())).count());
        m.put("场地数", resources.stream().filter(r -> "venue".equals(r.getType())).count());
        m.put("今日场次数", timeSlotMapper.selectCount(new LambdaQueryWrapper<TimeSlot>()
                .ge(TimeSlot::getStartTime, dayStart)
                .lt(TimeSlot::getStartTime, dayStart.plusDays(1))
                .ne(TimeSlot::getStatus, 2)));
        m.put("未来7天场次数", timeSlotMapper.selectCount(new LambdaQueryWrapper<TimeSlot>()
                .ge(TimeSlot::getStartTime, now)
                .lt(TimeSlot::getStartTime, dayStart.plusDays(8))
                .ne(TimeSlot::getStatus, 2)));
        m.put("生效预约单数", bookingMapper.selectCount(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getActiveFlag, 1)));
        m.put("今日新增预约", bookingMapper.selectCount(new LambdaQueryWrapper<Booking>()
                .ge(Booking::getCreatedAt, dayStart)));
        m.put("累计完成核销", bookingMapper.selectCount(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStatus, "COMPLETED")));
        m.put("累计爽约", bookingMapper.selectCount(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStatus, "NOSHOW")));
        m.put("知识库文档数", kbDocumentMapper.selectCount(null));
        m.put("数据截至", now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
        return m;
    }

    /** 今日场次速览:全部资源的今日未取消场次,按开始时间升序(工作台共用) */
    public List<Map<String, Object>> todaySessions(int limit) {
        LocalDateTime dayStart = LocalDate.now().atStartOfDay();
        LocalDateTime dayEnd = dayStart.plusDays(1);
        List<TimeSlot> slots = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                .ge(TimeSlot::getStartTime, dayStart)
                .lt(TimeSlot::getStartTime, dayEnd)
                .ne(TimeSlot::getStatus, 2)
                .orderByAsc(TimeSlot::getStartTime));
        var resources = resourceMapper.selectList(null).stream()
                .collect(java.util.stream.Collectors.toMap(com.smartfit.entity.Resource::getId, r -> r));
        List<Map<String, Object>> out = new ArrayList<>();
        for (TimeSlot s : slots) {
            var r = resources.get(s.getResourceId());
            if (r == null || r.getStatus() == null || r.getStatus() != 1) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("slotId", s.getId());
            row.put("resourceName", r.getName());
            row.put("resourceType", r.getType());
            row.put("startTime", s.getStartTime());
            row.put("endTime", s.getEndTime());
            row.put("bookedCount", s.getBookedCount());
            row.put("capacity", s.getCapacity());
            if (s.getCoachId() != null) {
                var u = userMapper.selectById(s.getCoachId());
                row.put("coachName", u != null ? u.getNickname() : null);
            }
            row.put("ended", s.getEndTime().isBefore(LocalDateTime.now()));
            out.add(row);
        }
        // 未结束的排前面(按开始时间),已结束垫底,再截断
        out.sort((a, b) -> Boolean.compare((boolean) a.get("ended"), (boolean) b.get("ended")));
        return out.size() > limit ? out.subList(0, limit) : out;
    }

    public List<Map<String, Object>> coachRank() {
        List<Coach> coaches = coachMapper.selectList(null);
        List<Booking> completed = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStatus, "COMPLETED"));
        Map<Long, Long> sessionsByCoach = new HashMap<>();
        for (Booking b : completed) {
            TimeSlot slot = timeSlotMapper.selectById(b.getSlotId());
            if (slot != null && slot.getCoachId() != null) {
                sessionsByCoach.merge(slot.getCoachId(), 1L, Long::sum);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Coach c : coaches) {
            var user = userMapper.selectById(c.getUserId());
            if (user == null) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("coachId", c.getUserId());
            row.put("name", user.getNickname());
            row.put("tier", c.getTier());
            row.put("avgScore", c.getAvgScore() == null ? 0 : c.getAvgScore());
            row.put("sessions", sessionsByCoach.getOrDefault(c.getUserId(), 0L));
            row.put("reviewCount", reviewMapper.selectCount(new LambdaQueryWrapper<Review>()
                    .eq(Review::getCoachId, c.getUserId())));
            out.add(row);
        }
        out.sort((a, b) -> Double.compare(((Number) b.get("avgScore")).doubleValue(),
                ((Number) a.get("avgScore")).doubleValue()));
        return out;
    }

    /** 课程/资源热度榜:按有效预约量 */
    public List<Map<String, Object>> resourceRank() {
        List<Booking> bookings = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .in(Booking::getStatus, "COMPLETED", "CONFIRMED", "PENDING_AUDIT", "PENDING_PAY"));
        Map<Long, Long> byResource = new HashMap<>();
        for (Booking b : bookings) {
            TimeSlot slot = timeSlotMapper.selectById(b.getSlotId());
            if (slot != null) {
                byResource.merge(slot.getResourceId(), 1L, Long::sum);
            }
        }
        List<com.smartfit.entity.Resource> resources = resourceMapper.selectList(null);
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : resources) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("resourceId", r.getId());
            row.put("name", r.getName());
            row.put("type", r.getType());
            row.put("count", byResource.getOrDefault(r.getId(), 0L));
            out.add(row);
        }
        out.sort((a, b) -> Long.compare((Long) b.get("count"), (Long) a.get("count")));
        return out;
    }

    /** 会员个人统计:余额/信用分/训练次数/出勤率(工作台卡片用) */
    public Map<String, Object> memberStats(Long memberId) {
        Member m = memberMapper.selectById(memberId);
        List<Booking> mine = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getMemberId, memberId));
        long completed = mine.stream().filter(b -> "COMPLETED".equals(b.getStatus())).count();
        long noshow = mine.stream().filter(b -> "NOSHOW".equals(b.getStatus())).count();
        long active = mine.stream().filter(b -> b.getActiveFlag() != null && b.getActiveFlag() == 1).count();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("balance", m != null ? m.getBalance() : BigDecimal.ZERO);
        out.put("creditScore", m != null ? m.getCreditScore() : 0);
        out.put("level", m != null ? m.getLevel() : 0);
        out.put("completedCount", completed);
        out.put("activeCount", active);
        out.put("noshowCount", noshow);
        out.put("attendanceRate", (completed + noshow) == 0 ? 100
                : Math.round(completed * 1000.0 / (completed + noshow)) / 10.0);
        return out;
    }

    /** 教练个人统计(工作台卡片用) */
    public Map<String, Object> coachStats(Long coachId) {
        List<TimeSlot> mySlots = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                .eq(TimeSlot::getCoachId, coachId));
        long future = mySlots.stream().filter(s -> s.getStartTime().isAfter(LocalDateTime.now())
                && (s.getStatus() == 0 || s.getStatus() == 1)).count();
        long totalSessions = mySlots.stream()
                .filter(s -> s.getStartTime().isBefore(LocalDateTime.now()) && s.getStatus() != 2).count();
        List<Booking> completedBookings = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStatus, "COMPLETED"));
        long taught = completedBookings.stream()
                .filter(b -> {
                    TimeSlot s = timeSlotMapper.selectById(b.getSlotId());
                    return s != null && coachId.equals(s.getCoachId());
                }).count();
        Coach c = coachMapper.selectById(coachId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("futureSlots", future);
        out.put("totalSlots", mySlots.size());
        out.put("totalSessions", totalSessions);
        out.put("taughtCount", taught);
        out.put("avgScore", c != null && c.getAvgScore() != null ? c.getAvgScore() : null);
        out.put("tier", c != null ? c.getTier() : 0);
        return out;
    }
}
