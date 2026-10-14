-- ============================================================
-- 基于 RAG 的健身房管理系统 —— 建表脚本（MySQL 8.0.16+）
-- 执行顺序：先本文件（schema），再 gym_rag_init_data.sql（演示数据）
-- 说明：
--   1) 主键统一 bigint 自增；MyBatis-Plus 需配置 id-type: auto
--   2) 核心交易链路建物理外键；日志/统计类表用逻辑外键+索引
--   3) CHECK 约束需 MySQL 8.0.16+ 才真正生效
-- ============================================================

CREATE DATABASE IF NOT EXISTS smartfit_gym DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE smartfit_gym;

-- ------------------------------------------------------------
-- 1. 统一账号表
-- ------------------------------------------------------------
CREATE TABLE `user` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `username`      VARCHAR(50)  NOT NULL COMMENT '登录名',
    `password_hash` VARCHAR(100) NOT NULL COMMENT '密码哈希(BCrypt)',
    `phone`         VARCHAR(20)  NOT NULL COMMENT '手机号(最小必要收集)',
    `nickname`      VARCHAR(50)  NOT NULL COMMENT '昵称',
    `role`          VARCHAR(20)  NOT NULL COMMENT '角色: member会员/coach教练/admin管理员',
    `status`        TINYINT      NOT NULL DEFAULT 1 COMMENT '状态: 1正常 0禁用',
    `created_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_username` (`username`),
    UNIQUE KEY `uk_user_phone` (`phone`)
) ENGINE = InnoDB COMMENT = '统一账号表';

