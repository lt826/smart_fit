package com.smartfit.common.log;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作日志注解:贴在Controller写操作方法上,AOP切面自动落库
 * module/action 会写入 operation_log 表
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Log {

    /** 操作模块,如"资源管理" */
    String module();

    /** 操作动作,如"创建资源" */
    String action();
}
