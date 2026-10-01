package com.example.shop.modules.stats.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDate;

@TableName("sales_day_summary")
public class SalesDaySummary {

    @TableId
    private LocalDate dt;
    /** 净销售额 = 支付金额 - 退款金额 */
    private BigDecimal salesAmount;
    /** 支付成功订单数 */
    private Integer orderCnt;
    /** 退款金额 */
    private BigDecimal refundAmount;
    /** 购买用户数（去重） */
    private Integer buyerCnt;

    public LocalDate getDt() {
        return dt;
    }

    public void setDt(LocalDate dt) {
        this.dt = dt;
    }

    public BigDecimal getSalesAmount() {
        return salesAmount;
    }

    public void setSalesAmount(BigDecimal salesAmount) {
        this.salesAmount = salesAmount;
    }

    public Integer getOrderCnt() {
        return orderCnt;
    }

    public void setOrderCnt(Integer orderCnt) {
        this.orderCnt = orderCnt;
    }

    public BigDecimal getRefundAmount() {
        return refundAmount;
    }

    public void setRefundAmount(BigDecimal refundAmount) {
        this.refundAmount = refundAmount;
    }

    public Integer getBuyerCnt() {
        return buyerCnt;
    }

    public void setBuyerCnt(Integer buyerCnt) {
        this.buyerCnt = buyerCnt;
    }
}
