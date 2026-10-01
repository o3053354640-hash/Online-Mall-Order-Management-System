package com.example.shop.modules.order;

import com.example.shop.common.PageResult;
import com.example.shop.common.Result;
import com.example.shop.modules.order.dto.OrderCreateRequest;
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
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    public Result<Map<String, Object>> create(@Valid @RequestBody OrderCreateRequest req) {
        return Result.ok(orderService.create(req));
    }

    @GetMapping
    public Result<PageResult<Map<String, Object>>> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String orderNo) {
        return Result.ok(orderService.page(page, size, status, orderNo));
    }

    @GetMapping("/{orderNo}")
    public Result<Map<String, Object>> detail(@PathVariable String orderNo) {
        return Result.ok(orderService.detail(orderNo));
    }

    @PutMapping("/{orderNo}/cancel")
    public Result<Void> cancel(@PathVariable String orderNo, @RequestBody(required = false) Map<String, String> body) {
        orderService.cancel(orderNo, body != null ? body.get("reason") : null);
        return Result.ok();
    }

    @PutMapping("/{orderNo}/accept")
    public Result<Void> accept(@PathVariable String orderNo) {
        orderService.accept(orderNo);
        return Result.ok();
    }

    @PutMapping("/{orderNo}/confirm-receipt")
    public Result<Void> confirmReceipt(@PathVariable String orderNo) {
        orderService.confirmReceipt(orderNo);
        return Result.ok();
    }
}
