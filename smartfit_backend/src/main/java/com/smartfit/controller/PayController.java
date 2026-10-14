package com.smartfit.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.stp.StpUtil;
import com.alipay.api.AlipayApiException;
import com.alipay.api.internal.util.AlipaySignature;
import com.smartfit.common.result.Result;
import com.smartfit.common.log.Log;
import com.smartfit.service.PayService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 支付:充值/VIP购买(会员) + 查单轮询 + 支付宝异步通知
 */
@RestController
@RequestMapping("/pay")
@RequiredArgsConstructor
public class PayController {

    private final PayService payService;

    @Value("${alipay.alipay-public-key}")
    private String alipayPublicKey;

    /** 充值档位(前端展示) */
    @GetMapping("/recharge-tiers")
    public Result<Map<String, Double>> tiers() {
        Map<String, Double> out = new HashMap<>();
        payService.rechargeTiers().forEach((k, v) -> out.put(String.valueOf(k), v));
        return Result.ok(out);
    }

    /** VIP套餐(前端展示) */
    @GetMapping("/vip-plans")
    public Result<List<PayService.VipPlan>> plans() {
        return Result.ok(PayService.VIP_PLANS);
    }

    /** 充值下单:{amount, channel: PAGE网页|QR扫码(默认QR)} */
    @SaCheckRole("member")
    @Log(module = "支付", action = "充值下单")
    @PostMapping("/recharge")
    public Result<Map<String, Object>> recharge(@RequestBody RechargeBody body) {
        return Result.ok(payService.createRechargeOrder(
                StpUtil.getLoginIdAsLong(),
                new BigDecimal(String.valueOf(body.amount())),
                body.channel() == null ? "QR" : body.channel()));
    }

    /** VIP购买下单:{plan: MONTH/QUARTER/YEAR, channel} */
    @SaCheckRole("member")
    @Log(module = "支付", action = "VIP购买下单")
    @PostMapping("/vip")
    public Result<Map<String, Object>> vip(@RequestBody VipBody body) {
        return Result.ok(payService.createVipOrder(StpUtil.getLoginIdAsLong(),
                body.plan(),
                body.channel() == null ? "QR" : body.channel()));
    }

    /** 前端轮询查单:已支付自动幂等到账 */
    @SaCheckRole("member")
    @GetMapping("/query")
    public Result<Map<String, Object>> query(@RequestParam String outTradeNo) {
        return Result.ok(payService.queryOrder(StpUtil.getLoginIdAsLong(), outTradeNo));
    }

    /**
     * 支付宝异步通知(验签→幂等到账→返回success)
     * 本地无公网时不会被调用,部署后配置 notify-url 即启用,与轮询双保险
     */
    @PostMapping("/notify")
    public String notify(HttpServletRequest request) {
        try {
            Map<String, String> params = new HashMap<>();
            request.getParameterMap().forEach((k, v) -> params.put(k, String.join(",", v)));
            if (!AlipaySignature.rsaCheckV1(params, alipayPublicKey, "UTF-8", "RSA2")) {
                return "fail";
            }
            if ("TRADE_SUCCESS".equals(params.get("trade_status"))
                    || "TRADE_FINISHED".equals(params.get("trade_status"))) {
                payService.settle(params.get("out_trade_no"));
            }
            return "success";
        } catch (AlipayApiException e) {
            return "fail";
        }
    }

    public record RechargeBody(java.math.BigDecimal amount, String channel) {}

    public record VipBody(String plan, String channel) {}
}
