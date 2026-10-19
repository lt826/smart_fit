package com.smartfit.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.jwt.StpLogicJwtForSimple;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * Sa-Token 配置:JWT(Simple模式) + 登录拦截 + BCrypt
 * 角色级鉴权不在此处统一配,由各接口 @SaCheckRole 注解声明
 */
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {

    /** 游客可访问路径,其余全部要求登录 */
    private static final List<String> PUBLIC_PATHS = List.of(
            "/auth/login", "/auth/register",
            "/resources", "/resources/**",
            "/stats/landing", "/uploads/**", "/pay/notify",
            "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html",
            "/webjars/**", "/favicon.ico", "/error"
    );

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handler ->
                SaRouter.match("/**")
                        .notMatch(PUBLIC_PATHS)
                        .check(r -> StpUtil.checkLogin())
        )).addPathPatterns("/**");
    }

    /**
     * JWT Simple模式:令牌格式为签名的JWT(HS256,含loginId/有效期),
     * 但会话状态仍存服务端——注销/踢人/禁用账号可即时生效。
     * 不用Mixin/Stateless模式:那两种是纯自包含JWT,logout无法使令牌失效
     */
    @Bean
    public StpLogic stpLogic() {
        return new StpLogicJwtForSimple();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
