package com.example.shop.modules.shipment;

import com.example.shop.common.Result;
import com.example.shop.modules.shipment.entity.LogisticsCompany;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ShipmentController {

    private final ShipmentService shipmentService;

    public ShipmentController(ShipmentService shipmentService) {
        this.shipmentService = shipmentService;
    }

    @PutMapping("/orders/{orderNo}/ship")
    public Result<Map<String, Object>> ship(@PathVariable String orderNo, @RequestBody Map<String, String> body) {
        return Result.ok(shipmentService.ship(orderNo, body.get("companyCode"), body.get("trackingNo")));
    }

    @GetMapping("/orders/{orderNo}/logistics")
    public Result<Map<String, Object>> logistics(@PathVariable String orderNo) {
        return Result.ok(shipmentService.logistics(orderNo));
    }

    @GetMapping("/logistics/companies")
    public Result<List<LogisticsCompany>> companies() {
        return Result.ok(shipmentService.companies());
    }
}
