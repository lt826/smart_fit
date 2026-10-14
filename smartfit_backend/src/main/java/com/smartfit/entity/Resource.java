package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 服务资源表 (团课/私教/场地)
 */
@Data
@TableName("resource")
public class Resource {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 资源名称 */
    private String name;

    /** 类型: group团课/pt私教/venue场地 */
    private String type;

    /** 位置 */
    private String location;

    /** 资源说明 */
    private String description;

    /** 状态: 1开放 2维护中 0下架 */
    private Integer status;

    /** 准入等级: 0全部 1仅VIP */
    private Integer minLevel;

    /** 封面图 */
    private String imageUrl;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
