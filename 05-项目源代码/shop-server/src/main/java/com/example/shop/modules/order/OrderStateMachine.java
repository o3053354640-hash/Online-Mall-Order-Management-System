package com.example.shop.modules.order;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.shop.common.BizException;
import com.example.shop.common.enums.OrderStatus;
import com.example.shop.modules.order.entity.OrderInfo;
import com.example.shop.modules.order.entity.OrderStatusLog;
import com.example.shop.modules.order.mapper.OrderMapper;
import com.example.shop.modules.order.mapper.OrderStatusLogMapper;
import org.springframework.stereotype.Component;

import java.util.function.Consumer;

/**
 * 订单状态机：白名单校验 + 条件更新乐观锁（技术方案 6.3）。
 * 所有状态流转必须经由本类，保证非法流转被拦截、并发冲突可感知。
 */
@Component
public class OrderStateMachine {

    private final OrderMapper orderMapper;
    private final OrderStatusLogMapper statusLogMapper;

    public OrderStateMachine(OrderMapper orderMapper, OrderStatusLogMapper statusLogMapper) {
        this.orderMapper = orderMapper;
        this.statusLogMapper = statusLogMapper;
    }

    /**
     * 条件更新流转。extra 用于附加字段（如 paid_at、cancel_reason）。
     *
     * @return 更新后的订单（携带最新 version）
     */
    public OrderInfo transition(OrderInfo order, OrderStatus to, Long operatorId,
                                String operatorName, String remark, Consumer<LambdaUpdateWrapper<OrderInfo>> extra) {
        OrderStatus from = OrderStatus.valueOf(order.getStatus());
        if (!OrderStatus.canTransition(from, to)) {
            throw new BizException(400, "订单状态不允许从 " + from + " 流转到 " + to);
        }
        LambdaUpdateWrapper<OrderInfo> uw = new LambdaUpdateWrapper<OrderInfo>()
                .eq(OrderInfo::getId, order.getId())
                .eq(OrderInfo::getStatus, from.name())
                .eq(OrderInfo::getVersion, order.getVersion())
                .set(OrderInfo::getStatus, to.name())
                .setSql("version = version + 1");
        if (extra != null) {
            extra.accept(uw);
        }
        int rows = orderMapper.update(null, uw);
        if (rows == 0) {
            throw new BizException(409, "订单状态已被其他操作变更，请刷新后重试");
        }
        statusLogMapper.insert(new OrderStatusLog(order.getOrderNo(), from.name(), to.name(),
                operatorId, operatorName, remark));
        order.setStatus(to.name());
        order.setVersion(order.getVersion() + 1);
        return order;
    }
}
