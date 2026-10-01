package com.example.shop.modules.pay;

import com.example.shop.common.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/pay")
public class PayController {

    private final PayService payService;

    public PayController(PayService payService) {
        this.payService = payService;
    }

    @PostMapping("/orders/{orderNo}")
    public Result<Map<String, Object>> create(@PathVariable String orderNo,
                                              @RequestBody(required = false) Map<String, String> body) {
        String channel = body != null ? body.get("channel") : null;
        return Result.ok(payService.createPayment(orderNo, channel));
    }

    @PostMapping("/callback")
    public Result<Void> callback(@RequestBody Map<String, String> params) {
        payService.callback(params);
        return Result.ok();
    }

    @GetMapping("/{payNo}")
    public Result<Map<String, Object>> query(@PathVariable String payNo) {
        return Result.ok(payService.query(payNo));
    }

    /**
     * 本地联调模拟收银台：返回签名后的回调参数，由前端原样 POST 回 /api/pay/callback，
     * 走通真实验签回调链路（真实环境由支付网关签名推送）。
     */
    @GetMapping("/mock-cashier")
    public Result<Map<String, String>> mockCashier(@RequestParam String payNo,
                                                   @RequestParam(defaultValue = "SUCCESS") String result) {
        return Result.ok(payService.buildMockCallback(payNo, "SUCCESS".equalsIgnoreCase(result)));
    }
}
