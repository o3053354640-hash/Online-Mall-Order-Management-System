package com.example.shop.modules.order;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.shop.common.BizException;
import com.example.shop.common.enums.OrderStatus;
import com.example.shop.modules.order.entity.OrderInfo;
import com.example.shop.modules.order.entity.OrderStatusLog;
import com.example.shop.modules.order.mapper.OrderMapper;
import com.example.shop.modules.order.mapper.OrderStatusLogMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 订单状态机：合法流转写日志并自增 version；非法流转 400；乐观锁冲突 409。
 */
@ExtendWith(MockitoExtension.class)
class OrderStateMachineTest {

    @Mock
    private OrderMapper orderMapper;
    @Mock
    private OrderStatusLogMapper statusLogMapper;

    private OrderStateMachine stateMachine;

    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        // 无 Spring 容器时 LambdaUpdateWrapper 读不到 TableInfo，需手工初始化 lambda 缓存
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, OrderInfo.class);
    }

    @BeforeEach
    void setUp() {
        stateMachine = new OrderStateMachine(orderMapper, statusLogMapper);
    }

    private OrderInfo order(String status, long version) {
        OrderInfo o = new OrderInfo();
        o.setId(1L);
        o.setOrderNo("2026100100000001");
        o.setStatus(status);
        o.setVersion((int) version);
        return o;
    }

    @Test
    void legalTransitionUpdatesStatusIncrementsVersionAndWritesLog() {
        when(orderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        OrderInfo o = order("PENDING_PAYMENT", 3L);

        OrderInfo result = stateMachine.transition(o, OrderStatus.PAID, 1L, "user01", "支付成功", null);

        assertEquals("PAID", result.getStatus());
        assertEquals(4, result.getVersion());
        verify(orderMapper).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(statusLogMapper).insert(any(OrderStatusLog.class));
    }

    @Test
    void extraConsumerIsAppliedToUpdateWrapper() {
        when(orderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        AtomicBoolean applied = new AtomicBoolean(false);

        stateMachine.transition(order("PENDING_PAYMENT", 0L), OrderStatus.PAID, 1L, "sys",
                "支付成功", wrapper -> applied.set(true));

        assertTrue(applied.get(), "extra 消费者（如写入 paid_at）应被应用到更新条件");
    }

    @Test
    void illegalTransitionIsRejectedBeforeTouchingDatabase() {
        OrderInfo o = order("PAID", 1L);

        BizException e = assertThrows(BizException.class,
                () -> stateMachine.transition(o, OrderStatus.PENDING_PAYMENT, 1L, "user01", "非法", null));

        assertEquals(400, e.getCode());
        assertEquals("PAID", o.getStatus(), "非法流转不得修改内存对象");
        verify(orderMapper, never()).update(any(), any());
        verify(statusLogMapper, never()).insert(any(OrderStatusLog.class));
    }

    @Test
    void concurrentConflictRaises409() {
        when(orderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(0);
        OrderInfo o = order("SHIPPED", 2L);

        BizException e = assertThrows(BizException.class,
                () -> stateMachine.transition(o, OrderStatus.RECEIVED, 5L, "user01", "确认收货", null));

        assertEquals(409, e.getCode());
        verify(statusLogMapper, never()).insert(any(OrderStatusLog.class));
    }
}
