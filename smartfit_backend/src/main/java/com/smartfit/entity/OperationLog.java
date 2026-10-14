package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作日志表 (AOP切面自动写入)
 */
@Data
@TableName("operation_log")
public class OperationLog {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 逻辑外键→user.id(系统操作为空) */
    private Long userId;

    /** 操作模块 */
    private String module;

    /** 操作动作 */
    private String action;

    /** 请求参数/结果摘要(JSON) */
    private String detail;

    /** 来源IP(兼容IPv6) */
    private String ip;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
