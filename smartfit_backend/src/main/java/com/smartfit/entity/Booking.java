package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 预约单表 (业务核心,7状态机)
 * 防重复预约: active_flag 非终态=1,终态置NULL,配合唯一索引(member_id,slot_id,active_flag)
 */
@Data
@TableName("booking")
public class Booking {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 业务单号(应用生成,如GR20260917xxxx) */
    private String bookingNo;

    /** 物理外键→member.user_id */
    private Long memberId;

    /** 物理外键→time_slot.id */
    private Long slotId;

    /** 场地号(仅venue类预约,1..capacity;课程/私教为NULL,不受唯一索引约束) */
    private Integer courtNo;

    /** PENDING_PAY待支付/PENDING_AUDIT待审核/CONFIRMED已确认/COMPLETED已核销/CANCELLED已取消/REJECTED已驳回/NOSHOW爽约 */
    private String status;

    /** 生效标志: 非终态=1,终态置NULL(配合唯一索引防重复预约) */
    private Integer activeFlag;

    /** 会员侧隐藏(软删除,数据保留供审计) */
    private Integer memberHidden;

    /** 下单时基准价快照 */
    private BigDecimal basePriceSnapshot;

    /** 等级折扣快照 */
    private BigDecimal discount;

    /** 实付金额=基准价×折扣 */
    private BigDecimal payAmount;

    /** 6位签到码(到店核销用) */
    private String checkinCode;

    /** 支付截止时间(15分钟,预约超时判定依据) */
    private LocalDateTime payDeadline;

    /** 取消/驳回原因 */
    private String cancelReason;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
