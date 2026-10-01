package com.example.shop.modules.cart;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.shop.common.BizException;
import com.example.shop.common.enums.RoleEnum;
import com.example.shop.modules.cart.entity.CartItem;
import com.example.shop.modules.cart.mapper.CartItemMapper;
import com.example.shop.modules.product.entity.Product;
import com.example.shop.modules.product.entity.ProductSku;
import com.example.shop.modules.product.mapper.ProductMapper;
import com.example.shop.modules.product.mapper.ProductSkuMapper;
import com.example.shop.security.SecurityUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class CartService {

    private static final int MAX_QUANTITY = 999;

    private final CartItemMapper cartItemMapper;
    private final ProductSkuMapper productSkuMapper;
    private final ProductMapper productMapper;

    public CartService(CartItemMapper cartItemMapper, ProductSkuMapper productSkuMapper,
                       ProductMapper productMapper) {
        this.cartItemMapper = cartItemMapper;
        this.productSkuMapper = productSkuMapper;
        this.productMapper = productMapper;
    }

    public List<Map<String, Object>> list() {
        SecurityUtils.requireRole(RoleEnum.USER);
        Long userId = SecurityUtils.currentUserId();
        List<CartItem> items = cartItemMapper.selectList(
                new LambdaQueryWrapper<CartItem>().eq(CartItem::getUserId, userId).orderByDesc(CartItem::getId));
        List<Map<String, Object>> result = new ArrayList<>();
        for (CartItem item : items) {
            Map<String, Object> map = toView(item);
            if (map != null) {
                result.add(map);
            }
        }
        return result;
    }

    public void add(Long skuId, Integer quantity) {
        SecurityUtils.requireRole(RoleEnum.USER);
        if (quantity == null || quantity < 1 || quantity > MAX_QUANTITY) {
            throw new BizException(400, "数量必须在 1-" + MAX_QUANTITY + " 之间");
        }
        Long userId = SecurityUtils.currentUserId();
        ProductSku sku = productSkuMapper.selectById(skuId);
        if (sku == null) {
            throw new BizException(404, "SKU 不存在");
        }
        Product product = productMapper.selectById(sku.getProductId());
        if (product == null || !"ON_SALE".equals(product.getStatus())) {
            throw new BizException(400, "商品未上架");
        }
        CartItem existing = cartItemMapper.selectOne(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getUserId, userId).eq(CartItem::getSkuId, skuId));
        int newQty = quantity + (existing != null ? existing.getQuantity() : 0);
        if (newQty > MAX_QUANTITY) {
            throw new BizException(400, "购物车数量超出上限 " + MAX_QUANTITY);
        }
        if (newQty > sku.getStock() - sku.getLockedStock()) {
            throw new BizException(400, "库存不足，当前可售 " + (sku.getStock() - sku.getLockedStock()) + " 件");
        }
        if (existing != null) {
            existing.setQuantity(newQty);
            cartItemMapper.updateById(existing);
        } else {
            CartItem item = new CartItem();
            item.setUserId(userId);
            item.setSkuId(skuId);
            item.setQuantity(quantity);
            item.setSelected(1);
            cartItemMapper.insert(item);
        }
    }

    public void update(Long id, Integer quantity, Integer selected) {
        SecurityUtils.requireRole(RoleEnum.USER);
        CartItem item = requireOwn(id);
        if (quantity != null) {
            if (quantity < 1 || quantity > MAX_QUANTITY) {
                throw new BizException(400, "数量必须在 1-" + MAX_QUANTITY + " 之间");
            }
            ProductSku sku = productSkuMapper.selectById(item.getSkuId());
            if (sku != null && quantity > sku.getStock() - sku.getLockedStock()) {
                throw new BizException(400, "库存不足，当前可售 " + (sku.getStock() - sku.getLockedStock()) + " 件");
            }
            item.setQuantity(quantity);
        }
        if (selected != null) {
            item.setSelected(selected == 1 ? 1 : 0);
        }
        cartItemMapper.updateById(item);
    }

    public void delete(Long id) {
        SecurityUtils.requireRole(RoleEnum.USER);
        requireOwn(id);
        cartItemMapper.deleteById(id);
    }

    public CartItem requireOwn(Long id) {
        CartItem item = cartItemMapper.selectById(id);
        if (item == null || !item.getUserId().equals(SecurityUtils.currentUserId())) {
            throw new BizException(404, "购物车条目不存在");
        }
        return item;
    }

    public Map<String, Object> toView(CartItem item) {
        ProductSku sku = productSkuMapper.selectById(item.getSkuId());
        if (sku == null) {
            return null;
        }
        Product product = productMapper.selectById(sku.getProductId());
        Map<String, Object> map = new HashMap<>();
        map.put("id", item.getId());
        map.put("skuId", item.getSkuId());
        map.put("quantity", item.getQuantity());
        map.put("selected", item.getSelected());
        map.put("price", sku.getPrice());
        map.put("subtotal", sku.getPrice().multiply(BigDecimal.valueOf(item.getQuantity())));
        map.put("specJson", sku.getSpecJson());
        map.put("skuImage", sku.getImage());
        map.put("availableStock", sku.getStock() - sku.getLockedStock());
        if (product != null) {
            map.put("productId", product.getId());
            map.put("productName", product.getName());
            map.put("productImage", product.getMainImage());
            map.put("onSale", "ON_SALE".equals(product.getStatus()));
        }
        return map;
    }
}
