package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 账户流水表 (余额制: 充值走支付宝沙箱,预约扣款/取消退款走余额)
 */
@Data
@TableName("transaction")
public class Transaction {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 逻辑外键→member.user_id */
    private Long memberId;

    /** RECHARGE充值/DEDUCT扣款/REFUND退款/BONUS赠送 */
    private String type;

    /** 金额(恒为正,方向由type决定) */
    private BigDecimal amount;

    /** 充值赠送金额(仅充值订单) */
    private BigDecimal bonus;

    /** 变动后余额(对账依据) */
    private BigDecimal balanceAfter;

    /** ALIPAY_SANDBOX/BALANCE */
    private String payMethod;

    /** 第三方单号(沙箱回调验签用,可空) */
    private String outTradeNo;

    /** 关联预约单(充值/赠送为空) */
    private Long bookingId;

    /** 状态: 0处理中 1成功 2失败 */
    private Integer status;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
