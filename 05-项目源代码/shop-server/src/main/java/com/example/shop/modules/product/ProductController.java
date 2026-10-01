package com.example.shop.modules.product;

import com.example.shop.common.PageResult;
import com.example.shop.common.Result;
import com.example.shop.modules.product.dto.ProductSaveRequest;
import com.example.shop.modules.product.entity.Category;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping("/products")
    public Result<PageResult<Map<String, Object>>> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String status) {
        return Result.ok(productService.page(page, size, name, categoryId, status));
    }

    @GetMapping("/products/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.ok(productService.detail(id));
    }

    @PostMapping("/products")
    public Result<Map<String, Object>> create(@Valid @RequestBody ProductSaveRequest req) {
        return Result.ok(productService.create(req));
    }

    @PutMapping("/products/{id}")
    public Result<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody ProductSaveRequest req) {
        return Result.ok(productService.update(id, req));
    }

    @PutMapping("/products/{id}/status")
    public Result<Void> changeStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        productService.changeStatus(id, body.get("status"));
        return Result.ok();
    }

    @GetMapping("/categories")
    public Result<List<Category>> categories() {
        return Result.ok(productService.categories());
    }
}
