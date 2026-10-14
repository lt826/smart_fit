package com.smartfit.common.exception;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 业务错误码
 * 1xxx 通用/系统; 2xxx 认证与账户; 3xxx 业务模块(预约/资源等,开发中按模块追加)
 */
@Getter
@AllArgsConstructor
public enum ErrorCode {

    SUCCESS(0, "成功"),

    // 通用
    PARAM_ERROR(400, "参数错误"),
    UNAUTHORIZED(401, "未登录或登录已过期"),
    FORBIDDEN(403, "无权限"),
    NOT_FOUND(404, "资源不存在"),
    SYSTEM_ERROR(500, "系统异常"),

    // 认证与账户
    USERNAME_OR_PASSWORD_ERROR(2001, "用户名或密码错误"),
    ACCOUNT_DISABLED(2002, "账号已被禁用"),
    USERNAME_EXISTS(2003, "用户名已存在"),
    PHONE_EXISTS(2004, "手机号已被注册"),

    // 业务模块
    RESOURCE_HAS_SLOTS(3001, "该资源下已有排期场次,无法删除,可改为下架"),
    SLOT_NOT_BOOKABLE(3002, "该场次当前不可预约"),
    SLOT_FULL(3003, "该场次已满员"),
    LEVEL_NOT_ENOUGH(3004, "该场次仅VIP会员可约"),
    GOLD_COACH_FORBIDDEN(3005, "金牌教练课程仅VIP会员可约"),
    ADVANCE_LIMIT(3006, "超出可预约提前期,升级VIP可预约更早场次"),
    ACTIVE_ORDERS_LIMIT(3007, "进行中的预约数已达等级上限"),
    MEMBER_TIME_CONFLICT(3008, "您在该时段已有其他预约"),
    DUPLICATE_BOOKING(3009, "您已预约该场次,请勿重复预约"),
    INSUFFICIENT_BALANCE(3010, "账户余额不足,请先充值"),
    BOOKING_NOT_FOUND(3011, "预约单不存在"),
    BOOKING_STATUS_ERROR(3012, "预约单当前状态不支持该操作"),
    CANCEL_DEADLINE_PASSED(3013, "已超过取消截止时间,请联系教练处理");

    private final int code;
    private final String message;
}
