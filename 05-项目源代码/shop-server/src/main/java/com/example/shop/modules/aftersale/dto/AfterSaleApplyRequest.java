package com.example.shop.modules.aftersale.dto;

import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;

public class AfterSaleApplyRequest {

    /** REFUND 仅退款 / RETURN_REFUND 退货退款 */
    @NotBlank(message = "售后类型不能为空")
    private String type;

    @NotBlank(message = "申请原因不能为空")
    private String reason;

    private String description;
    /** 凭证图片 JSON 数组字符串 */
    private String voucherImages;
    /** 退款金额，缺省为订单可退余额 */
    private BigDecimal amount;

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getVoucherImages() {
        return voucherImages;
    }

    public void setVoucherImages(String voucherImages) {
        this.voucherImages = voucherImages;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }
}
