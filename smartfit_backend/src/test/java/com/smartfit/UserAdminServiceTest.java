package com.smartfit;

import com.smartfit.common.exception.BusinessException;
import com.smartfit.entity.Member;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.service.UserAdminService;
import com.smartfit.vo.UserAdminVO;
import com.smartfit.common.result.PageVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 管理端用户管理测试
 * 演示数据: admin(1) 小李(4,普通会员) 小张(5,VIP)
 */
@SpringBootTest
class UserAdminServiceTest {

    private static final Long ADMIN = 1L;
    private static final Long LI = 4L;

    @Autowired
    private UserAdminService userAdminService;
    @Autowired
    private MemberMapper memberMapper;

    @Test
    void pageAggregatesMemberInfo() {
        PageVO<UserAdminVO> page = userAdminService.page(1, 10, "member", null, null);
        assertTrue(page.getTotal() >= 2);
        UserAdminVO li = page.getRecords().stream()
                .filter(v -> v.getId().equals(LI)).findFirst().orElseThrow();
        // 管理员不可见会员余额:VO已移除balance字段,信用分等其余聚合保留
        assertTrue(li.getLevel() == 0 || li.getLevel() == 1, "等级应为0或1(外部操作可能改变)");
        assertNotNull(li.getCreditScore(), "会员行应聚合信用分");
    }

    @Test
    void keywordSearch() {
        PageVO<UserAdminVO> page = userAdminService.page(1, 10, null, null, "小张");
        assertEquals(1, page.getRecords().size());
        assertEquals("member_zhang", page.getRecords().get(0).getUsername());
    }

    @Test
    @Transactional
    void balanceAdjustStillWorksInternally() {
        // 管理端入口已移除,但服务保留(供会员自助充值复用),验证事务正确性
        BigDecimal before = memberMapper.selectById(LI).getBalance();
        BigDecimal after = userAdminService.adjustBalance(LI, new BigDecimal("100"), "测试充值");
        assertEquals(0, after.compareTo(before.add(new BigDecimal("100"))));
    }

    @Test
    void cannotOperateSelf() {
        assertThrows(BusinessException.class, () -> userAdminService.applyStatus(ADMIN, ADMIN, 0));
        assertThrows(BusinessException.class, () -> userAdminService.resetPassword(ADMIN, ADMIN, "123456"));
    }

    @Test
    void adjustBalanceOnNonMemberRejected() {
        assertThrows(BusinessException.class,
                () -> userAdminService.adjustBalance(ADMIN, new BigDecimal("10"), null));
    }
}
