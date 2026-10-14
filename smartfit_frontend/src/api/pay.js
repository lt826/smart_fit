import request from './request'

/** 充值档位:{'100':10,...} */
export const getRechargeTiers = () => request.get('/pay/recharge-tiers')

/** VIP套餐 */
export const getVipPlans = () => request.get('/pay/vip-plans')

/** 充值下单 {amount, channel: QR扫码|PAGE网页} → {outTradeNo, qrCode|payForm, bonus} */
export const createRecharge = (amount, channel = 'QR') =>
  request.post('/pay/recharge', { amount, channel })

/** VIP购买下单 → {outTradeNo, qrCode|payForm} */
export const createVipOrder = (plan, channel = 'QR') =>
  request.post('/pay/vip', { plan, channel })

/** 轮询查单:{status:'PAID'|'UNPAID'} 已支付时后端自动幂等到账 */
export const queryPayOrder = outTradeNo =>
  request.get('/pay/query', { params: { outTradeNo } })
