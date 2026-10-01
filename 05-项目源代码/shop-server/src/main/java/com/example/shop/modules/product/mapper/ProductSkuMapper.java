package com.example.shop.modules.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.shop.modules.product.entity.ProductSku;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

public interface ProductSkuMapper extends BaseMapper<ProductSku> {

    /**
     * 预占库存：条件更新保证不超卖（技术方案 6.1）。
     * 影响行数为 0 即库存不足。
     */
    @Update("UPDATE product_sku SET locked_stock = locked_stock + #{quantity} "
            + "WHERE id = #{skuId} AND stock - locked_stock >= #{quantity}")
    int lockStock(@Param("skuId") Long skuId, @Param("quantity") int quantity);

    /**
     * 支付成功：预占转实扣。
     */
    @Update("UPDATE product_sku SET stock = stock - #{quantity}, locked_stock = locked_stock - #{quantity} "
            + "WHERE id = #{skuId} AND locked_stock >= #{quantity}")
    int deductStock(@Param("skuId") Long skuId, @Param("quantity") int quantity);

    /**
     * 取消 / 超时：释放预占。
     */
    @Update("UPDATE product_sku SET locked_stock = locked_stock - #{quantity} "
            + "WHERE id = #{skuId} AND locked_stock >= #{quantity}")
    int releaseStock(@Param("skuId") Long skuId, @Param("quantity") int quantity);

    /**
     * 售后确认（未发货退款 / 退货入库）：回补可售库存。
     */
    @Update("UPDATE product_sku SET stock = stock + #{quantity} WHERE id = #{skuId}")
    int restoreStock(@Param("skuId") Long skuId, @Param("quantity") int quantity);

    /**
     * 成交统计。
     */
    @Update("UPDATE product_sku SET sales_count = sales_count + #{quantity} WHERE id = #{skuId}")
    int addSales(@Param("skuId") Long skuId, @Param("quantity") int quantity);
}
