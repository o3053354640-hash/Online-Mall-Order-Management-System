package com.example.shop.modules.order;

import com.example.shop.modules.order.mapper.OrderSeqMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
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
     * 使用独立事务发号，避免主事务回滚导致序列空洞扩大。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String next() {
        return nextForDate(LocalDate.now());
    }

    /**
     * 指定日期发号（种子数据用）。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String nextForDate(LocalDate day) {
        String date = day.format(DAY);
        orderSeqMapper.upsert(date);
        long seq = orderSeqMapper.currentVal();
        return date + String.format("%08d", seq);
    }
}
