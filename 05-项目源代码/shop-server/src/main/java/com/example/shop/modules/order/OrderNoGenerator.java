package com.example.shop.modules.order;

import com.example.shop.modules.order.mapper.OrderSeqMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 订单号生成：yyyyMMdd + 8 位序列，order_seq 表原子发号。
 */
@Component
public class OrderNoGenerator {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final OrderSeqMapper orderSeqMapper;

    public OrderNoGenerator(OrderSeqMapper orderSeqMapper) {
        this.orderSeqMapper = orderSeqMapper;
    }

    /**
     * 加入当前事务发号（REQUIRED），禁止改用 REQUIRES_NEW：
     * 下单主事务此时持有 SKU 行锁并占用 1 个连接，REQUIRES_NEW 还需再申请 1 个连接，
     * 当并发数达到连接池上限时形成"行锁 ↔ 连接"死锁（验收缺陷 K1 根因）。
     */
    @Transactional
    public String next() {
        return nextForDate(LocalDate.now());
    }

    /**
     * 指定日期发号（种子数据用）。经 next() 调用时共享其事务边界；
     */
    @Transactional
    public String nextForDate(LocalDate day) {
        String date = day.format(DAY);
        orderSeqMapper.upsert(date);
        long seq = orderSeqMapper.currentVal();
        return date + String.format("%08d", seq);
    }
}
