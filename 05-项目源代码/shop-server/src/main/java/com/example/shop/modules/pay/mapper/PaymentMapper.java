package com.example.shop.modules.pay.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.shop.modules.pay.entity.Payment;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

public interface PaymentMapper extends BaseMapper<Payment> {

    /**
     * 条件更新锁定支付记录：天然幂等（技术方案 6.2）。
     */
    @Update("UPDATE payment SET status = #{status}, trade_no = #{tradeNo}, fail_reason = #{failReason}, "
            + "callback_time = #{callbackTime} WHERE pay_no = #{payNo} AND status = 'PENDING'")
    int markResult(@Param("payNo") String payNo, @Param("status") String status,
                   @Param("tradeNo") String tradeNo, @Param("failReason") String failReason,
                   @Param("callbackTime") LocalDateTime callbackTime);
}
