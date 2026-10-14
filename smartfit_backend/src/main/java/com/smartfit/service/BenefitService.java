package com.smartfit.service;

import com.smartfit.entity.BenefitConfig;
import com.smartfit.mapper.BenefitConfigMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.annotation.PostConstruct;

/**
 * 会员权益取值:全部走benefit_config配置表,业务代码不写死等级规则
 * 启动时加载到内存缓存(权益属低频变更配置)
 */
@Service
@RequiredArgsConstructor
public class BenefitService {

    private final BenefitConfigMapper benefitConfigMapper;

    /** level -> (key -> value) */
    private Map<Integer, Map<String, String>> cache;

    @PostConstruct
    public void load() {
        List<BenefitConfig> all = benefitConfigMapper.selectList(null);
        cache = all.stream().collect(Collectors.groupingBy(
                BenefitConfig::getLevel,
                Collectors.toMap(BenefitConfig::getBenefitKey, BenefitConfig::getValue, (a, b) -> a)));
    }

    /** 原始字符串取值,带默认值兜底(配置缺失不至于崩业务) */
    public String raw(Integer level, String key, String def) {
        return cache.getOrDefault(level, Map.of()).getOrDefault(key, def);
    }

    /** 预约提前期(天) */
    public int advanceDays(Integer level) {
        return Integer.parseInt(raw(level, "advance_days", "3"));
    }

    /** 并行预约上限 */
    public int maxActiveOrders(Integer level) {
        return Integer.parseInt(raw(level, "max_active_orders", "2"));
    }

    /** 取消截止(开课前分钟数) */
    public int cancelDeadlineMin(Integer level) {
        return Integer.parseInt(raw(level, "cancel_deadline_min", "120"));
    }

    /** 价格折扣(普通1.00/VIP0.80) */
    public BigDecimal priceDiscount(Integer level) {
        return new BigDecimal(raw(level, "price_discount", "1.00"));
    }

    /** 是否可约金牌教练 */
    public boolean goldCoachAccess(Integer level) {
        return Boolean.parseBoolean(raw(level, "gold_coach_access", "false"));
    }

    /**
     * 有效VIP等级:level=1且未过期才算VIP(时长制核心判断,全系统统一走这里)
     */
    public int effectiveLevel(com.smartfit.entity.Member member) {
        if (member == null || member.getLevel() == null || member.getLevel() != 1) {
            return 0;
        }
        return (member.getVipExpireTime() == null || member.getVipExpireTime().isAfter(java.time.LocalDateTime.now()))
                ? 1 : 0;
    }
}
