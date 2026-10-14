package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.entity.Booking;
import com.smartfit.entity.Member;
import com.smartfit.entity.Resource;
import com.smartfit.entity.TimeSlot;
import com.smartfit.mapper.BookingMapper;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 协同过滤推荐(User-Based CF):
 * 交互矩阵=会员×资源(历史预约即兴趣信号,含取消) → 余弦相似度找Top-K邻居
 * → 邻居加权打分候选 → 业务过滤(在售/等级/未约过/未来有场次) → Top-N
 * 冷启动(行为不足)回退热度榜
 */
@Service
@RequiredArgsConstructor
public class RecommendService {

    private final BookingMapper bookingMapper;
    private final TimeSlotMapper timeSlotMapper;
    private final ResourceMapper resourceMapper;
    private final MemberMapper memberMapper;
    private final BenefitService benefitService;

    /** 相似用户数 */
    private static final int K = 10;

    /**
     * 为用户生成推荐
     * 返回: {fallback: "cf"|"hot", items:[{resourceId,name,type,imageUrl,location,reason}]}
     */
    public Map<String, Object> recommendForUser(Long userId, int n) {
        Map<Long, Set<Long>> matrix = loadMatrix();
        Set<Long> mine = matrix.getOrDefault(userId, Set.of());

        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> items;

        if (mine.size() >= 2) {
            items = cfRecommend(userId, mine, matrix, n);
            out.put("fallback", "cf");
        } else {
            items = hotRecommend(userId, n);
            out.put("fallback", "hot");
        }
        if (items.size() < n) {
            // CF结果不足,热度榜补齐(去重)
            Set<Long> exist = new HashSet<>();
            items.forEach(i -> exist.add((Long) i.get("resourceId")));
            for (Map<String, Object> hot : hotRecommend(userId, n)) {
                if (items.size() >= n) break;
                if (!exist.contains(hot.get("resourceId"))) {
                    items.add(hot);
                    exist.add((Long) hot.get("resourceId"));
                }
            }
            if (mine.size() >= 2) {
                out.put("fallback", "cf+hot");
            }
        }
        out.put("items", items);
        return out;
    }

    /* ==================== CF主流程 ==================== */

