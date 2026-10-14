package com.smartfit.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.dto.auth.LoginRequest;
import com.smartfit.dto.auth.RegisterRequest;
import com.smartfit.entity.Coach;
import com.smartfit.entity.Member;
import com.smartfit.entity.User;
import com.smartfit.mapper.CoachMapper;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.UserMapper;
import com.smartfit.vo.LoginVO;
import com.smartfit.vo.UserInfoVO;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * 认证服务:注册/登录/登出/当前用户
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserMapper userMapper;
    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;
    private final PasswordEncoder passwordEncoder;
    private final BenefitService benefitService;

    /** 注册即普通会员,同步建member扩展行(余额0/信用分100) */
    @Transactional
    public UserInfoVO register(RegisterRequest req) {
        Long usernameCount = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getUsername, req.getUsername()));
        if (usernameCount > 0) {
            throw new BusinessException(ErrorCode.USERNAME_EXISTS);
        }
        Long phoneCount = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getPhone, req.getPhone()));
        if (phoneCount > 0) {
            throw new BusinessException(ErrorCode.PHONE_EXISTS);
        }

        User user = new User();
        user.setUsername(req.getUsername());
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setPhone(req.getPhone());
        user.setNickname(req.getNickname());
        user.setRole("member");
        user.setStatus(1);
        userMapper.insert(user);

        Member member = new Member();
        member.setUserId(user.getId());
        member.setLevel(0);
        member.setBalance(BigDecimal.ZERO);
        member.setCreditScore(100);
        memberMapper.insert(member);

        return toVO(user, member, null);
    }

    public LoginVO login(LoginRequest req) {
        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getUsername, req.getUsername()));
        // 用户不存在与密码错误统一提示,避免用户名枚举
        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.USERNAME_OR_PASSWORD_ERROR);
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
        StpUtil.login(user.getId());

        LoginVO vo = new LoginVO();
        vo.setToken(StpUtil.getTokenValue());
        vo.setUser(toVO(user, loadMember(user), loadCoach(user)));
        return vo;
    }

    public void logout() {
        StpUtil.logout();
    }

    public UserInfoVO currentUser() {
        long userId = StpUtil.getLoginIdAsLong();
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "账号不存在");
        }
        return toVO(user, loadMember(user), loadCoach(user));
    }

    /** 修改密码:验证旧密码,新密码BCrypt落库,重登其他会话 */
    public void changePassword(Long userId, com.smartfit.controller.AuthController.ChangePasswordRequest req) {
        User user = userMapper.selectById(userId);
        if (user == null || !passwordEncoder.matches(req.oldPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "旧密码不正确");
        }
        userMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<User>()
                .set(User::getPasswordHash, passwordEncoder.encode(req.newPassword()))
                .eq(User::getId, userId));
        StpUtil.logout(userId);
    }

    /** 修改昵称/头像 */
    public UserInfoVO updateProfile(Long userId, com.smartfit.controller.AuthController.ProfileRequest req) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "账号不存在");
        }
        com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<User> wrapper =
                new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<User>().eq(User::getId, userId);
        boolean changed = false;
        if (req.nickname() != null && !req.nickname().isBlank()) {
            if (req.nickname().length() > 50) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "昵称最长50字符");
            }
            wrapper.set(User::getNickname, req.nickname().trim());
            changed = true;
        }
        if (req.avatar() != null) {
            wrapper.set(User::getAvatar, req.avatar());
            changed = true;
        }
        if (changed) {
            userMapper.update(null, wrapper);
        }
        return currentUser();
    }

    private Member loadMember(User user) {
        return "member".equals(user.getRole()) ? memberMapper.selectById(user.getId()) : null;
    }

    private Coach loadCoach(User user) {
        return "coach".equals(user.getRole()) ? coachMapper.selectById(user.getId()) : null;
    }

    private UserInfoVO toVO(User user, Member member, Coach coach) {
        UserInfoVO vo = new UserInfoVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setNickname(user.getNickname());
        vo.setAvatar(user.getAvatar());
        vo.setPhone(user.getPhone());
        vo.setRole(user.getRole());
        if (member != null) {
            vo.setLevel(benefitService.effectiveLevel(member));
            vo.setVipExpireTime(member.getVipExpireTime());
            vo.setBalance(member.getBalance());
            vo.setCreditScore(member.getCreditScore());
        }
        if (coach != null) {
            vo.setTier(coach.getTier());
            vo.setAvgScore(coach.getAvgScore());
            vo.setSpecialty(coach.getSpecialty());
        }
        return vo;
    }
}
