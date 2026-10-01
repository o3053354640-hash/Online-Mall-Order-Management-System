package com.example.shop.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.shop.common.enums.OrderStatus;
import com.example.shop.modules.order.OrderStateMachine;
import com.example.shop.modules.order.entity.OrderInfo;
import com.example.shop.modules.order.entity.OrderStatusLog;
import com.example.shop.modules.order.mapper.OrderMapper;
import com.example.shop.modules.order.mapper.OrderStatusLogMapper;
import com.example.shop.modules.product.mapper.ProductSkuMapper;
import com.example.shop.modules.order.entity.OrderItem;
import com.example.shop.modules.order.mapper.OrderItemMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单超时处理：30 分钟未支付取消（释放预占）、10 天自动收货、7 天自动完成。
 */
@Component
public class OrderTimeoutJob {

    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutJob.class);

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final OrderStatusLogMapper statusLogMapper;
    private final ProductSkuMapper productSkuMapper;
    private final OrderStateMachine stateMachine;
    private final long unpaidTimeoutMinutes;
    private final long autoReceiveDays;
    private final long autoCompleteDays;

    public OrderTimeoutJob(OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                           OrderStatusLogMapper statusLogMapper, ProductSkuMapper productSkuMapper,
                           OrderStateMachine stateMachine,
                           @Value("${shop.order.unpaid-timeout-minutes}") long unpaidTimeoutMinutes,
                           @Value("${shop.order.auto-receive-days}") long autoReceiveDays,
                           @Value("${shop.order.auto-complete-days}") long autoCompleteDays) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.statusLogMapper = statusLogMapper;
        this.productSkuMapper = productSkuMapper;
        this.stateMachine = stateMachine;
        this.unpaidTimeoutMinutes = unpaidTimeoutMinutes;
        this.autoReceiveDays = autoReceiveDays;
        this.autoCompleteDays = autoCompleteDays;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    @Transactional
    public void process() {
        cancelUnpaid();
        autoReceive();
        autoComplete();
    }

    private void cancelUnpaid() {
        List<OrderInfo> orders = orderMapper.findUnpaidBefore(LocalDateTime.now().minusMinutes(unpaidTimeoutMinutes));
        for (OrderInfo order : orders) {
            try {
                stateMachine.transition(order, OrderStatus.CANCELLED, null, "SYSTEM", "超时未支付，自动取消",
                        uw -> uw.set(OrderInfo::getCancelledAt, LocalDateTime.now())
                                .set(OrderInfo::getCancelReason, "超时未支付"));
                release(order);
                log.info("订单超时取消 {}", order.getOrderNo());
            } catch (Exception e) {
                log.warn("订单超时取消失败 {}: {}", order.getOrderNo(), e.getMessage());
            }
        }
    }

    private void autoReceive() {
        List<OrderInfo> orders = orderMapper.findShippedBefore(LocalDateTime.now().minusDays(autoReceiveDays));
        for (OrderInfo order : orders) {
            try {
                stateMachine.transition(order, OrderStatus.RECEIVED, null, "SYSTEM", "超期自动确认收货",
                        uw -> uw.set(OrderInfo::getReceivedAt, LocalDateTime.now()));
                log.info("订单自动收货 {}", order.getOrderNo());
            } catch (Exception e) {
                log.warn("订单自动收货失败 {}: {}", order.getOrderNo(), e.getMessage());
            }
        }
    }

    private void autoComplete() {
        List<OrderInfo> orders = orderMapper.findReceivedBefore(LocalDateTime.now().minusDays(autoCompleteDays));
        for (OrderInfo order : orders) {
            try {
                stateMachine.transition(order, OrderStatus.COMPLETED, null, "SYSTEM", "超期自动完成",
                        uw -> uw.set(OrderInfo::getCompletedAt, LocalDateTime.now()));
                log.info("订单自动完成 {}", order.getOrderNo());
            } catch (Exception e) {
                log.warn("订单自动完成失败 {}: {}", order.getOrderNo(), e.getMessage());
            }
        }
    }

    private void release(OrderInfo order) {
        for (OrderItem item : orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderNo, order.getOrderNo()))) {
            productSkuMapper.releaseStock(item.getSkuId(), item.getQuantity());
        }
    }
}
