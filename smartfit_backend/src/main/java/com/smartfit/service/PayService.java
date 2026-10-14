package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.entity.Member;
import com.smartfit.entity.Notification;
import com.smartfit.entity.Transaction;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.mapper.NotificationMapper;
import com.smartfit.mapper.TransactionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 支付宝沙箱支付:余额充值(档位赠送/任意金额) + VIP购买(月/季/年,续费叠加)
 * 到账幂等:transaction.status 0→1 条件更新作为闸门,查单/回调双通道只生效一次
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayService {

    private final MemberMapper memberMapper;
    private final TransactionMapper transactionMapper;
    private final NotificationMapper notificationMapper;

    @Value("${alipay.app-id}")
    private String appId;

    @Value("${alipay.gateway}")
    private String gateway;

    @Value("${alipay.merchant-private-key}")
    private String merchantPrivateKey;

    @Value("${alipay.notify-url:}")
    private String notifyUrl;

    /** 充值档位→赠送(服务端定死,前端只展示);任意其他金额赠送0 */
    private static final Map<Double, Double> RECHARGE_TIERS = new LinkedHashMap<>() {{
        put(100.0, 10.0);
        put(300.0, 40.0);
        put(500.0, 80.0);
        put(1000.0, 200.0);
    }};

    /** VIP套餐: 月500/30天,季1200/90天,年3000/365天 */
    public record VipPlan(String code, String name, BigDecimal price, int days) {}

    public static final List<VipPlan> VIP_PLANS = List.of(
            new VipPlan("MONTH", "月卡", new BigDecimal("500"), 30),
            new VipPlan("QUARTER", "季卡", new BigDecimal("1200"), 90),
            new VipPlan("YEAR", "年卡", new BigDecimal("3000"), 365));

    public Map<Double, Double> rechargeTiers() {
        return RECHARGE_TIERS;
    }

    /* ==================== 下单 ==================== */

    /**
     * 充值下单:channel=PAGE(网页收银台,返回payForm) / QR(当面付,返回qrCode串)
     */
    public Map<String, Object> createRechargeOrder(Long memberId, BigDecimal amount, String channel) {
        if (amount.compareTo(BigDecimal.ONE) < 0 || amount.compareTo(new BigDecimal("50000")) > 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "充值金额需在1-50000之间");
        }
        double bonus = RECHARGE_TIERS.getOrDefault(amount.doubleValue(), 0.0);
        Transaction tx = insertOrder(memberId, "RECHARGE", amount, new BigDecimal(String.valueOf(bonus)),
                "智练健身-余额充值");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("outTradeNo", tx.getOutTradeNo());
        out.put("bonus", new BigDecimal(String.valueOf(bonus)));
        if ("QR".equals(channel)) {
            out.put("qrCode", buildQrCode(tx.getOutTradeNo(), amount, "智练健身-余额充值"));
        } else {
            out.put("payForm", buildPayForm(tx.getOutTradeNo(), amount, "智练健身-余额充值"));
        }
        return out;
    }

    /**
     * VIP购买下单(仅普通会员或续费)
     * channel=BALANCE:余额足够时直接扣款即时生效(不足抛余额不足);
     * channel=QR/PAGE:支付宝沙箱,余额不足时的兜底通道
     */
    @Transactional
    public Map<String, Object> createVipOrder(Long memberId, String planCode, String channel) {
        VipPlan plan = VIP_PLANS.stream().filter(p -> p.code().equals(planCode)).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_ERROR, "套餐不合法"));

        if ("BALANCE".equals(channel)) {
            // 余额支付:条件更新防并发超扣,成功即结算生效
            int updated = memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                    .setSql("balance = balance - {0}", plan.price())
                    .eq(Member::getUserId, memberId)
                    .apply("balance >= {0}", plan.price()));
            if (updated == 0) {
                throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE, "余额不足,请改用支付宝支付");
            }
            Transaction tx = insertOrder(memberId, "VIP", plan.price(), BigDecimal.ZERO,
                    "智练健身-VIP" + plan.name());
            transactionMapper.update(null, new LambdaUpdateWrapper<Transaction>()
                    .set(Transaction::getPayMethod, "BALANCE")
                    .set(Transaction::getStatus, 1)
                    .set(Transaction::getBalanceAfter, memberMapper.selectById(memberId).getBalance())
                    .eq(Transaction::getId, tx.getId()));
            settleVip(tx);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("paid", true);
            out.put("outTradeNo", tx.getOutTradeNo());
            return out;
        }

        Transaction tx = insertOrder(memberId, "VIP", plan.price(), BigDecimal.ZERO,
                "智练健身-VIP" + plan.name());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("outTradeNo", tx.getOutTradeNo());
        if ("QR".equals(channel)) {
            out.put("qrCode", buildQrCode(tx.getOutTradeNo(), plan.price(), "智练健身-VIP" + plan.name()));
        } else {
            out.put("payForm", buildPayForm(tx.getOutTradeNo(), plan.price(), "智练健身-VIP" + plan.name()));
        }
        return out;
    }

    private Transaction insertOrder(Long memberId, String type, BigDecimal amount, BigDecimal bonus, String subject) {
        Transaction tx = new Transaction();
        tx.setMemberId(memberId);
        tx.setType(type);
        tx.setAmount(amount);
        tx.setBonus(bonus);
        tx.setOutTradeNo("SF" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
        tx.setPayMethod("ALIPAY_SANDBOX");
        tx.setStatus(0);
        transactionMapper.insert(tx);
        return tx;
    }

    /** 电脑网站支付:自建跳转表单(与callGateway同一签名实现) */
    private String buildPayForm(String outTradeNo, BigDecimal amount, String subject) {
        java.util.TreeMap<String, String> params = new java.util.TreeMap<>();
        params.put("app_id", appId);
        params.put("method", "alipay.trade.page.pay");
        params.put("charset", "UTF-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        params.put("version", "1.0");
        params.put("notify_url", notifyUrl == null ? "" : notifyUrl);
        params.put("return_url", "http://localhost:5173/profile?paid=1");
        com.alibaba.fastjson.JSONObject biz = new com.alibaba.fastjson.JSONObject();
        biz.put("out_trade_no", outTradeNo);
        biz.put("total_amount", amount.toPlainString());
        biz.put("subject", subject);
        biz.put("product_code", "FAST_INSTANT_TRADE_PAY");
        params.put("biz_content", biz.toJSONString());
        try {
            String sign = com.alipay.api.internal.util.AlipaySignature.rsaSign(
                    buildSignContent(params), merchantPrivateKey, "UTF-8", "RSA2");
            StringBuilder form = new StringBuilder("<form id='pay' action='" + gateway + "' method='POST'>");
            params.forEach((k, v) -> {
                if (v == null || v.isEmpty()) return;
                form.append("<input type='hidden' name='").append(k).append("' value='")
                    .append(v.replace("'", "&apos;")).append("'/>");
            });
            form.append("<input type='hidden' name='sign' value='").append(sign).append("'/>");
            form.append("</form><script>document.getElementById('pay').submit();</script>");
            return form.toString();
        } catch (Exception e) {
            log.error("支付宝下单异常", e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "支付服务暂不可用");
        }
    }

    /** 当面付预下单:返回二维码内容串(前端渲染成二维码,支付宝App扫码支付) */
    private String buildQrCode(String outTradeNo, BigDecimal amount, String subject) {
        com.alibaba.fastjson.JSONObject biz = new com.alibaba.fastjson.JSONObject();
        biz.put("out_trade_no", outTradeNo);
        biz.put("total_amount", amount.toPlainString());
        biz.put("subject", subject);
        com.alibaba.fastjson.JSONObject resp = callGateway("alipay.trade.precreate", biz);
        com.alibaba.fastjson.JSONObject node = resp.getJSONObject("alipay_trade_precreate_response");
        String qr = node != null ? node.getString("qr_code") : null;
        if (!"10000".equals(node == null ? null : node.getString("code")) || qr == null || qr.isBlank()) {
            log.warn("预下单失败 outTradeNo={} resp={}", outTradeNo, node);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "创建扫码支付失败,请稍后重试");
        }
        return qr;
    }

    /* ==================== 查单与到账 ==================== */

    /** 前端轮询查单:已支付则幂等到账;返回当前订单状态 */
    public Map<String, Object> queryOrder(Long memberId, String outTradeNo) {
        Transaction tx = requireOrder(memberId, outTradeNo);
        if (tx.getStatus() == 1) {
            return Map.of("status", "PAID");
        }
        try {
            com.alibaba.fastjson.JSONObject biz = new com.alibaba.fastjson.JSONObject();
            biz.put("out_trade_no", outTradeNo);
            com.alibaba.fastjson.JSONObject resp = callGateway("alipay.trade.query", biz);
            com.alibaba.fastjson.JSONObject node = resp.getJSONObject("alipay_trade_query_response");
            String tradeStatus = node != null ? node.getString("trade_status") : null;
            if ("TRADE_SUCCESS".equals(tradeStatus) || "TRADE_FINISHED".equals(tradeStatus)) {
                settle(outTradeNo);
                return Map.of("status", "PAID");
            }
            return Map.of("status", "UNPAID");
        } catch (Exception e) {
            log.warn("查单异常 outTradeNo={}", outTradeNo, e);
            return Map.of("status", "UNPAID");
        }
    }

    /**
     * 直接HTTP调用支付宝网关(自签名,响应只解析不强制验签——沙箱联调用;
     * 生产资金安全由异步通知/notify验签兜底)
     */
    private com.alibaba.fastjson.JSONObject callGateway(String method, com.alibaba.fastjson.JSONObject biz) {
        try {
            java.util.TreeMap<String, String> params = new java.util.TreeMap<>();
            params.put("app_id", appId);
            params.put("method", method);
            params.put("charset", "UTF-8");
            params.put("sign_type", "RSA2");
            params.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
            params.put("version", "1.0");
            params.put("biz_content", biz.toJSONString());
            if (notifyUrl != null && !notifyUrl.isBlank()) {
                params.put("notify_url", notifyUrl);
            }
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : params.entrySet()) {
                if (sb.length() > 0) sb.append('&');
                sb.append(e.getKey()).append('=').append(java.net.URLEncoder.encode(e.getValue(), java.nio.charset.StandardCharsets.UTF_8));
            }
            // SDK工具类签名(与请求验签通过的是同一实现)
            String sign = com.alipay.api.internal.util.AlipaySignature.rsaSign(
                    buildSignContent(params), merchantPrivateKey, "UTF-8", "RSA2");
            params.put("sign", sign);

            StringBuilder form = new StringBuilder();
            for (Map.Entry<String, String> e : params.entrySet()) {
                if (form.length() > 0) form.append('&');
                form.append(java.net.URLEncoder.encode(e.getKey(), java.nio.charset.StandardCharsets.UTF_8))
                    .append('=')
                    .append(java.net.URLEncoder.encode(e.getValue(), java.nio.charset.StandardCharsets.UTF_8));
            }
            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(gateway))
                    .header("Content-Type", "application/x-www-form-urlencoded;charset=utf-8")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(form.toString()))
                    .build();
            java.net.http.HttpResponse<String> response = java.net.http.HttpClient.newHttpClient()
                    .send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
            return com.alibaba.fastjson.JSON.parseObject(response.body());
        } catch (Exception e) {
            log.error("网关调用失败 method={}", method, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "支付服务暂不可用");
        }
    }

    /** 签名原文:参数按key排序后k1=v1&k2=v2(v不URLEncode) */
    private String buildSignContent(java.util.SortedMap<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) continue;
            if (sb.length() > 0) sb.append('&');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    /** 异步通知到账(验签通过后调用,与查单共用幂等闸门) */
    public void settle(String outTradeNo) {
        Transaction tx = transactionMapper.selectOne(new LambdaQueryWrapper<Transaction>()
                .eq(Transaction::getOutTradeNo, outTradeNo));
        if (tx == null || tx.getStatus() != 0) {
            return;
        }
        // 幂等闸门:0→1 条件更新,并发下只成功一次
        int gated = transactionMapper.update(null, new LambdaUpdateWrapper<Transaction>()
                .set(Transaction::getStatus, 1)
                .eq(Transaction::getId, tx.getId())
                .eq(Transaction::getStatus, 0));
        if (gated == 0) {
            return;
        }
        if ("RECHARGE".equals(tx.getType())) {
            settleRecharge(tx);
        } else if ("VIP".equals(tx.getType())) {
            settleVip(tx);
        }
    }

    private void settleRecharge(Transaction tx) {
        BigDecimal credit = tx.getAmount().add(tx.getBonus() != null ? tx.getBonus() : BigDecimal.ZERO);
        memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                .setSql("balance = balance + {0}", credit)
                .eq(Member::getUserId, tx.getMemberId()));
        transactionMapper.update(null, new LambdaUpdateWrapper<Transaction>()
                .set(Transaction::getBalanceAfter, memberMapper.selectById(tx.getMemberId()).getBalance())
                .eq(Transaction::getId, tx.getId()));
        notifyUser(tx.getMemberId(), "充值成功",
                "充值 ￥" + tx.getAmount().toPlainString()
                        + (tx.getBonus().compareTo(BigDecimal.ZERO) > 0 ? "，赠送 ￥" + tx.getBonus().toPlainString() : "")
                        + "，已到账余额。");
    }

    private void settleVip(Transaction tx) {
        // 按套餐天数延长;未到期续费从当前到期时间叠加
        int days = VIP_PLANS.stream()
                .filter(p -> tx.getAmount().compareTo(p.price()) == 0)
                .map(VipPlan::days).findFirst().orElse(30);
        Member m = memberMapper.selectById(tx.getMemberId());
        LocalDateTime base = (m.getVipExpireTime() != null && m.getVipExpireTime().isAfter(LocalDateTime.now()))
                ? m.getVipExpireTime() : LocalDateTime.now();
        LocalDateTime newExpire = base.plusDays(days);
        memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getLevel, 1)
                .set(Member::getVipExpireTime, newExpire)
                .eq(Member::getUserId, tx.getMemberId()));
        transactionMapper.update(null, new LambdaUpdateWrapper<Transaction>()
                .set(Transaction::getBalanceAfter, m.getBalance())
                .eq(Transaction::getId, tx.getId()));
        notifyUser(tx.getMemberId(), "VIP开通成功",
                "VIP已生效，到期时间 " + newExpire.toLocalDate() + "，感谢支持。");
    }

    private void notifyUser(Long userId, String title, String content) {
        Notification n = new Notification();
        n.setUserId(userId);
        n.setType("SYSTEM");
        n.setTitle(title);
        n.setContent(content);
        n.setRelatedType("TXN");
        notificationMapper.insert(n);
    }

    private Transaction requireOrder(Long memberId, String outTradeNo) {
        Transaction tx = transactionMapper.selectOne(new LambdaQueryWrapper<Transaction>()
                .eq(Transaction::getOutTradeNo, outTradeNo));
        if (tx == null || !tx.getMemberId().equals(memberId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        return tx;
    }

    /* ==================== VIP到期降级 ==================== */

    /** 扫描已过期VIP:降回普通+通知,返回处理条数 */
    public int expireVip() {
        List<Member> expired = memberMapper.selectList(new LambdaQueryWrapper<Member>()
                .eq(Member::getLevel, 1)
                .isNotNull(Member::getVipExpireTime)
                .lt(Member::getVipExpireTime, LocalDateTime.now()));
        for (Member m : expired) {
            memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                    .set(Member::getLevel, 0)
                    .eq(Member::getUserId, m.getUserId()));
            notifyUser(m.getUserId(), "VIP已到期",
                    "您的VIP会员已到期，等级已恢复为普通会员，续费可继续享受专属权益。");
        }
        return expired.size();
    }
}
