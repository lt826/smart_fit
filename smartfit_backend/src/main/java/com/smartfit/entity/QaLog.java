package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * RAG问答日志表 (引用与拒答留痕=检索命中与回答一致性测试证据)
 */
@Data
@TableName("qa_log")
public class QaLog {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 逻辑外键→user.id(游客提问为空) */
    private Long userId;

    /** 用户问题 */
    private String question;

    /** 生成的回答 */
    private String answer;

    /** 引用来源:[{docTitle,chunkIndex,score}](JSON) */
    private String citations;

    /** 召回片段与相似度得分(测试页展示)(JSON) */
    private String hitDetail;

    /** 1拒答(召回无依据) */
    private Integer isRefused;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
