package com.example.shop.modules.aftersale;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.shop.common.BizException;
import com.example.shop.common.PageResult;
import com.example.shop.common.enums.AfterSaleStatus;
import com.example.shop.common.enums.AfterSaleType;
import com.example.shop.common.enums.OrderStatus;
import com.example.shop.common.enums.RoleEnum;
import com.example.shop.modules.aftersale.dto.AfterSaleApplyRequest;
import com.example.shop.modules.aftersale.dto.AfterSaleAuditRequest;
import com.example.shop.modules.aftersale.entity.AfterSale;
import com.example.shop.modules.aftersale.entity.Refund;
import com.example.shop.modules.aftersale.mapper.AfterSaleMapper;
import com.example.shop.modules.aftersale.mapper.RefundMapper;
import com.example.shop.modules.log.OperationLogService;
import com.example.shop.modules.order.OrderService;
import com.example.shop.modules.order.OrderStateMachine;
import com.example.shop.modules.order.entity.OrderInfo;
import com.example.shop.modules.order.entity.OrderItem;
import com.example.shop.modules.order.mapper.OrderItemMapper;
import com.example.shop.modules.pay.entity.Payment;
import com.example.shop.modules.pay.mapper.PaymentMapper;
import com.example.shop.modules.product.mapper.ProductSkuMapper;
import com.example.shop.security.LoginUser;
import com.example.shop.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class AfterSaleService {

    private final AfterSaleMapper afterSaleMapper;
    private final RefundMapper refundMapper;
    private final OrderService orderService;
    private final OrderStateMachine stateMachine;
    private final OrderItemMapper orderItemMapper;
    private final ProductSkuMapper productSkuMapper;
    private final PaymentMapper paymentMapper;
    private final OperationLogService operationLogService;

    public AfterSaleService(AfterSaleMapper afterSaleMapper, RefundMapper refundMapper,
                            OrderService orderService, OrderStateMachine stateMachine,
                            OrderItemMapper orderItemMapper, ProductSkuMapper productSkuMapper,
                            PaymentMapper paymentMapper, OperationLogService operationLogService) {
        this.afterSaleMapper = afterSaleMapper;
        this.refundMapper = refundMapper;
        this.orderService = orderService;
        this.stateMachine = stateMachine;
        this.orderItemMapper = orderItemMapper;
        this.productSkuMapper = productSkuMapper;
        this.paymentMapper = paymentMapper;
        this.operationLogService = operationLogService;
    }

    /**
     * 发起售后申请：校验订单状态与类型匹配、金额上限、进行中售后唯一性。
     */
    @Transactional
    public Map<String, Object> apply(String orderNo, AfterSaleApplyRequest req) {
        LoginUser user = SecurityUtils.current();
        SecurityUtils.requireRole(RoleEnum.USER);
        OrderInfo order = orderService.requireOrder(orderNo);
        if (!order.getUserId().equals(user.id())) {
            throw new BizException(403, "无权操作他人订单");
        }
        OrderStatus status = OrderStatus.valueOf(order.getStatus());
        if (!OrderStatus.canApplyAfterSale(status)) {
            throw new BizException(400, "当前订单状态不支持售后申请");
        }
        AfterSaleType type = parseType(req.getType());
        boolean unshipped = status == OrderStatus.PAID || status == OrderStatus.PENDING_SHIPMENT;
        if (type == AfterSaleType.RETURN_REFUND && unshipped) {
            throw new BizException(400, "未发货订单请申请仅退款");
        }
        if (type == AfterSaleType.REFUND && !unshipped) {
            throw new BizException(400, "已发货订单请申请退货退款");
        }
        if (afterSaleMapper.countActiveByOrder(orderNo) > 0) {
            throw new BizException(400, "该订单已有进行中的售后单");
        }
        BigDecimal refunded = afterSaleMapper.sumRefunded(orderNo);
        BigDecimal remain = order.getPayAmount().subtract(refunded);
        BigDecimal amount = req.getAmount() != null ? req.getAmount() : remain;
        if (amount.compareTo(BigDecimal.ZERO) <= 0 || amount.compareTo(remain) > 0) {
            throw new BizException(400, "退款金额必须在 0 至可退余额（" + remain + "）之间");
        }
        if (!StringUtils.hasText(req.getReason())) {
            throw new BizException(400, "请填写申请原因");
        }

        AfterSale afterSale = new AfterSale();
        afterSale.setAsNo(genAsNo());
        afterSale.setOrderNo(orderNo);
        afterSale.setUserId(user.id());
        afterSale.setType(type.name());
        afterSale.setReason(req.getReason());
        afterSale.setDescription(req.getDescription());
        afterSale.setVoucherImages(req.getVoucherImages());
        afterSale.setAmount(amount);
        afterSale.setStatus(AfterSaleStatus.PENDING.name());
        afterSale.setPreStatus(order.getStatus());
        afterSale.setVersion(0);
        afterSaleMapper.insert(afterSale);

        stateMachine.transition(order, OrderStatus.AFTER_SALE, user.id(), user.username(),
                "发起售后申请 " + afterSale.getAsNo(),
                uw -> uw.set(OrderInfo::getPreStatus, status.name()));

        operationLogService.log(user.id(), user.username(), "AFTERSALE_APPLY", "after_sale",
                afterSale.getAsNo(), type.name() + " " + amount, null);
        return view(afterSale);
    }

    /**
     * 商家审核：通过（仅退款立即执行退款并完结；退货退款等待买家寄回）或驳回（订单恢复原状态）。
     */
    @Transactional
    public Map<String, Object> audit(String asNo, AfterSaleAuditRequest req) {
        LoginUser user = SecurityUtils.current();
        SecurityUtils.requireRole(RoleEnum.MERCHANT);
        AfterSale afterSale = requireAs(asNo);
        orderService.assertOrderVisible(orderService.requireOrder(afterSale.getOrderNo()));
        if (!AfterSaleStatus.PENDING.name().equals(afterSale.getStatus())) {
            throw new BizException(400, "售后单不在待审核状态");
        }
        boolean approve = Boolean.TRUE.equals(req.getApprove());
        String remark = req.getRemark() != null ? req.getRemark() : (approve ? "审核通过" : "审核驳回");

        AfterSaleStatus to = approve ? AfterSaleStatus.APPROVED : AfterSaleStatus.REJECTED;
        int rows = afterSaleMapper.update(null, new LambdaUpdateWrapper<AfterSale>()
                .eq(AfterSale::getId, afterSale.getId())
                .eq(AfterSale::getStatus, AfterSaleStatus.PENDING.name())
                .eq(AfterSale::getVersion, afterSale.getVersion())
                .set(AfterSale::getStatus, to.name())
                .set(AfterSale::getAuditRemark, remark)
                .set(AfterSale::getAuditorId, user.id())
                .set(AfterSale::getAuditedAt, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (rows == 0) {
            throw new BizException(409, "售后单已被处理，请刷新");
        }
        afterSale.setStatus(to.name());
        afterSale.setVersion(afterSale.getVersion() + 1);

        OrderInfo order = orderService.requireOrder(afterSale.getOrderNo());
        if (approve) {
            if (afterSale.getType().equals(AfterSaleType.REFUND.name())) {
                finishRefund(afterSale, order, user, "仅退款审核通过，即时退款");
            }
            // 退货退款：保持 APPROVED，等待买家寄回
        } else {
            restoreOrder(order, user, "售后驳回：" + remark);
        }
        operationLogService.log(user.id(), user.username(), "AFTERSALE_AUDIT", "after_sale", asNo,
                (approve ? "通过" : "驳回") + "：" + remark, null);
        return view(requireAs(asNo));
    }

    /**
     * 买家撤销申请：待审核状态可撤销，订单恢复原状态。
     */
    @Transactional
    public Map<String, Object> cancel(String asNo) {
        LoginUser user = SecurityUtils.current();
        SecurityUtils.requireRole(RoleEnum.USER);
        AfterSale afterSale = requireAs(asNo);
        if (!afterSale.getUserId().equals(user.id())) {
            throw new BizException(403, "无权操作他人售后单");
        }
        if (!AfterSaleStatus.PENDING.name().equals(afterSale.getStatus())) {
            throw new BizException(400, "仅待审核状态可撤销");
        }
        int rows = afterSaleMapper.update(null, new LambdaUpdateWrapper<AfterSale>()
                .eq(AfterSale::getId, afterSale.getId())
                .eq(AfterSale::getStatus, AfterSaleStatus.PENDING.name())
                .set(AfterSale::getStatus, AfterSaleStatus.CANCELLED.name())
                .setSql("version = version + 1"));
        if (rows == 0) {
            throw new BizException(409, "售后单已被处理，请刷新");
        }
        restoreOrder(orderService.requireOrder(afterSale.getOrderNo()), user, "买家撤销售后申请");
        return view(requireAs(asNo));
    }

    /**
     * 买家寄回退货：APPROVED（退货退款）→ RETURNING。
     */
    @Transactional
    public Map<String, Object> returnShip(String asNo, String trackingNo) {
        LoginUser user = SecurityUtils.current();
        SecurityUtils.requireRole(RoleEnum.USER);
        AfterSale afterSale = requireAs(asNo);
        if (!afterSale.getUserId().equals(user.id())) {
            throw new BizException(403, "无权操作他人售后单");
        }
        if (!AfterSaleStatus.APPROVED.name().equals(afterSale.getStatus())
                || !AfterSaleType.RETURN_REFUND.name().equals(afterSale.getType())) {
            throw new BizException(400, "售后单不在待寄回状态");
        }
        String extra = StringUtils.hasText(trackingNo) ? "，退回运单号 " + trackingNo : "";
        int rows = afterSaleMapper.update(null, new LambdaUpdateWrapper<AfterSale>()
                .eq(AfterSale::getId, afterSale.getId())
                .eq(AfterSale::getStatus, AfterSaleStatus.APPROVED.name())
                .set(AfterSale::getStatus, AfterSaleStatus.RETURNING.name())
                .set(AfterSale::getDescription, afterSale.getDescription() == null
                        ? ("买家已寄回" + extra) : afterSale.getDescription() + "；买家已寄回" + extra)
                .setSql("version = version + 1"));
        if (rows == 0) {
            throw new BizException(409, "售后单状态已变化，请刷新");
        }
        return view(requireAs(asNo));
    }

    /**
     * 商家确认收到退货：退款执行、回补库存、订单关闭为已完成。
     */
    @Transactional
    public Map<String, Object> returnConfirm(String asNo) {
        LoginUser user = SecurityUtils.current();
        SecurityUtils.requireRole(RoleEnum.MERCHANT);
        AfterSale afterSale = requireAs(asNo);
        orderService.assertOrderVisible(orderService.requireOrder(afterSale.getOrderNo()));
        if (!AfterSaleStatus.RETURNING.name().equals(afterSale.getStatus())) {
            throw new BizException(400, "售后单不在待确认收货状态");
        }
        OrderInfo order = orderService.requireOrder(afterSale.getOrderNo());
        finishRefund(afterSale, order, user, "退货退款：商家确认收货");
        operationLogService.log(user.id(), user.username(), "AFTERSALE_RETURN_CONFIRM", "after_sale",
                asNo, "确认收到退货", null);
        return view(requireAs(asNo));
    }

    public Map<String, Object> detail(String asNo) {
        AfterSale afterSale = requireAs(asNo);
        assertVisible(afterSale);
        return view(afterSale);
    }

    public PageResult<Map<String, Object>> page(int page, int size, String status) {
        LoginUser user = SecurityUtils.current();
        LambdaQueryWrapper<AfterSale> qw = new LambdaQueryWrapper<>();
        if (user.role() == RoleEnum.USER) {
            qw.eq(AfterSale::getUserId, user.id());
        } else if (user.role() == RoleEnum.MERCHANT) {
            qw.inSql(AfterSale::getOrderNo,
                    "SELECT oi.order_no FROM order_item oi JOIN product p ON p.id = oi.product_id "
                            + "WHERE p.merchant_id = " + user.id());
        }
        if (StringUtils.hasText(status)) {
            qw.eq(AfterSale::getStatus, status);
        }
        qw.orderByDesc(AfterSale::getId);
        Page<AfterSale> p = afterSaleMapper.selectPage(new Page<>(page, size), qw);
        return new PageResult<>(p.getTotal(), p.getCurrent(), p.getSize(),
                p.getRecords().stream().map(this::view).toList());
    }

    public AfterSale requireAs(String asNo) {
        AfterSale afterSale = afterSaleMapper.selectOne(
                new LambdaQueryWrapper<AfterSale>().eq(AfterSale::getAsNo, asNo));
        if (afterSale == null) {
            throw new BizException(404, "售后单不存在");
        }
        return afterSale;
    }

    private void assertVisible(AfterSale afterSale) {
        LoginUser user = SecurityUtils.current();
        if (user.role() == RoleEnum.USER && !afterSale.getUserId().equals(user.id())) {
            throw new BizException(403, "无权访问他人售后单");
        }
        if (user.role() == RoleEnum.MERCHANT) {
            orderService.assertOrderVisible(orderService.requireOrder(afterSale.getOrderNo()));
        }
    }

    /**
     * 完结退款：退款流水（幂等）+ 订单退款金额冗余 + 库存回补 + 订单关闭。
     */
    private void finishRefund(AfterSale afterSale, OrderInfo order, LoginUser operator, String remark) {
        int rows = afterSaleMapper.update(null, new LambdaUpdateWrapper<AfterSale>()
                .eq(AfterSale::getId, afterSale.getId())
                .eq(AfterSale::getStatus, afterSale.getStatus())
                .set(AfterSale::getStatus, AfterSaleStatus.FINISHED.name())
                .set(AfterSale::getFinishedAt, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (rows == 0) {
            throw new BizException(409, "售后单已被处理，请刷新");
        }

        executeRefund(afterSale, order);

        // 库存回补：未发货（预占已转实扣）与退货（实物回库）均回补可售库存
        for (OrderItem item : orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderNo, order.getOrderNo()))) {
            productSkuMapper.restoreStock(item.getSkuId(), item.getQuantity());
        }

        // 关闭订单：未发货退款 → 已取消；已发货退货 → 已完成
        OrderStatus preStatus = OrderStatus.valueOf(afterSale.getPreStatus());
        OrderStatus closeTo = (preStatus == OrderStatus.PAID || preStatus == OrderStatus.PENDING_SHIPMENT)
                ? OrderStatus.CANCELLED : OrderStatus.COMPLETED;
        stateMachine.transition(order, closeTo, operator.id(), operator.username(), remark, uw -> {
            if (closeTo == OrderStatus.CANCELLED) {
                uw.set(OrderInfo::getCancelledAt, LocalDateTime.now())
                        .set(OrderInfo::getCancelReason, "售后退款关闭");
            } else {
                uw.set(OrderInfo::getCompletedAt, LocalDateTime.now());
            }
            uw.set(OrderInfo::getPreStatus, (String) null);
        });
    }

    /**
     * 执行退款：refund_no 由售后单号派生，唯一键保证幂等。
     */
    private void executeRefund(AfterSale afterSale, OrderInfo order) {
        String refundNo = "RF" + afterSale.getAsNo();
        Refund exist = refundMapper.selectOne(
                new LambdaQueryWrapper<Refund>().eq(Refund::getRefundNo, refundNo));
        if (exist != null) {
            return;
        }
        Payment payment = paymentMapper.selectOne(new LambdaQueryWrapper<Payment>()
                .eq(Payment::getOrderNo, order.getOrderNo())
                .eq(Payment::getStatus, "SUCCESS")
                .orderByDesc(Payment::getId).last("LIMIT 1"));

        Refund refund = new Refund();
        refund.setRefundNo(refundNo);
        refund.setAsNo(afterSale.getAsNo());
        refund.setOrderNo(order.getOrderNo());
        refund.setUserId(afterSale.getUserId());
        refund.setAmount(afterSale.getAmount());
        refund.setChannel(payment != null ? payment.getChannel() : "MOCK_WECHAT");
        refund.setStatus("SUCCESS");
        refund.setRefundedAt(LocalDateTime.now());
        try {
            refundMapper.insert(refund);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            return; // 并发下重复执行，直接视为成功
        }
        // 冗余退款金额到订单主表（净销售额口径）
        refundMapper.increaseOrderRefund(order.getOrderNo(), afterSale.getAmount());
    }

    private void restoreOrder(OrderInfo order, LoginUser operator, String remark) {
        OrderStatus preStatus = OrderStatus.valueOf(order.getPreStatus());
        stateMachine.transition(order, preStatus, operator.id(), operator.username(), remark,
                uw -> uw.set(OrderInfo::getPreStatus, (String) null));
    }

    private AfterSaleType parseType(String type) {
        try {
            return AfterSaleType.valueOf(type);
        } catch (Exception e) {
            throw new BizException(400, "售后类型必须为 REFUND 或 RETURN_REFUND");
        }
    }

    private String genAsNo() {
        return "AS" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + ThreadLocalRandom.current().nextInt(1000, 9999);
    }

    private Map<String, Object> view(AfterSale a) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("asNo", a.getAsNo());
        map.put("orderNo", a.getOrderNo());
        map.put("type", a.getType());
        map.put("reason", a.getReason());
        map.put("description", a.getDescription());
        map.put("voucherImages", a.getVoucherImages());
        map.put("amount", a.getAmount());
        map.put("status", a.getStatus());
        map.put("preStatus", a.getPreStatus());
        map.put("auditRemark", a.getAuditRemark());
        map.put("createdAt", a.getCreatedAt());
        map.put("auditedAt", a.getAuditedAt());
        map.put("finishedAt", a.getFinishedAt());
        BigDecimal refunded = afterSaleMapper.sumRefunded(a.getOrderNo());
        map.put("orderRefundedAmount", refunded);
        return map;
    }
}
