package com.smartfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 会员权益配置表 (权益全部配置化,新增等级零代码)
 * level: 0普通 1VIP 2受限(信用分惩罚覆盖组,其余权益继承原等级)
 */
@Data
@TableName("benefit_config")
public class BenefitConfig {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 0普通/1VIP/2受限组 */
    private Integer level;

    /** 权益键: advance_days/max_active_orders/cancel_deadline_min/qa_daily_limit/ai_plan_enabled/gold_coach_access/price_discount/training_report_enabled/force_audit */
    private String benefitKey;

    /** 权益值(字符串,按key约定解析) */
    private String value;

    /** 权益说明 */
    private String remark;
}
