package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * RAG知识文档表
 */
@Data
@TableName("kb_document")
public class KbDocument {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 文档标题 */
    private String title;

    /** 来源URL或出处说明(可信来源要求) */
    private String source;

    /** 行业标准/场馆规章/课程说明/器材手册 */
    private String sourceType;

    /** 状态: 0待处理 1已清洗 2已切分 3已入库 4失败 */
    private Integer status;

    /** 逻辑外键→user.id(上传人) */
    private Long uploadedBy;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
