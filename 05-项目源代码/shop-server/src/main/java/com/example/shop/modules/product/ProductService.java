package com.example.shop.modules.product;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.shop.common.BizException;
import com.example.shop.common.PageResult;
import com.example.shop.common.enums.RoleEnum;
import com.example.shop.modules.product.dto.ProductSaveRequest;
import com.example.shop.modules.product.entity.Category;
import com.example.shop.modules.product.entity.Product;
import com.example.shop.modules.product.entity.ProductSku;
import com.example.shop.modules.product.mapper.CategoryMapper;
import com.example.shop.modules.product.mapper.ProductMapper;
import com.example.shop.modules.product.mapper.ProductSkuMapper;
import com.example.shop.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class ProductService {

    private final ProductMapper productMapper;
    private final ProductSkuMapper productSkuMapper;
    private final CategoryMapper categoryMapper;

    public ProductService(ProductMapper productMapper, ProductSkuMapper productSkuMapper,
                          CategoryMapper categoryMapper) {
        this.productMapper = productMapper;
        this.productSkuMapper = productSkuMapper;
        this.categoryMapper = categoryMapper;
    }

    /**
     * 分页查询。游客 / 普通用户仅见上架商品；商家 / 管理员可见全部（商家仅自己的商品）。
     */
    public PageResult<Map<String, Object>> page(int page, int size, String name, Long categoryId, String status) {
        LambdaQueryWrapper<Product> qw = new LambdaQueryWrapper<>();
        RoleEnum role = null;
        try {
            role = SecurityUtils.currentRole();
        } catch (BizException ignored) {
            // 未登录：按游客处理
        }
        if (role == null || role == RoleEnum.USER) {
            qw.eq(Product::getStatus, "ON_SALE");
        } else if (role == RoleEnum.MERCHANT) {
            qw.eq(Product::getMerchantId, SecurityUtils.currentUserId());
            if (StringUtils.hasText(status)) {
                qw.eq(Product::getStatus, status);
            }
        } else {
            if (StringUtils.hasText(status)) {
                qw.eq(Product::getStatus, status);
            }
        }
        if (StringUtils.hasText(name)) {
            qw.like(Product::getName, name);
        }
        if (categoryId != null) {
            qw.eq(Product::getCategoryId, categoryId);
        }
        qw.orderByDesc(Product::getCreatedAt);

        Page<Product> p = productMapper.selectPage(new Page<>(page, size), qw);
        List<Map<String, Object>> records = new ArrayList<>();
        for (Product product : p.getRecords()) {
            records.add(toDetailMap(product, role == RoleEnum.MERCHANT || role == RoleEnum.ADMIN));
        }
        return new PageResult<>(p.getTotal(), p.getCurrent(), p.getSize(), records);
    }

    public Map<String, Object> detail(Long id) {
        Product product = requireProduct(id);
        RoleEnum role = null;
        try {
            role = SecurityUtils.currentRole();
        } catch (BizException ignored) {
        }
        if ("OFF_SALE".equals(product.getStatus()) && (role == null || role == RoleEnum.USER)) {
            throw new BizException(404, "商品不存在或未上架");
        }
        return toDetailMap(product, role == RoleEnum.MERCHANT || role == RoleEnum.ADMIN);
    }

    @Transactional
    public Map<String, Object> create(ProductSaveRequest req) {
        SecurityUtils.requireRole(RoleEnum.MERCHANT);
        checkCategory(req.getCategoryId());

        Product product = new Product();
        product.setCategoryId(req.getCategoryId());
        product.setMerchantId(SecurityUtils.currentUserId());
        product.setName(req.getName());
        product.setSubtitle(req.getSubtitle());
        product.setMainImage(req.getMainImage());
        product.setDetail(req.getDetail());
        product.setStatus("OFF_SALE");
        product.setSalesCount(0);
        productMapper.insert(product);

        List<ProductSku> skuList = new ArrayList<>();
        for (ProductSaveRequest.Sku s : req.getSkus()) {
            ProductSku sku = new ProductSku();
            sku.setProductId(product.getId());
            sku.setSpecJson(normalizeSpec(s.getSpecJson()));
            sku.setSkuCode(StringUtils.hasText(s.getSkuCode())
                    ? s.getSkuCode() : "SKU" + product.getId() + "-" + (skuList.size() + 1));
            sku.setImage(s.getImage());
            sku.setPrice(s.getPrice());
            sku.setStock(s.getStock());
            sku.setLockedStock(0);
            sku.setSalesCount(0);
            productSkuMapper.insert(sku);
            skuList.add(sku);
        }
        checkDuplicateSkuCode(skuList);
        Map<String, Object> data = toDetailMap(product, true);
        data.put("skus", skuList);
        return data;
    }

    @Transactional
    public Map<String, Object> update(Long id, ProductSaveRequest req) {
        SecurityUtils.requireRole(RoleEnum.MERCHANT);
        Product product = requireProduct(id);
        assertOwner(product);
        checkCategory(req.getCategoryId());

        product.setCategoryId(req.getCategoryId());
        product.setName(req.getName());
        product.setSubtitle(req.getSubtitle());
        product.setMainImage(req.getMainImage());
        product.setDetail(req.getDetail());
        productMapper.updateById(product);

        // SKU 全量覆盖：保留仍被引用的历史 SKU（已有销量），其余删除
        List<ProductSku> existing = productSkuMapper.selectList(
                new LambdaQueryWrapper<ProductSku>().eq(ProductSku::getProductId, id));
        Map<Long, ProductSku> existingMap = existing.stream()
                .collect(Collectors.toMap(ProductSku::getId, s -> s));
        List<Long> keepIds = new ArrayList<>();
        List<ProductSku> skuList = new ArrayList<>();
        for (ProductSaveRequest.Sku s : req.getSkus()) {
            ProductSku sku;
            if (s.getId() != null && existingMap.containsKey(s.getId())) {
                sku = existingMap.get(s.getId());
                // 已有预占 / 销量的 SKU 不允许改低库存
                int minStock = (sku.getSalesCount() == null ? 0 : sku.getSalesCount())
                        + (sku.getLockedStock() == null ? 0 : sku.getLockedStock());
                if (s.getStock() < minStock) {
                    throw new BizException(400, "SKU 库存不能小于已售与预占数量（" + minStock + "）");
                }
                sku.setStock(s.getStock());
            } else {
                sku = new ProductSku();
                sku.setProductId(id);
                sku.setLockedStock(0);
                sku.setSalesCount(0);
                sku.setStock(s.getStock());
            }
            sku.setSpecJson(normalizeSpec(s.getSpecJson()));
            sku.setSkuCode(StringUtils.hasText(s.getSkuCode())
                    ? s.getSkuCode() : sku.getId() != null ? sku.getSkuCode() : "SKU" + id + "-" + (skuList.size() + 1));
            sku.setImage(s.getImage());
            sku.setPrice(s.getPrice());
            if (sku.getId() == null) {
                productSkuMapper.insert(sku);
            } else {
                productSkuMapper.updateById(sku);
            }
            keepIds.add(sku.getId());
            skuList.add(sku);
        }
        checkDuplicateSkuCode(skuList);
        for (ProductSku old : existing) {
            if (!keepIds.contains(old.getId())) {
                if ((old.getSalesCount() != null && old.getSalesCount() > 0)
                        || (old.getLockedStock() != null && old.getLockedStock() > 0)) {
                    throw new BizException(400, "存在已售或预占的 SKU，不能删除");
                }
                productSkuMapper.deleteById(old.getId());
            }
        }
        Map<String, Object> data = toDetailMap(product, true);
        data.put("skus", skuList);
        return data;
    }

    @Transactional
    public void changeStatus(Long id, String status) {
        SecurityUtils.requireRole(RoleEnum.MERCHANT);
        Product product = requireProduct(id);
        assertOwner(product);
        if (!"ON_SALE".equals(status) && !"OFF_SALE".equals(status)) {
            throw new BizException(400, "非法的商品状态");
        }
        if ("ON_SALE".equals(status)) {
            long skuCount = productSkuMapper.selectCount(
                    new LambdaQueryWrapper<ProductSku>().eq(ProductSku::getProductId, id));
            if (skuCount == 0) {
                throw new BizException(400, "上架前必须至少配置一个 SKU");
            }
        }
        productMapper.update(null, new LambdaUpdateWrapper<Product>()
                .eq(Product::getId, id).set(Product::getStatus, status));
    }

    public List<Category> categories() {
        return categoryMapper.selectList(new LambdaQueryWrapper<Category>()
                .eq(Category::getStatus, "ENABLED").orderByAsc(Category::getSort));
    }

    public Product requireProduct(Long id) {
        Product product = productMapper.selectById(id);
        if (product == null) {
            throw new BizException(404, "商品不存在");
        }
        return product;
    }

    private void assertOwner(Product product) {
        if (!product.getMerchantId().equals(SecurityUtils.currentUserId())) {
            throw new BizException(403, "只能操作本店商品");
        }
    }

    private void checkCategory(Long categoryId) {
        Category category = categoryMapper.selectById(categoryId);
        if (category == null || !"ENABLED".equals(category.getStatus())) {
            throw new BizException(400, "类目不存在或已停用");
        }
    }

    private String normalizeSpec(String specJson) {
        if (!StringUtils.hasText(specJson)) {
            return "{}";
        }
        try {
            new com.fasterxml.jackson.databind.ObjectMapper().readTree(specJson);
            return specJson;
        } catch (Exception e) {
            throw new BizException(400, "规格 specJson 必须是合法 JSON");
        }
    }

    private void checkDuplicateSkuCode(List<ProductSku> skus) {
        long distinct = skus.stream().map(ProductSku::getSkuCode).distinct().count();
        if (distinct != skus.size()) {
            throw new BizException(400, "SKU 编码重复");
        }
        for (ProductSku sku : skus) {
            Long count = productSkuMapper.selectCount(new LambdaQueryWrapper<ProductSku>()
                    .eq(ProductSku::getSkuCode, sku.getSkuCode())
                    .ne(sku.getId() != null, ProductSku::getId, sku.getId()));
            if (count != null && count > 0) {
                throw new BizException(400, "SKU 编码已存在：" + sku.getSkuCode());
            }
        }
    }

    private Map<String, Object> toDetailMap(Product product, boolean withStock) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", product.getId());
        map.put("categoryId", product.getCategoryId());
        Category category = categoryMapper.selectById(product.getCategoryId());
        map.put("categoryName", category != null ? category.getName() : null);
        map.put("name", product.getName());
        map.put("subtitle", product.getSubtitle());
        map.put("mainImage", product.getMainImage());
        map.put("detail", product.getDetail());
        map.put("status", product.getStatus());
        map.put("salesCount", product.getSalesCount());
        map.put("createdAt", product.getCreatedAt());
        List<Map<String, Object>> skuList = productSkuMapper
                .selectList(new LambdaQueryWrapper<ProductSku>().eq(ProductSku::getProductId, product.getId()))
                .stream().map(sku -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("id", sku.getId());
                    m.put("specJson", sku.getSpecJson());
                    m.put("skuCode", sku.getSkuCode());
                    m.put("image", sku.getImage());
                    m.put("price", sku.getPrice());
                    m.put("stock", sku.getStock());
                    if (withStock) {
                        m.put("lockedStock", sku.getLockedStock());
                    }
                    m.put("salesCount", sku.getSalesCount());
                    return m;
                }).toList();
        map.put("skus", skuList);
        return map;
    }
}
