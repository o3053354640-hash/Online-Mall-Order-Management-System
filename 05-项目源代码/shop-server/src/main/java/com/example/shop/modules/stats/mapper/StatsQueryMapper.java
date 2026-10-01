package com.example.shop.modules.stats.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 统计查询：实时聚合 + 按日汇总表（技术方案 5.2 / 6.5）。
 */
public interface StatsQueryMapper {

    /** 按日趋势（近 N 天），含客单价 */
    @Select("SELECT dt, sales_amount AS salesAmount, order_cnt AS orderCnt, "
            + "refund_amount AS refundAmount, buyer_cnt AS buyerCnt, "
            + "ROUND(sales_amount / NULLIF(order_cnt, 0), 2) AS avgOrderValue "
            + "FROM sales_day_summary WHERE dt >= #{start} AND dt <= #{end} ORDER BY dt")
    List<Map<String, Object>> dayTrend(@Param("start") LocalDate start, @Param("end") LocalDate end);

    /**
     * 商品维度：成交金额（含退款按明细金额占比分摊的净额）。
     */
    @Select("SELECT oi.sku_id AS skuId, oi.product_name AS productName, oi.sku_spec AS skuSpec, "
            + "SUM(oi.quantity) AS quantity, "
            + "ROUND(SUM(oi.price * oi.quantity), 2) AS salesAmount, "
            + "ROUND(SUM(oi.price * oi.quantity) - SUM(ROUND(o.refund_amount * oi.price * oi.quantity / NULLIF(o.pay_amount, 0), 2)), 2) AS netAmount "
            + "FROM order_item oi JOIN orders o ON o.order_no = oi.order_no "
            + "WHERE o.paid_at IS NOT NULL AND o.paid_at >= #{start} AND o.paid_at < #{end} "
            + "GROUP BY oi.sku_id, oi.product_name, oi.sku_spec "
            + "ORDER BY salesAmount DESC LIMIT #{limit}")
    List<Map<String, Object>> bySku(@Param("start") String start, @Param("end") String end,
                                    @Param("limit") int limit);

    /**
     * 类目维度：成交金额 + 按订单退款占比分摊的净额。
     */
    @Select("SELECT c.id AS categoryId, c.name AS categoryName, "
            + "ROUND(SUM(oi.price * oi.quantity), 2) AS salesAmount, "
            + "ROUND(SUM(oi.price * oi.quantity) - SUM(ROUND(o.refund_amount * oi.price * oi.quantity / NULLIF(o.pay_amount, 0), 2)), 2) AS netAmount, "
            + "SUM(oi.quantity) AS quantity "
            + "FROM order_item oi JOIN orders o ON o.order_no = oi.order_no "
            + "JOIN category c ON c.id = oi.category_id "
            + "WHERE o.paid_at IS NOT NULL AND o.paid_at >= #{start} AND o.paid_at < #{end} "
            + "GROUP BY c.id, c.name "
            + "ORDER BY salesAmount DESC LIMIT #{limit}")
    List<Map<String, Object>> byCategory(@Param("start") String start, @Param("end") String end,
                                         @Param("limit") int limit);

    /** 区间总览：净销售额、订单量、客单价、退款、购买人数 */
    @Select("SELECT ROUND(SUM(pay_amount) - SUM(refund_amount), 2) AS netSalesAmount, "
            + "COUNT(1) AS orderCnt, "
            + "ROUND((SUM(pay_amount) - SUM(refund_amount)) / NULLIF(COUNT(1), 0), 2) AS avgOrderValue, "
            + "ROUND(SUM(refund_amount), 2) AS refundAmount, "
            + "COUNT(DISTINCT user_id) AS buyerCnt "
            + "FROM orders WHERE paid_at IS NOT NULL AND paid_at >= #{start} AND paid_at < #{end}")
    Map<String, Object> overview(@Param("start") String start, @Param("end") String end);

    /** 汇总表重刷：先删后插，天然幂等（技术方案 5.3） */
    @Delete("DELETE FROM sales_day_summary WHERE dt = #{d}")
    int deleteSummary(@Param("d") LocalDate d);

    @Insert("INSERT INTO sales_day_summary (dt, sales_amount, order_cnt, refund_amount, buyer_cnt) "
            + "SELECT #{d}, IFNULL(SUM(pay_amount), 0), COUNT(1), IFNULL(SUM(refund_amount), 0), COUNT(DISTINCT user_id) "
            + "FROM orders WHERE paid_at IS NOT NULL AND DATE(paid_at) = #{d}")
    int insertSummary(@Param("d") LocalDate d);
}
