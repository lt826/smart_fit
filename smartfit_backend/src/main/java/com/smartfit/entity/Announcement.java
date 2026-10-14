package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 场次公告表 (教练对所带场次发布,相关会员可见)
 */
@Data
@TableName("announcement")
public class Announcement {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 逻辑外键→time_slot.id */
    private Long slotId;

    /** 逻辑外键→user.id */
    private Long coachId;

    /** 公告内容 */
    private String content;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
