package com.example.shop.modules.aftersale.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.shop.modules.aftersale.entity.Refund;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

public interface RefundMapper extends BaseMapper<Refund> {

    /** 订单退款金额冗余累计（净销售额口径） */
    @Update("UPDATE orders SET refund_amount = refund_amount + #{amount} WHERE order_no = #{orderNo}")
    int increaseOrderRefund(@Param("orderNo") String orderNo, @Param("amount") BigDecimal amount);
}
