package com.example.shop.modules.aftersale.dto;

import jakarta.validation.constraints.NotNull;

public class AfterSaleAuditRequest {

    @NotNull(message = "审核结果不能为空")
    private Boolean approve;
    private String remark;

    public Boolean getApprove() {
        return approve;
    }

    public void setApprove(Boolean approve) {
        this.approve = approve;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }
}
