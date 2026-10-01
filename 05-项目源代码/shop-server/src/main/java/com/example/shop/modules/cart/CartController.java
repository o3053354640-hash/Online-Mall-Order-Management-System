package com.example.shop.modules.cart;

import com.example.shop.common.Result;
import com.example.shop.security.SecurityUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/cart/items")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public Result<List<Map<String, Object>>> list() {
        SecurityUtils.requireRole(com.example.shop.common.enums.RoleEnum.USER);
        return Result.ok(cartService.list());
    }

    @PostMapping
    public Result<Void> add(@RequestBody Map<String, Object> body) {
        Long skuId = Long.valueOf(String.valueOf(body.get("skuId")));
        Integer quantity = body.get("quantity") != null
                ? Integer.valueOf(String.valueOf(body.get("quantity"))) : 1;
        cartService.add(skuId, quantity);
        return Result.ok();
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Integer quantity = body.get("quantity") != null
                ? Integer.valueOf(String.valueOf(body.get("quantity"))) : null;
        Integer selected = body.get("selected") != null
                ? Integer.valueOf(String.valueOf(body.get("selected"))) : null;
        cartService.update(id, quantity, selected);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        cartService.delete(id);
        return Result.ok();
    }
}
