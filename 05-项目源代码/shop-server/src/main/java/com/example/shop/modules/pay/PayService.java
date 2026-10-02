package com.example.shop.modules.pay;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.shop.common.BizException;
import com.example.shop.common.enums.OrderStatus;
import com.example.shop.common.enums.RoleEnum;
import com.example.shop.modules.log.OperationLogService;
import com.example.shop.modules.order.OrderStateMachine;
import com.example.shop.modules.order.entity.OrderInfo;
import com.example.shop.modules.order.entity.OrderItem;
import com.example.shop.modules.order.mapper.OrderItemMapper;
import com.example.shop.modules.order.mapper.OrderMapper;
import com.example.shop.modules.pay.entity.Payment;
import com.example.shop.modules.pay.mapper.PaymentMapper;
import com.example.shop.modules.product.mapper.ProductSkuMapper;
import com.example.shop.security.LoginUser;
import com.example.shop.security.SecurityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class PayService {

    private static final Logger log = LoggerFactory.getLogger(PayService.class);

    private final PaymentMapper paymentMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final ProductSkuMapper productSkuMapper;
    private final OrderStateMachine stateMachine;
    private final OperationLogService operationLogService;
    private final String callbackSecret;

    public PayService(PaymentMapper paymentMapper, OrderMapper orderMapper,
                      OrderItemMapper orderItemMapper, ProductSkuMapper productSkuMapper,
                      OrderStateMachine stateMachine, OperationLogService operationLogService,
                      @Value("${shop.pay.callback-secret}") String callbackSecret) {
        this.paymentMapper = paymentMapper;
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.productSkuMapper = productSkuMapper;
        this.stateMachine = stateMachine;
        this.operationLogService = operationLogService;
        this.callbackSecret = callbackSecret;
    }

    /**
     * 发起支付：生成（或复用）待支付支付单，返回模拟收银台参数。
     */
    @Transactional
    public Map<String, Object> createPayment(String orderNo, String channel) {
        LoginUser user = SecurityUtils.current();
        SecurityUtils.requireRole(RoleEnum.USER);
        OrderInfo order = requireOrder(orderNo);
        if (!order.getUserId().equals(user.id())) {
            throw new BizException(403, "无权操作他人订单");
        }
        if (!OrderStatus.PENDING_PAYMENT.name().equals(order.getStatus())) {
            throw new BizException(400, "订单不在待支付状态");
        }
        String ch = StringUtils.hasText(channel) ? channel : "MOCK_WECHAT";
        if (!ch.equals("MOCK_WECHAT") && !ch.equals("MOCK_ALIPAY")) {
            throw new BizException(400, "不支持的支付渠道");
        }

        // 同订单已存在待支付支付单则复用（幂等）
        Payment payment = paymentMapper.selectOne(new LambdaQueryWrapper<Payment>()
                .eq(Payment::getOrderNo, orderNo).eq(Payment::getStatus, "PENDING")
                .orderByDesc(Payment::getId).last("LIMIT 1"));
        if (payment == null) {
            payment = new Payment();
            // 首次支付用确定性单号；失败重付为每次尝试生成新流水号，避免与已 FAILED 流水撞 pay_no 唯一索引
            String payNo = "PAY" + orderNo;
            Long attempts = paymentMapper.selectCount(new LambdaQueryWrapper<Payment>()
                    .eq(Payment::getOrderNo, orderNo));
            if (attempts != null && attempts > 0) {
                payNo = payNo + "-R" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
            }
            payment.setPayNo(payNo);
            payment.setOrderNo(orderNo);
            payment.setUserId(user.id());
            payment.setChannel(ch);
            payment.setAmount(order.getPayAmount());
            payment.setStatus("PENDING");
            paymentMapper.insert(payment);
        }

        Map<String, Object> cashier = new HashMap<>();
        cashier.put("payNo", payment.getPayNo());
        cashier.put("orderNo", orderNo);
        cashier.put("amount", payment.getAmount());
        cashier.put("channel", payment.getChannel());
        cashier.put("cashierUrl", "/api/pay/mock-cashier?payNo=" + payment.getPayNo());
        cashier.put("expireSeconds", 1800);
        return cashier;
    }

    /**
     * 模拟网关回调：验签 + 按支付单号幂等 + 竞态保护（技术方案 6.2）。
     */
    @Transactional
    public void callback(Map<String, String> params) {
        String payNo = params.get("payNo");
        String sign = params.get("sign");
        if (!PaySignUtil.verify(params, callbackSecret, sign)) {
            throw new BizException(400, "回调验签失败");
        }
        String result = params.get("result");
        Payment payment = paymentMapper.selectOne(
                new LambdaQueryWrapper<Payment>().eq(Payment::getPayNo, payNo));
        if (payment == null) {
            throw new BizException(404, "支付单不存在");
        }
        boolean success = "SUCCESS".equals(result);
        int rows = paymentMapper.markResult(payNo, success ? "SUCCESS" : "FAILED",
                params.get("tradeNo"), success ? null : params.get("failReason"), LocalDateTime.now());
        if (rows == 0) {
            // 已处理过：重复回调直接忽略，保证幂等
            log.info("重复回调已忽略 payNo={}", payNo);
            return;
        }
        if (!success) {
            log.info("支付失败回调 payNo={} reason={}", payNo, params.get("failReason"));
            return;
        }

        OrderInfo order = requireOrder(payment.getOrderNo());
        try {
            stateMachine.transition(order, OrderStatus.PAID, null, "PAY_GATEWAY", "支付成功",
                    uw -> uw.set(OrderInfo::getPaidAt, LocalDateTime.now()));
        } catch (BizException e) {
            // 状态已变化（如已超时取消）：标记待人工处理，不回滚支付记录
            log.error("支付回调推进订单失败，待人工处理 payNo={} orderNo={} cause={}",
                    payNo, payment.getOrderNo(), e.getMessage());
            operationLogService.log(null, "PAY_GATEWAY", "PAY_CALLBACK_ANOMALY", "payment", payNo,
                    "订单状态异常：" + e.getMessage(), null);
            return;
        }
        // 预占转实扣 + 销量累计
        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderNo, order.getOrderNo()));
        for (OrderItem item : items) {
            productSkuMapper.deductStock(item.getSkuId(), item.getQuantity());
            productSkuMapper.addSales(item.getSkuId(), item.getQuantity());
        }
    }

    public Map<String, Object> query(String payNo) {
        Payment payment = paymentMapper.selectOne(
                new LambdaQueryWrapper<Payment>().eq(Payment::getPayNo, payNo));
        if (payment == null) {
            throw new BizException(404, "支付单不存在");
        }
        LoginUser user = SecurityUtils.current();
        if (user.role() == RoleEnum.USER && !payment.getUserId().equals(user.id())) {
            throw new BizException(403, "无权访问他人支付单");
        }
        Map<String, Object> map = new HashMap<>();
        map.put("payNo", payment.getPayNo());
        map.put("orderNo", payment.getOrderNo());
        map.put("amount", payment.getAmount());
        map.put("channel", payment.getChannel());
        map.put("status", payment.getStatus());
        map.put("tradeNo", payment.getTradeNo());
        map.put("failReason", payment.getFailReason());
        return map;
    }

    /**
     * 本地联调用：模拟收银台回调参数生成（真实网关由对方系统签名，此处供演示）。
     */
    public Map<String, String> buildMockCallback(String payNo, boolean success) {
        Map<String, String> params = new HashMap<>();
        Payment payment = paymentMapper.selectOne(new LambdaQueryWrapper<Payment>().eq(Payment::getPayNo, payNo));
        params.put("payNo", payNo);
        params.put("orderNo", payment != null ? payment.getOrderNo() : payNo.substring(3));
        params.put("result", success ? "SUCCESS" : "FAIL");
        params.put("tradeNo", success ? "MOCK" + UUID.randomUUID().toString().replace("-", "").substring(0, 20) : "");
        params.put("failReason", success ? "" : "余额不足");
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign", PaySignUtil.sign(params, callbackSecret));
        return params;
    }

    private OrderInfo requireOrder(String orderNo) {
        OrderInfo order = orderMapper.selectOne(
                new LambdaQueryWrapper<OrderInfo>().eq(OrderInfo::getOrderNo, orderNo));
        if (order == null) {
            throw new BizException(404, "订单不存在");
        }
        return order;
    }
}
