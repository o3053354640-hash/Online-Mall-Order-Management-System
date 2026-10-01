package com.example.shop.modules.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.shop.modules.order.entity.OrderInfo;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

public interface OrderMapper extends BaseMapper<OrderInfo> {

    /** 超时未支付订单（定时任务用）。时间判定走数据库侧 NOW()，避免库内时间（DB 时区生成）与 JVM 本地时间不一致导致误判 */
    @Select("SELECT * FROM orders WHERE status = 'PENDING_PAYMENT' AND created_at < DATE_SUB(NOW(), INTERVAL #{minutes} MINUTE)")
    List<OrderInfo> findUnpaidBefore(@Param("minutes") long minutes);

    /** 超期未确认收货订单 */
    @Select("SELECT * FROM orders WHERE status = 'SHIPPED' AND shipped_at < #{before}")
    List<OrderInfo> findShippedBefore(@Param("before") LocalDateTime before);

    /** 超期未自动完成订单 */
    @Select("SELECT * FROM orders WHERE status = 'RECEIVED' AND received_at < #{before}")
    List<OrderInfo> findReceivedBefore(@Param("before") LocalDateTime before);

    /**
     * 商家订单分页：订单包含本店商品即可见（数据范围控制）。
     */
    @Select("<script>"
            + "SELECT DISTINCT o.* FROM orders o "
            + "JOIN order_item oi ON oi.order_no = o.order_no "
            + "JOIN product p ON p.id = oi.product_id "
            + "WHERE p.merchant_id = #{merchantId} "
            + "<if test='status != null and status != \"\"'>AND o.status = #{status} </if>"
            + "<if test='orderNo != null and orderNo != \"\"'>AND o.order_no LIKE CONCAT('%', #{orderNo}, '%') </if>"
            + "ORDER BY o.created_at DESC"
            + "</script>")
    Page<OrderInfo> selectPageForMerchant(Page<?> page, @Param("merchantId") Long merchantId,
                                          @Param("status") String status, @Param("orderNo") String orderNo);

    /**
     * 订单是否包含指定商家的商品（越权校验用）。
     */
    @Select("SELECT COUNT(1) FROM order_item oi JOIN product p ON p.id = oi.product_id "
            + "WHERE oi.order_no = #{orderNo} AND p.merchant_id = #{merchantId}")
    Long selectMerchantOrderCount(@Param("orderNo") String orderNo, @Param("merchantId") Long merchantId);
}
