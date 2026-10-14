package com.smartfit;

import com.smartfit.entity.Member;
import com.smartfit.entity.Transaction;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.TransactionMapper;
import com.smartfit.service.BenefitService;
import com.smartfit.service.PayService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 支付到账核心逻辑测试(不触支付宝外网:直接构造订单走settle)
 * 用liu(id=8,普通会员,余额0)做被测对象
 */
@SpringBootTest
class PayServiceTest {

    private static final Long LIU = 8L;

    @Autowired
    private PayService payService;
    @Autowired
    private MemberMapper memberMapper;
    @Autowired
    private TransactionMapper transactionMapper;
    @Autowired
    private BenefitService benefitService;

    private Transaction insertOrder(String type, BigDecimal amount, BigDecimal bonus) {
        Transaction tx = new Transaction();
        tx.setMemberId(LIU);
        tx.setType(type);
        tx.setAmount(amount);
        tx.setBonus(bonus);
        tx.setOutTradeNo("T" + System.nanoTime() % 1000000);
        tx.setPayMethod("ALIPAY_SANDBOX");
        tx.setStatus(0);
        transactionMapper.insert(tx);
        return tx;
    }

    @Test
    @Transactional
    void rechargeSettleCreditsAmountPlusBonus() {
        memberMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Member>()
                .set(Member::getBalance, new BigDecimal("10.00"))
                .eq(Member::getUserId, LIU));
        Transaction tx = insertOrder("RECHARGE", new BigDecimal("100"), new BigDecimal("10"));

        payService.settle(tx.getOutTradeNo());
        // 10 + 100 + 10 = 120
        assertEquals(0, memberMapper.selectById(LIU).getBalance().compareTo(new BigDecimal("120.00")));
        assertEquals(1, transactionMapper.selectById(tx.getId()).getStatus());

        // 幂等:再次settle不重复到账
        payService.settle(tx.getOutTradeNo());
        assertEquals(0, memberMapper.selectById(LIU).getBalance().compareTo(new BigDecimal("120.00")));
    }

    @Test
    @Transactional
    void vipSettleStacksOnUnexpired() {
        // 先给一个20天后的到期时间,买月卡应从到期时间叠加而非从现在
        LocalDateTime future = LocalDateTime.now().plusDays(20).withNano(0);
        memberMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Member>()
                .set(Member::getLevel, 1)
                .set(Member::getVipExpireTime, future)
                .eq(Member::getUserId, LIU));
        Transaction tx = insertOrder("VIP", new BigDecimal("500"), BigDecimal.ZERO);

        payService.settle(tx.getOutTradeNo());
        LocalDateTime expire = memberMapper.selectById(LIU).getVipExpireTime();
        // 20天后+30天 ≈ 50天后(允许±1天误差由秒级截断引起,断言区间)
        assertTrue(expire.isAfter(LocalDateTime.now().plusDays(48)), "续费应从到期时间叠加");
        assertTrue(expire.isBefore(LocalDateTime.now().plusDays(52)));
        assertEquals(1, benefitService.effectiveLevel(memberMapper.selectById(LIU)));
    }

    @Test
    @Transactional
    void expiredVipIsDowngraded() {
        LocalDateTime past = LocalDateTime.now().minusDays(1);
        memberMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Member>()
                .set(Member::getLevel, 1)
                .set(Member::getVipExpireTime, past)
                .eq(Member::getUserId, LIU));
        // 有效等级立即为0(惰性判断)
        assertEquals(0, benefitService.effectiveLevel(memberMapper.selectById(LIU)));
        // 到期任务降级
        int n = payService.expireVip();
        assertTrue(n >= 1);
        assertEquals(0, memberMapper.selectById(LIU).getLevel());
    }
}