-- ------------------------------------------------------------
-- 2. 会员扩展表 (1:1 user)
-- ------------------------------------------------------------
CREATE TABLE `member` (
    `user_id`      BIGINT        NOT NULL COMMENT '逻辑外键→user.id',
    `level`        TINYINT       NOT NULL DEFAULT 0 COMMENT '等级: 0普通 1VIP',
    `balance`      DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '余额(余额制计费)',
    `credit_score` INT           NOT NULL DEFAULT 100 COMMENT '信用分(默认100)',
    `updated_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`user_id`)
) ENGINE = InnoDB COMMENT = '会员扩展表';

-- ------------------------------------------------------------
-- 3. 教练扩展表 (1:1 user)
-- ------------------------------------------------------------
CREATE TABLE `coach` (
    `user_id`   BIGINT      NOT NULL COMMENT '逻辑外键→user.id',
    `tier`      TINYINT     NOT NULL DEFAULT 0 COMMENT '等级: 0普通 1金牌(仅VIP可约)',
    `specialty` VARCHAR(200) NULL COMMENT '专长课程',
    `intro`     VARCHAR(500) NULL COMMENT '个人简介',
    `avg_score` DECIMAL(3,1) NULL COMMENT '评价均分(冗余统计,无评价为NULL)',
    PRIMARY KEY (`user_id`)
) ENGINE = InnoDB COMMENT = '教练扩展表';

-- ------------------------------------------------------------
-- 4. 服务资源表 (团课/私教/场地)
-- ------------------------------------------------------------
CREATE TABLE `resource` (
    `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`        VARCHAR(100)  NOT NULL COMMENT '资源名称',
    `type`        VARCHAR(20)   NOT NULL COMMENT '类型: group团课/pt私教/venue场地',
    `location`    VARCHAR(200)  NULL COMMENT '位置',
    `description` VARCHAR(1000) NULL COMMENT '资源说明',
    `status`      TINYINT       NOT NULL DEFAULT 1 COMMENT '状态: 1开放 2维护中 0下架',
    `min_level`   TINYINT       NOT NULL DEFAULT 0 COMMENT '准入等级: 0全部 1仅VIP',
    `image_url`   VARCHAR(255)  NULL COMMENT '封面图',
    `created_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_resource_type_status` (`type`, `status`)
) ENGINE = InnoDB COMMENT = '服务资源表';

-- ------------------------------------------------------------
-- 5. 开放时段规则表 (每周重复的模板,可批量生成场次)
-- ------------------------------------------------------------
CREATE TABLE `slot_template` (
    `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `resource_id` BIGINT        NOT NULL COMMENT '物理外键→resource.id',
    `coach_id`    BIGINT        NULL COMMENT '逻辑外键→user.id(团课/私教模板必填)',
    `weekday`     TINYINT       NOT NULL COMMENT '周几: 1周一 ... 7周日',
    `start_time`  TIME          NOT NULL COMMENT '开始时刻',
    `end_time`    TIME          NOT NULL COMMENT '结束时刻',
    `capacity`    INT           NOT NULL COMMENT '每场容量',
    `base_price`  DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '基准价',
    `created_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_template_resource` (`resource_id`, `weekday`),
    CONSTRAINT `fk_template_resource` FOREIGN KEY (`resource_id`) REFERENCES `resource` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB COMMENT = '开放时段规则表';

-- ------------------------------------------------------------
-- 6. 场次/时段实例表 (预约的直接目标)
--    并发安全: booked_count 条件更新 + version 乐观锁兜底
-- ------------------------------------------------------------
-- ------------------------------------------------------------
-- 6.5 智能排课邀请表
--    管理员一键生成未来7天团课草案,系统按专长/负载逐教练派单;
--    草案聚合键=(resource_id,start_time),同键多条=顺延出的候选(seq递增);
--    教练接受→生成time_slot上架;拒绝/超时(min(now+12h,start-2h))→自动顺延
-- ------------------------------------------------------------
CREATE TABLE `slot_invite` (
    `id`           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `resource_id`  BIGINT        NOT NULL COMMENT '物理外键→resource.id(团课)',
    `coach_id`     BIGINT        NOT NULL COMMENT '候选教练user_id',
    `start_time`   DATETIME      NOT NULL COMMENT '草案开始时间',
    `end_time`     DATETIME      NOT NULL COMMENT '草案结束时间',
    `capacity`     INT           NOT NULL DEFAULT 20 COMMENT '容量(接受后落场次)',
    `base_price`   DECIMAL(10,2) NOT NULL DEFAULT 60.00 COMMENT '基准价(接受后落场次)',
    `seq`          INT           NOT NULL DEFAULT 1 COMMENT '该草案第几位候选教练',
    `status`       VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING待响应/ACCEPTED已接受/REJECTED已拒绝/EXPIRED已过期/CANCELLED已取消',
    `responded_at` DATETIME      NULL COMMENT '教练响应时间',
    `expire_at`    DATETIME      NOT NULL COMMENT '邀请截止(min(now+12h,start-2h))',
    `created_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_invite_coach` (`coach_id`, `status`),
    KEY `idx_invite_draft` (`resource_id`, `start_time`, `status`)
) ENGINE = InnoDB COMMENT = '智能排课邀请';

CREATE TABLE `time_slot` (
    `id`           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `resource_id`  BIGINT        NOT NULL COMMENT '物理外键→resource.id',
    `coach_id`     BIGINT        NULL COMMENT '逻辑外键→user.id(团课/私教必填,场地为空)',
    `template_id`  BIGINT        NULL COMMENT '逻辑外键→slot_template.id(手动场次为空)',
    `start_time`   DATETIME      NOT NULL COMMENT '开始时间',
    `end_time`     DATETIME      NOT NULL COMMENT '结束时间',
    `capacity`     INT           NOT NULL COMMENT '总名额',
    `booked_count` INT           NOT NULL DEFAULT 0 COMMENT '已约名额',
    `version`      INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    `base_price`   DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '基准价',
    `min_level`    TINYINT       NOT NULL DEFAULT 0 COMMENT '准入等级: 0全部 1仅VIP',
    `status`       TINYINT       NOT NULL DEFAULT 0 COMMENT '状态: 0开放 1满员 2已取消 3已结束',
    `created_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_slot_resource_time` (`resource_id`, `start_time`),
    KEY `idx_slot_coach_time` (`coach_id`, `start_time`),
    -- 数据库层兜底: 同一教练/同一场地同一开始时刻只允许一条(重叠区间仍由应用层校验)
    UNIQUE KEY `uk_slot_coach_start` (`coach_id`, `start_time`),
    UNIQUE KEY `uk_slot_resource_start` (`resource_id`, `start_time`),
    CONSTRAINT `fk_slot_resource` FOREIGN KEY (`resource_id`) REFERENCES `resource` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT `chk_slot_capacity` CHECK (`booked_count` >= 0 AND `booked_count` <= `capacity`)
) ENGINE = InnoDB COMMENT = '场次/时段实例表';

-- ------------------------------------------------------------
-- 7. 预约单表 (业务核心,7状态机)
--    防重复预约: active_flag 非终态=1,终态置NULL;
--    唯一索引(member_id,slot_id,active_flag)保证同一时段仅一条生效单,
--    NULL 不参与唯一性,历史终态单不受影响;并发插入由该索引硬兜底
--    场地类预约按场地号占位: 唯一索引(slot_id,court_no,active_flag)
--    保证同一时段同一场地号仅一单生效(课程/私教 court_no=NULL 不受约束)
-- ------------------------------------------------------------
CREATE TABLE `booking` (
    `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `booking_no`          VARCHAR(32)   NOT NULL COMMENT '业务单号(应用生成,如GR20260917xxxx)',
    `member_id`           BIGINT        NOT NULL COMMENT '物理外键→member.user_id',
    `slot_id`             BIGINT        NOT NULL COMMENT '物理外键→time_slot.id',
    `court_no`            TINYINT UNSIGNED NULL COMMENT '场地号(仅venue类预约,1..capacity)',
    `status`              VARCHAR(20)   NOT NULL DEFAULT 'PENDING_PAY' COMMENT 'PENDING_PAY待支付/PENDING_AUDIT待审核/CONFIRMED已确认/COMPLETED已核销/CANCELLED已取消/REJECTED已驳回/NOSHOW爽约',
    `active_flag`         TINYINT       NULL DEFAULT 1 COMMENT '生效标志: 非终态=1,终态置NULL(配合唯一索引防重复预约)',
    `base_price_snapshot` DECIMAL(10,2) NOT NULL COMMENT '下单时基准价快照',
    `discount`            DECIMAL(3,2)  NOT NULL DEFAULT 1.00 COMMENT '等级折扣快照',
    `pay_amount`          DECIMAL(10,2) NOT NULL COMMENT '实付金额=基准价×折扣',
    `checkin_code`        VARCHAR(6)    NOT NULL COMMENT '6位签到码(到店核销用)',
    `pay_deadline`        DATETIME      NULL COMMENT '支付截止时间(15分钟,预约超时判定依据)',
    `cancel_reason`       VARCHAR(200)  NULL COMMENT '取消/驳回原因',
    `created_at`          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_booking_no` (`booking_no`),
    UNIQUE KEY `uk_booking_checkin_code` (`checkin_code`),
    UNIQUE KEY `uk_member_slot_active` (`member_id`, `slot_id`, `active_flag`),
    UNIQUE KEY `uk_slot_court_active` (`slot_id`, `court_no`, `active_flag`),
    KEY `idx_booking_member` (`member_id`, `status`),
    KEY `idx_booking_slot` (`slot_id`),
    KEY `idx_booking_status` (`status`, `active_flag`),
    CONSTRAINT `fk_booking_member` FOREIGN KEY (`member_id`) REFERENCES `member` (`user_id`) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT `fk_booking_slot` FOREIGN KEY (`slot_id`) REFERENCES `time_slot` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB COMMENT = '预约单表';

-- ------------------------------------------------------------
-- 8. 审核记录表 (确认/驳回留痕,审核人兼容教练和管理员)
-- ------------------------------------------------------------
CREATE TABLE `audit_record` (
    `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `booking_id` BIGINT       NOT NULL COMMENT '物理外键→booking.id',
    `auditor_id` BIGINT       NOT NULL COMMENT '逻辑外键→user.id(教练或管理员)',
    `action`     VARCHAR(10)  NOT NULL COMMENT '动作: CONFIRM确认/REJECT驳回',
    `comment`    VARCHAR(200) NULL COMMENT '审核意见',
    `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_audit_booking` (`booking_id`),
    CONSTRAINT `fk_audit_booking` FOREIGN KEY (`booking_id`) REFERENCES `booking` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB COMMENT = '审核记录表';

-- ------------------------------------------------------------
-- 9. 使用记录表 (核销与爽约,利用率/工作量统计的数据源)
-- ------------------------------------------------------------
CREATE TABLE `usage_record` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `booking_id`   BIGINT       NOT NULL COMMENT '物理外键→booking.id',
    `coach_id`     BIGINT       NULL COMMENT '逻辑外键→user.id(核销人,场地可空)',
    `checkin_time` DATETIME     NULL COMMENT '签到核销时间',
    `status`       TINYINT      NOT NULL COMMENT '1正常核销 0爽约(超时未签到)',
    `remark`       VARCHAR(200) NULL COMMENT '备注',
    `created_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_usage_booking` (`booking_id`),
    CONSTRAINT `fk_usage_booking` FOREIGN KEY (`booking_id`) REFERENCES `booking` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE = InnoDB COMMENT = '使用记录表';

-- ------------------------------------------------------------
-- 10. 评价表 (一单一评: booking_id 唯一;仅已核销可评-应用层校验)
-- ------------------------------------------------------------
CREATE TABLE `review` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `booking_id`  BIGINT       NOT NULL COMMENT '物理外键→booking.id(唯一,一单一评)',
    `member_id`   BIGINT       NOT NULL COMMENT '逻辑外键→member.user_id',
    `coach_id`    BIGINT       NULL COMMENT '逻辑外键→user.id(场地类为空)',
    `resource_id` BIGINT       NOT NULL COMMENT '逻辑外键→resource.id',
    `score`       TINYINT      NOT NULL COMMENT '评分1-5星',
    `content`     VARCHAR(500) NULL COMMENT '评价内容',
    `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_review_booking` (`booking_id`),
    KEY `idx_review_coach` (`coach_id`),
    KEY `idx_review_resource` (`resource_id`),
    CONSTRAINT `fk_review_booking` FOREIGN KEY (`booking_id`) REFERENCES `booking` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT `chk_review_score` CHECK (`score` BETWEEN 1 AND 5)
) ENGINE = InnoDB COMMENT = '服务评价表';

-- ------------------------------------------------------------
-- 11. 信用分变动表 (爽约扣分/核销恢复,可关联预约单审计)
-- ------------------------------------------------------------
CREATE TABLE `credit_log` (
    `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `member_id`  BIGINT       NOT NULL COMMENT '逻辑外键→member.user_id',
    `change`     INT          NOT NULL COMMENT '分值变化(正负)',
    `reason`     VARCHAR(100) NOT NULL COMMENT '原因: 爽约/超期取消/正常核销等',
    `booking_id` BIGINT       NULL COMMENT '关联预约单(可空)',
    `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_credit_member` (`member_id`, `created_at`)
) ENGINE = InnoDB COMMENT = '信用分变动表';

-- ------------------------------------------------------------
-- 12. 账户流水表 (余额制: 充值走支付宝沙箱,预约扣款/取消退款走余额)
-- ------------------------------------------------------------
CREATE TABLE `transaction` (
    `id`            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `member_id`     BIGINT        NOT NULL COMMENT '逻辑外键→member.user_id',
    `type`          VARCHAR(20)   NOT NULL COMMENT 'RECHARGE充值/DEDUCT扣款/REFUND退款/BONUS赠送',
    `amount`        DECIMAL(10,2) NOT NULL COMMENT '金额(恒为正,方向由type决定)',
    `balance_after` DECIMAL(10,2) NOT NULL COMMENT '变动后余额(对账依据)',
    `pay_method`    VARCHAR(20)   NULL COMMENT 'ALIPAY_SANDBOX/BALANCE',
    `out_trade_no`  VARCHAR(64)   NULL COMMENT '第三方单号(沙箱回调验签用,可空)',
    `booking_id`    BIGINT        NULL COMMENT '关联预约单(充值/赠送为空)',
    `status`        TINYINT       NOT NULL DEFAULT 0 COMMENT '0处理中 1成功 2失败',
    `created_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_txn_out_trade_no` (`out_trade_no`),
    KEY `idx_txn_member` (`member_id`, `created_at`)
) ENGINE = InnoDB COMMENT = '账户流水表';

-- ------------------------------------------------------------
-- 13. 候补队列表 (满员场次排队,取消释放时按序递补)
-- ------------------------------------------------------------
CREATE TABLE `waitlist` (
    `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `slot_id`    BIGINT      NOT NULL COMMENT '逻辑外键→time_slot.id',
    `member_id`  BIGINT      NOT NULL COMMENT '逻辑外键→member.user_id',
    `status`     VARCHAR(20) NOT NULL DEFAULT 'WAITING' COMMENT 'WAITING排队/PROMOTED已递补/EXPIRED过期/CANCELLED取消',
    `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_waitlist_slot_status` (`slot_id`, `status`)
) ENGINE = InnoDB COMMENT = '候补队列表';

-- ------------------------------------------------------------
-- 14. 会员权益配置表 (权益全部配置化,新增等级零代码)
--     level: 0普通 1VIP 2受限(信用分惩罚覆盖组,其余权益继承原等级)
-- ------------------------------------------------------------
CREATE TABLE `benefit_config` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `level`        TINYINT      NOT NULL COMMENT '0普通/1VIP/2受限组',
    `benefit_key`  VARCHAR(50)  NOT NULL COMMENT '权益键: advance_days/max_active_orders/cancel_deadline_min/qa_daily_limit/ai_plan_enabled/gold_coach_access/price_discount/training_report_enabled/force_audit',
    `value`        VARCHAR(50)  NOT NULL COMMENT '权益值(字符串,按key约定解析)',
    `remark`       VARCHAR(200) NULL COMMENT '权益说明',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_benefit_level_key` (`level`, `benefit_key`)
) ENGINE = InnoDB COMMENT = '会员权益配置表';

-- ------------------------------------------------------------
-- 15. 站内通知表 (审核结果/课前提醒/停课/信用变动统一收口)
-- ------------------------------------------------------------
CREATE TABLE `notification` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id`      BIGINT       NOT NULL COMMENT '逻辑外键→user.id',
    `type`         VARCHAR(20)  NOT NULL COMMENT 'AUDIT审核/REMIND课前提醒/SUSPEND停课/CREDIT信用/SYSTEM系统',
    `title`        VARCHAR(100) NOT NULL COMMENT '标题',
    `content`      VARCHAR(500) NULL COMMENT '内容',
    `related_type` VARCHAR(30)  NULL COMMENT '关联业务类型(如BOOKING/SLOT)',
    `related_id`   BIGINT       NULL COMMENT '关联业务ID',
    `is_read`      TINYINT      NOT NULL DEFAULT 0 COMMENT '0未读 1已读',
    `agg_count`    INT          NOT NULL DEFAULT 1 COMMENT '聚合条数(未读期间同类通知合并计数)',
    `created_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_notification_user` (`user_id`, `is_read`, `created_at`)
) ENGINE = InnoDB COMMENT = '站内通知表';

-- ------------------------------------------------------------
-- 16. 场次公告表 (教练对所带场次发布,相关会员可见)
-- ------------------------------------------------------------
CREATE TABLE `announcement` (
    `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `slot_id`    BIGINT       NOT NULL COMMENT '逻辑外键→time_slot.id',
    `coach_id`   BIGINT       NOT NULL COMMENT '逻辑外键→user.id',
    `content`    VARCHAR(500) NOT NULL COMMENT '公告内容',
    `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_announcement_slot` (`slot_id`)
) ENGINE = InnoDB COMMENT = '场次公告表';

-- ------------------------------------------------------------
-- 17. 预约留言表 (会员↔教练异步咨询,挂预约单)
-- ------------------------------------------------------------
CREATE TABLE `message` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `booking_id`  BIGINT       NOT NULL COMMENT '逻辑外键→booking.id',
    `sender_id`   BIGINT       NOT NULL COMMENT '逻辑外键→user.id',
    `receiver_id` BIGINT       NOT NULL COMMENT '逻辑外键→user.id',
    `content`     VARCHAR(500) NOT NULL COMMENT '留言内容',
    `is_read`     TINYINT      NOT NULL DEFAULT 0 COMMENT '0未读 1已读',
    `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_message_booking` (`booking_id`),
    KEY `idx_message_receiver` (`receiver_id`, `is_read`)
) ENGINE = InnoDB COMMENT = '预约留言表';

