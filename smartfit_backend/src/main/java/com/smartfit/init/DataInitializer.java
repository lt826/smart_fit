package com.smartfit.init;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.entity.User;
import com.smartfit.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 演示数据密码初始化:init SQL中的密码为明文占位,启动时统一重置为BCrypt哈希
 * 已是哈希($2开头)的行自动跳过,幂等可重复执行
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements ApplicationRunner {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) {
        List<User> plainUsers = userMapper.selectList(
                new LambdaQueryWrapper<User>().notLike(User::getPasswordHash, "$2"));
        if (plainUsers.isEmpty()) {
            return;
        }
        for (User user : plainUsers) {
            user.setPasswordHash(passwordEncoder.encode(user.getPasswordHash()));
            userMapper.updateById(user);
        }
        log.info("已将 {} 个明文演示密码重置为BCrypt哈希", plainUsers.size());
    }
}
