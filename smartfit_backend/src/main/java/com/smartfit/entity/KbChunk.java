package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * RAG文档分块表 (向量库的元数据映射,可追溯可重建)
 */
@Data
@TableName("kb_chunk")
public class KbChunk {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 逻辑外键→kb_document.id */
    private Long documentId;

    /** 块序号(0起) */
    private Integer chunkIndex;

    /** 分块文本 */
    private String content;

    /** token数 */
    private Integer tokenCount;

    /** 向量库主键 */
    private String vectorId;

    /** 向量JSON(简化方案存MySQL,正式方案应存向量数据库) */
    private String vectorData;

    /** Embedding模型版本(换模型可识别重建) */
    private String embeddingModel;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