    private List<Map<String, Object>> cfRecommend(Long userId, Set<Long> mine,
                                                  Map<Long, Set<Long>> matrix, int n) {
        // 1.邻居:与目标用户余弦相似度Top-K
        List<long[]> neighbors = new ArrayList<>(); // {userId, score*10000}
        for (Map.Entry<Long, Set<Long>> e : matrix.entrySet()) {
            if (e.getKey().equals(userId) || e.getValue().isEmpty()) continue;
            double sim = cosine(mine, e.getValue());
            if (sim > 0) {
                neighbors.add(new long[]{e.getKey(), Math.round(sim * 10000)});
            }
        }
        neighbors.sort((a, b) -> Long.compare(b[1], a[1]));
        if (neighbors.size() > K) {
            neighbors = neighbors.subList(0, K);
        }
        if (neighbors.isEmpty()) {
            return new ArrayList<>();
        }

        // 2.候选打分:邻居约过、我没约过的资源按相似度加权累计
        Map<Long, Double> score = new HashMap<>();
        for (long[] nb : neighbors) {
            double sim = nb[1] / 10000.0;
            for (Long r : matrix.get(nb[0])) {
                if (!mine.contains(r)) {
                    score.merge(r, sim, Double::sum);
                }
            }
        }

        // 3.业务过滤+装配
        List<Map.Entry<Long, Double>> ranked = new ArrayList<>(score.entrySet());
        ranked.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map.Entry<Long, Double> e : ranked) {
            Map<String, Object> item = assemble(e.getKey(), userId);
            if (item == null) continue;
            item.put("reason", "与你预约偏好相似的会员也在约");
            items.add(item);
            if (items.size() >= n) break;
        }
        return items;
    }

    /* ==================== 热度榜(冷启动回退) ==================== */

    private List<Map<String, Object>> hotRecommend(Long userId, int n) {
        // 全部预约行为按资源聚合计数
        Map<Long, Long> count = new HashMap<>();
        for (Map.Entry<Long, Set<Long>> e : loadMatrix().entrySet()) {
            if (e.getKey().equals(userId)) continue;
            for (Long r : e.getValue()) {
                count.merge(r, 1L, Long::sum);
            }
        }
        List<Map.Entry<Long, Long>> ranked = new ArrayList<>(count.entrySet());
        ranked.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map.Entry<Long, Long> e : ranked) {
            Map<String, Object> item = assemble(e.getKey(), userId);
            if (item == null) continue;
            item.put("reason", "本周热门 · " + e.getValue() + " 人约过");
            items.add(item);
            if (items.size() >= n) break;
        }
        return items;
    }

    /* ==================== 工具 ==================== */

    /** 装配资源(在售/等级达标/未持有生效预约/未来有可约场次),不合格返回null */
    private Map<String, Object> assemble(Long resourceId, Long userId) {
        Resource r = resourceMapper.selectById(resourceId);
        if (r == null || r.getStatus() == null || r.getStatus() != 1) return null;
        // 等级门槛:VIP专属资源仅推荐给有效VIP
        if (r.getMinLevel() != null && r.getMinLevel() > 0) {
            Member m = memberMapper.selectById(userId);
            if (m == null || benefitService.effectiveLevel(m) < r.getMinLevel()) return null;
        }
        // 未来有可约场次才有推荐意义
        Long future = timeSlotMapper.selectCount(new LambdaQueryWrapper<TimeSlot>()
                .eq(TimeSlot::getResourceId, resourceId)
                .eq(TimeSlot::getStatus, 0)
                .gt(TimeSlot::getStartTime, LocalDateTime.now()));
        if (future == null || future == 0) return null;
        // 已有生效预约的不推
        Long active = bookingActiveOnResource(userId, resourceId);
        if (active != null && active > 0) return null;

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("resourceId", r.getId());
        item.put("name", r.getName());
        item.put("type", r.getType());
        item.put("imageUrl", r.getImageUrl());
        item.put("location", r.getLocation());
        return item;
    }

    private Long bookingActiveOnResource(Long userId, Long resourceId) {
        List<Long> slotIds = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                        .eq(TimeSlot::getResourceId, resourceId))
                .stream().map(TimeSlot::getId).toList();
        if (slotIds.isEmpty()) return 0L;
        return bookingMapper.selectCount(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getMemberId, userId)
                .eq(Booking::getActiveFlag, 1)
                .in(Booking::getSlotId, slotIds));
    }

    /** 交互矩阵:member → 约过的资源集合(任意状态=兴趣信号) */
    private Map<Long, Set<Long>> loadMatrix() {
        Map<Long, Set<Long>> matrix = new HashMap<>();
        List<Booking> bookings = bookingMapper.selectList(null);
        if (bookings.isEmpty()) return matrix;
        List<TimeSlot> slots = timeSlotMapper.selectList(null);
        Map<Long, Long> slotResource = new HashMap<>();
        for (TimeSlot s : slots) {
            slotResource.put(s.getId(), s.getResourceId());
        }
        for (Booking b : bookings) {
            Long rid = slotResource.get(b.getSlotId());
            if (rid != null) {
                matrix.computeIfAbsent(b.getMemberId(), k -> new HashSet<>()).add(rid);
            }
        }
        return matrix;
    }

    /** 二元向量余弦相似度: |A∩B| / sqrt(|A|*|B|) */
    private double cosine(Set<Long> a, Set<Long> b) {
        Set<Long> small = a.size() < b.size() ? a : b;
        Set<Long> big = small == a ? b : a;
        int inter = 0;
        for (Long x : small) {
            if (big.contains(x)) inter++;
        }
        if (inter == 0) return 0;
        return inter / Math.sqrt((double) a.size() * b.size());
    }
}
