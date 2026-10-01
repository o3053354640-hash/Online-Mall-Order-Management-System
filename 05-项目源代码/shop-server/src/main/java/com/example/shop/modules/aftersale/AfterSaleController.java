package com.example.shop.modules.aftersale;

import com.example.shop.common.PageResult;
import com.example.shop.common.Result;
import com.example.shop.modules.aftersale.dto.AfterSaleApplyRequest;
import com.example.shop.modules.aftersale.dto.AfterSaleAuditRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class AfterSaleController {

    private final AfterSaleService afterSaleService;

    public AfterSaleController(AfterSaleService afterSaleService) {
        this.afterSaleService = afterSaleService;
    }

    @PostMapping("/orders/{orderNo}/after-sales")
    public Result<Map<String, Object>> apply(@PathVariable String orderNo,
                                             @Valid @RequestBody AfterSaleApplyRequest req) {
        return Result.ok(afterSaleService.apply(orderNo, req));
    }

    @GetMapping("/after-sales")
    public Result<PageResult<Map<String, Object>>> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String status) {
        return Result.ok(afterSaleService.page(page, size, status));
    }

    @GetMapping("/after-sales/{asNo}")
    public Result<Map<String, Object>> detail(@PathVariable String asNo) {
        return Result.ok(afterSaleService.detail(asNo));
    }

    @PutMapping("/after-sales/{asNo}/audit")
    public Result<Map<String, Object>> audit(@PathVariable String asNo,
                                             @Valid @RequestBody AfterSaleAuditRequest req) {
        return Result.ok(afterSaleService.audit(asNo, req));
    }

    @PutMapping("/after-sales/{asNo}/cancel")
    public Result<Map<String, Object>> cancel(@PathVariable String asNo) {
        return Result.ok(afterSaleService.cancel(asNo));
    }

    @PutMapping("/after-sales/{asNo}/return-ship")
    public Result<Map<String, Object>> returnShip(@PathVariable String asNo,
                                                  @RequestBody(required = false) Map<String, String> body) {
        return Result.ok(afterSaleService.returnShip(asNo, body != null ? body.get("trackingNo") : null));
    }

    @PutMapping("/after-sales/{asNo}/return-confirm")
    public Result<Map<String, Object>> returnConfirm(@PathVariable String asNo) {
        return Result.ok(afterSaleService.returnConfirm(asNo));
    }
}