-- ------------------------------------------------------------
-- 18. 操作日志表 (AOP切面自动写入)
-- ------------------------------------------------------------
CREATE TABLE `operation_log` (
    `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id`    BIGINT      NULL COMMENT '逻辑外键→user.id(系统操作为空)',
    `module`     VARCHAR(50) NOT NULL COMMENT '操作模块',
    `action`     VARCHAR(50) NOT NULL COMMENT '操作动作',
    `detail`     JSON        NULL COMMENT '请求参数/结果摘要',
    `ip`         VARCHAR(45) NULL COMMENT '来源IP(兼容IPv6)',
    `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_oplog_user` (`user_id`, `created_at`),
    KEY `idx_oplog_module` (`module`, `created_at`)
) ENGINE = InnoDB COMMENT = '操作日志表';

-- ------------------------------------------------------------
-- 19. RAG 知识文档表
-- ------------------------------------------------------------
CREATE TABLE `kb_document` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `title`       VARCHAR(200) NOT NULL COMMENT '文档标题',
    `source`      VARCHAR(500) NULL COMMENT '来源URL或出处说明(可信来源要求)',
    `source_type` VARCHAR(30)  NULL COMMENT '行业标准/场馆规章/课程说明/器材手册',
    `status`      TINYINT      NOT NULL DEFAULT 0 COMMENT '0待处理 1已清洗 2已切分 3已入库 4失败',
    `uploaded_by` BIGINT       NULL COMMENT '逻辑外键→user.id(上传人)',
    `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_kbdoc_status` (`status`)
) ENGINE = InnoDB COMMENT = 'RAG知识文档表';

