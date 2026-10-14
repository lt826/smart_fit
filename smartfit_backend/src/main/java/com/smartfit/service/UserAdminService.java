package com.smartfit.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.common.result.PageVO;
import com.smartfit.dto.user.UserUpdateRequest;
import com.smartfit.entity.Coach;
import com.smartfit.entity.Member;
import com.smartfit.entity.Transaction;
import com.smartfit.entity.User;
import com.smartfit.mapper.CoachMapper;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.TransactionMapper;
import com.smartfit.mapper.UserMapper;
import com.smartfit.vo.UserAdminVO;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 管理端用户管理:查询聚合/编辑/启禁用/重置密码/余额调整/VIP升降级
 */
@Service
@RequiredArgsConstructor
public class UserAdminService {

    private final UserMapper userMapper;
    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;
    private final TransactionMapper transactionMapper;
    private final PasswordEncoder passwordEncoder;

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** 用户分页:role/status/keyword(用户名或昵称模糊),聚合会员/教练扩展 */
    public PageVO<UserAdminVO> page(long page, long size, String role, Integer status, String keyword) {
        Page<User> result = userMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<User>()
                        .eq(StringUtils.hasText(role), User::getRole, role)
                        .eq(status != null, User::getStatus, status)
                        .and(StringUtils.hasText(keyword), w -> w
                                .like(User::getUsername, keyword)
                                .or().like(User::getNickname, keyword))
                        .orderByAsc(User::getId));
        List<Long> ids = result.getRecords().stream().map(User::getId).toList();
        Map<Long, Member> memberMap = ids.isEmpty() ? Map.of() : memberMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Member::getUserId, Function.identity()));
        Map<Long, Coach> coachMap = ids.isEmpty() ? Map.of() : coachMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Coach::getUserId, Function.identity()));
        List<UserAdminVO> vos = result.getRecords().stream()
                .map(u -> toVO(u, memberMap.get(u.getId()), coachMap.get(u.getId())))
                .toList();
        return new PageVO<>(vos, result.getTotal(), result.getCurrent(), result.getSize());
    }

    /** 编辑基本信息;角色变更时同步维护扩展表;禁用立即踢下线 */
    @Transactional
    public void update(Long operatorId, Long userId, UserUpdateRequest req) {
        User user = requireUser(userId);
        user.setNickname(req.getNickname());
        user.setPhone(req.getPhone());
        userMapper.updateById(user);

        // 角色变更:保证扩展行匹配(新角色无扩展行则补建,原扩展行保留作审计)
        if (!user.getRole().equals(req.getRole())) {
            userMapper.update(null, new LambdaUpdateWrapper<User>()
                    .set(User::getRole, req.getRole())
                    .eq(User::getId, userId));
            if ("member".equals(req.getRole()) && memberMapper.selectById(userId) == null) {
                Member m = new Member();
                m.setUserId(userId);
                m.setLevel(0);
                m.setBalance(BigDecimal.ZERO);
                m.setCreditScore(100);
                memberMapper.insert(m);
            }
            if ("coach".equals(req.getRole()) && coachMapper.selectById(userId) == null) {
                Coach c = new Coach();
                c.setUserId(userId);
                c.setTier(0);
                coachMapper.insert(c);
            }
        }
        if (req.getStatus() != null) {
            applyStatus(operatorId, userId, req.getStatus());
        }
    }

    /** 启用/禁用:禁用即刻踢下线(Sa-Token服务端会话,即时生效) */
    public void applyStatus(Long operatorId, Long userId, Integer status) {
        if (operatorId.equals(userId)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "不能操作自己的账号");
        }
        requireUser(userId);
        if (status != 0 && status != 1) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "状态不合法");
        }
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .set(User::getStatus, status)
                .eq(User::getId, userId));
        if (status == 0) {
            StpUtil.kickout(userId);
        }
    }

    /** 重置密码为指定新密码 */
    public void resetPassword(Long operatorId, Long userId, String newPassword) {
        if (operatorId.equals(userId)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "不能重置自己的密码");
        }
        requireUser(userId);
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .set(User::getPasswordHash, passwordEncoder.encode(newPassword))
                .eq(User::getId, userId));
        StpUtil.kickout(userId);
    }

    /**
     * 调整会员余额:已从管理端移除(余额变动只应来自会员侧充值/消费退款),
     * 方法保留供后续会员自助充值复用
     */
    @Transactional
    public BigDecimal adjustBalance(Long userId, BigDecimal amount, String remark) {
        Member member = memberMapper.selectById(userId);
        if (member == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该用户不是会员");
        }
        if (amount.compareTo(new BigDecimal("100000")) > 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "单次调整金额过大");
        }
        memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                .setSql("balance = balance + {0}", amount)
                .eq(Member::getUserId, userId));
        BigDecimal after = memberMapper.selectById(userId).getBalance();

        Transaction tx = new Transaction();
        tx.setMemberId(userId);
        tx.setType(amount.signum() >= 0 ? "BONUS" : "DEDUCT");
        tx.setAmount(amount.abs());
        tx.setBalanceAfter(after);
        tx.setPayMethod("BALANCE");
        tx.setStatus(1);
        transactionMapper.insert(tx);
        return after;
    }

    private User requireUser(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        return user;
    }

    private UserAdminVO toVO(User u, Member m, Coach c) {
        UserAdminVO vo = new UserAdminVO();
        vo.setId(u.getId());
        vo.setUsername(u.getUsername());
        vo.setNickname(u.getNickname());
        vo.setAvatar(u.getAvatar());
        vo.setPhone(u.getPhone());
        vo.setRole(u.getRole());
        vo.setStatus(u.getStatus());
        vo.setCreatedAt(u.getCreatedAt() != null ? u.getCreatedAt().format(DTF) : null);
        if (m != null) {
            vo.setLevel(m.getLevel());
            // 余额不对管理员暴露(用户要求:管理员不可见会员余额)
            vo.setCreditScore(m.getCreditScore());
        }
        if (c != null) {
            vo.setTier(c.getTier());
            vo.setSpecialty(c.getSpecialty());
            vo.setCoachScore(c.getAvgScore());
        }
        return vo;
    }
}
