package com.smartfit.common.log;

import cn.dev33.satoken.stp.StpUtil;
import com.alibaba.fastjson.JSONObject;
import com.smartfit.entity.OperationLog;
import com.smartfit.mapper.OperationLogMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

/**
 * 操作日志切面:拦截@Log注解方法,成功后异步落库
 * 规则:只记成功的写操作;参数脱敏(password);文件参数只记文件名;失败走异常日志不落库
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class LogAspect {

    private final OperationLogMapper operationLogMapper;

    /** 需要脱敏的字段名 */
    private static final List<String> SENSITIVE_KEYS = List.of("password", "oldPassword", "newPassword");

    @Around("@annotation(logAnnotation)")
    public Object around(ProceedingJoinPoint joinPoint, Log logAnnotation) throws Throwable {
        Object result = joinPoint.proceed();
        try {
            record(joinPoint, logAnnotation, result);
        } catch (Exception e) {
            // 日志记录失败不影响业务
            log.warn("操作日志记录失败", e);
        }
        return result;
    }

    private void record(ProceedingJoinPoint joinPoint, Log logAnnotation, Object result) {
        OperationLog entry = new OperationLog();
        try {
            entry.setUserId(StpUtil.getLoginIdDefaultNull() != null
                    ? Long.valueOf(StpUtil.getLoginIdAsLong()) : null);
        } catch (Exception ignored) {
            // 未登录场景(理论上@Log都在登录接口后)
        }
        entry.setModule(logAnnotation.module());
        entry.setAction(logAnnotation.action());
        entry.setDetail(buildDetail(joinPoint, result));

        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs != null) {
            HttpServletRequest request = attrs.getRequest();
            String ip = request.getHeader("X-Forwarded-For");
            entry.setIp(ip != null && !ip.isBlank() ? ip.split(",")[0].trim() : request.getRemoteAddr());
        }
        operationLogMapper.insert(entry);
    }

    /** 请求参数+结果摘要(脱敏,截断) */
    private String buildDetail(ProceedingJoinPoint joinPoint, Object result) {
        JSONObject detail = new JSONObject();
        List<Object> sanitizedArgs = new ArrayList<>();
        for (Object arg : joinPoint.getArgs()) {
            if (arg instanceof MultipartFile file) {
                JSONObject f = new JSONObject();
                f.put("fileName", file.getOriginalFilename());
                f.put("size", file.getSize());
                sanitizedArgs.add(f);
            } else if (arg instanceof HttpServletRequest) {
                continue;
            } else {
                sanitizedArgs.add(sanitize(arg));
            }
        }
        detail.put("args", sanitizedArgs);
        if (result != null) {
            String json = com.alibaba.fastjson.JSON.toJSONString(result);
            detail.put("result", json.length() > 300 ? json.substring(0, 300) + "..." : json);
        }
        String json = detail.toJSONString();
        return json.length() > 1000 ? json.substring(0, 1000) + "..." : json;
    }

    /** 对象参数脱敏:password类字段抹成***(非对象参数原样返回) */
    private Object sanitize(Object arg) {
        if (arg == null || arg instanceof String || arg instanceof Number || arg instanceof Boolean) {
            return arg;
        }
        try {
            String json = com.alibaba.fastjson.JSON.toJSONString(arg);
            JSONObject obj = com.alibaba.fastjson.JSON.parseObject(json);
            if (obj != null && !obj.isEmpty()) {
                SENSITIVE_KEYS.forEach(k -> {
                    if (obj.containsKey(k)) obj.put(k, "***");
                });
                return obj;
            }
        } catch (Exception ignored) {
            // 不可序列化的参数原样返回
        }
        return arg;
    }
}