-- ------------------------------------------------------------
-- 20. RAG 文档分块表 (向量库的元数据映射,可追溯可重建)
-- ------------------------------------------------------------
CREATE TABLE `kb_chunk` (
    `id`              BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `document_id`     BIGINT      NOT NULL COMMENT '逻辑外键→kb_document.id',
    `chunk_index`     INT         NOT NULL COMMENT '块序号(0起)',
    `content`         TEXT        NOT NULL COMMENT '分块文本',
    `token_count`     INT         NULL COMMENT 'token数',
    `vector_id`       VARCHAR(64) NULL COMMENT '向量库主键(pgvector/Milvus等)',
    `embedding_model` VARCHAR(64) NULL COMMENT 'Embedding模型版本(换模型可识别重建)',
    `created_at`      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_chunk_document` (`document_id`, `chunk_index`)
) ENGINE = InnoDB COMMENT = 'RAG文档分块表';

-- ------------------------------------------------------------
-- 21. RAG 问答日志表 (引用与拒答留痕=检索命中与回答一致性测试证据)
-- ------------------------------------------------------------
CREATE TABLE `qa_log` (
    `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id`    BIGINT       NULL COMMENT '逻辑外键→user.id(游客提问为空)',
    `question`   VARCHAR(500) NOT NULL COMMENT '用户问题',
    `answer`     TEXT         NULL COMMENT '生成的回答',
    `citations`  JSON         NULL COMMENT '引用来源:[{docTitle,chunkIndex,score}]',
    `hit_detail` JSON         NULL COMMENT '召回片段与相似度得分(测试页展示)',
    `is_refused` TINYINT      NOT NULL DEFAULT 0 COMMENT '1拒答(召回无依据)',
    `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_qa_user` (`user_id`, `created_at`),
    KEY `idx_qa_refused` (`is_refused`)
) ENGINE = InnoDB COMMENT = 'RAG问答日志表';

-- ------------------------------------------------------------
-- 22. AI 健身计划表 (VIP专享,计划与引用来源同存)
-- ------------------------------------------------------------
CREATE TABLE `fitness_plan` (
    `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `member_id`    BIGINT      NOT NULL COMMENT '逻辑外键→member.user_id',
    `goal`         VARCHAR(20) NULL COMMENT '目标: 增肌/减脂/塑形',
    `weekly_days`  TINYINT     NULL COMMENT '每周可练天数',
    `plan_content` TEXT        NOT NULL COMMENT '周计划内容(建议均需引用支撑)',
    `citations`    JSON        NULL COMMENT '引用来源',
    `created_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_plan_member` (`member_id`, `created_at`)
) ENGINE = InnoDB COMMENT = 'AI健身计划表';
