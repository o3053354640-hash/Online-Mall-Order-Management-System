package com.example.shop.modules.order.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * order_seq 表原子发号：INSERT ... ON DUPLICATE KEY + LAST_INSERT_ID 保证并发下序列唯一。
 * 首插时 seq_value 直接取 LAST_INSERT_ID(1)，与更新路径统一从 LAST_INSERT_ID() 读值。
 */
public interface OrderSeqMapper {

    @Insert("INSERT INTO order_seq (seq_date, seq_value) VALUES (#{date}, LAST_INSERT_ID(1)) "
            + "ON DUPLICATE KEY UPDATE seq_value = LAST_INSERT_ID(seq_value + 1)")
    int upsert(@Param("date") String date);

    @Select("SELECT LAST_INSERT_ID()")
    long currentVal();
}
