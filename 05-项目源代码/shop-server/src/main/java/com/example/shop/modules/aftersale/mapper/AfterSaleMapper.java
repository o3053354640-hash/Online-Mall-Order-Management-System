package com.example.shop.modules.aftersale.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.shop.modules.aftersale.entity.AfterSale;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

public interface AfterSaleMapper extends BaseMapper<AfterSale> {

    /** 订单是否存在进行中的售后单 */
    @Select("SELECT COUNT(1) FROM after_sale WHERE order_no = #{orderNo} "
            + "AND status IN ('PENDING','APPROVED','RETURNING')")
    long countActiveByOrder(@Param("orderNo") String orderNo);

    /** 订单累计成功退款金额 */
    @Select("SELECT IFNULL(SUM(amount),0) FROM refund WHERE order_no = #{orderNo} AND status = 'SUCCESS'")
    BigDecimal sumRefunded(@Param("orderNo") String orderNo);
}
