package com.example.shop.modules.order;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.shop.common.BizException;
import com.example.shop.common.PageResult;
import com.example.shop.common.enums.OrderStatus;
import com.example.shop.common.enums.RoleEnum;
import com.example.shop.modules.address.entity.Address;
import com.example.shop.modules.address.mapper.AddressMapper;
import com.example.shop.modules.cart.entity.CartItem;
import com.example.shop.modules.cart.mapper.CartItemMapper;
import com.example.shop.modules.log.OperationLogService;
import com.example.shop.modules.order.dto.OrderCreateRequest;
import com.example.shop.modules.order.entity.OrderInfo;
import com.example.shop.modules.order.entity.OrderItem;
import com.example.shop.modules.order.entity.OrderStatusLog;
import com.example.shop.modules.order.entity.PromotionRule;
import com.example.shop.modules.order.mapper.OrderItemMapper;
import com.example.shop.modules.order.mapper.OrderMapper;
import com.example.shop.modules.order.mapper.OrderStatusLogMapper;
import com.example.shop.modules.order.mapper.PromotionRuleMapper;
import com.example.shop.modules.product.entity.Product;
import com.example.shop.modules.product.entity.ProductSku;
import com.example.shop.modules.product.mapper.ProductMapper;
import com.example.shop.modules.product.mapper.ProductSkuMapper;
import com.example.shop.modules.shipment.entity.Shipment;
import com.example.shop.modules.shipment.mapper.ShipmentMapper;
import com.example.shop.security.LoginUser;
import com.example.shop.security.SecurityUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OrderService {

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final OrderStatusLogMapper statusLogMapper;
    private final CartItemMapper cartItemMapper;
    private final ProductSkuMapper productSkuMapper;
    private final ProductMapper productMapper;
    private final AddressMapper addressMapper;
    private final PromotionRuleMapper promotionRuleMapper;
    private final OrderNoGenerator orderNoGenerator;
    private final OrderStateMachine stateMachine;
    private final OperationLogService operationLogService;
    private final ShipmentMapper shipmentMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public OrderService(OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                        OrderStatusLogMapper statusLogMapper, CartItemMapper cartItemMapper,
                        ProductSkuMapper productSkuMapper, ProductMapper productMapper,
                        AddressMapper addressMapper, PromotionRuleMapper promotionRuleMapper,
                        OrderNoGenerator orderNoGenerator, OrderStateMachine stateMachine,
                        OperationLogService operationLogService, ShipmentMapper shipmentMapper) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.statusLogMapper = statusLogMapper;
        this.cartItemMapper = cartItemMapper;
        this.productSkuMapper = productSkuMapper;
        this.productMapper = productMapper;
        this.addressMapper = addressMapper;
        this.promotionRuleMapper = promotionRuleMapper;
        this.orderNoGenerator = orderNoGenerator;
        this.stateMachine = stateMachine;
        this.operationLogService = operationLogService;
        this.shipmentMapper = shipmentMapper;
    }

    /**
     * 从购物车勾选项创建订单（单事务：预占库存 → 写订单 → 清理购物车）。
     * 幂等：requestId 命中唯一索引时直接返回已有订单。
     */
    // READ_COMMITTED：并发重复提交命中唯一索引后需重查已提交订单（REPEATABLE READ 快照下不可见），见 create 内兜底逻辑
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> create(OrderCreateRequest req) {
        LoginUser user = SecurityUtils.current();
        SecurityUtils.requireRole(RoleEnum.USER);

        // 幂等令牌：重复提交返回原订单
        if (StringUtils.hasText(req.getRequestId())) {
            OrderInfo exist = orderMapper.selectOne(new LambdaQueryWrapper<OrderInfo>()
                    .eq(OrderInfo::getRequestId, req.getRequestId())
                    .eq(OrderInfo::getUserId, user.id()));
            if (exist != null) {
                Map<String, Object> view = detail(exist.getOrderNo());
                view.put("duplicated", true);
                return view;
            }
        }

        List<CartItem> cartItems = cartItemMapper.selectList(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getUserId, user.id()).eq(CartItem::getSelected, 1));
        if (cartItems.isEmpty()) {
            throw new BizException(400, "请先勾选要结算的商品");
        }

        // 校验商品与库存，并逐 SKU 预占
        List<OrderItem> orderItems = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (CartItem cart : cartItems) {
            ProductSku sku = productSkuMapper.selectById(cart.getSkuId());
            if (sku == null) {
                throw new BizException(400, "购物车中存在失效商品");
            }
            Product product = productMapper.selectById(sku.getProductId());
            if (product == null || !"ON_SALE".equals(product.getStatus())) {
                throw new BizException(400, "商品已下架：" + productName(product, sku));
            }
            int locked = productSkuMapper.lockStock(sku.getId(), cart.getQuantity());
            if (locked == 0) {
                throw new BizException(400, "库存不足：" + product.getName()
                        + "（可售 " + (sku.getStock() - sku.getLockedStock()) + " 件）");
            }
            OrderItem item = new OrderItem();
            item.setProductId(product.getId());
            item.setSkuId(sku.getId());
            item.setCategoryId(product.getCategoryId());
            item.setProductName(product.getName());
            item.setSkuSpec(sku.getSpecJson());
            item.setImage(StringUtils.hasText(sku.getImage()) ? sku.getImage() : product.getMainImage());
            item.setPrice(sku.getPrice());
            item.setQuantity(cart.getQuantity());
            orderItems.add(item);
            total = total.add(sku.getPrice().multiply(BigDecimal.valueOf(cart.getQuantity())));
        }

        // 满减优惠：取当前有效、门槛满足且减免额最大的规则
        PromotionRule best = null;
        LocalDateTime now = LocalDateTime.now();
        for (PromotionRule rule : promotionRuleMapper.selectList(new LambdaQueryWrapper<PromotionRule>()
                .eq(PromotionRule::getStatus, "ENABLED"))) {
            if (!now.isBefore(rule.getStartTime()) && !now.isAfter(rule.getEndTime())
                    && total.compareTo(rule.getThresholdAmount()) >= 0) {
                if (best == null
                        || rule.getReduceAmount().compareTo(best.getReduceAmount()) > 0) {
                    best = rule;
                }
            }
        }
        BigDecimal discount = best != null ? best.getReduceAmount() : BigDecimal.ZERO;
        BigDecimal freight = BigDecimal.ZERO;
        BigDecimal payAmount = total.subtract(discount).max(BigDecimal.ZERO);

        Address address = addressMapper.selectById(req.getAddressId());
        if (address == null || !address.getUserId().equals(user.id())) {
            throw new BizException(400, "收货地址不存在");
        }

        OrderInfo order = new OrderInfo();
        order.setOrderNo(orderNoGenerator.next());
        order.setRequestId(StringUtils.hasText(req.getRequestId()) ? req.getRequestId() : null);
        order.setUserId(user.id());
        order.setStatus(OrderStatus.PENDING_PAYMENT.name());
        order.setTotalAmount(total);
        order.setDiscountAmount(discount);
        order.setFreightAmount(freight);
        order.setPayAmount(payAmount);
        order.setPromotionId(best != null ? best.getId() : null);
        order.setPromotionDesc(best != null ? best.getName() : null);
        order.setAddressSnapshot(toJson(address));
        order.setRemark(req.getRemark());
        order.setRefundAmount(BigDecimal.ZERO);
        order.setVersion(0);
        try {
            orderMapper.insert(order);
        } catch (DuplicateKeyException e) {
            // 并发幂等竞态兜底：先查再插在并发下会同时通过，唯一索引拦截后释放本事务预占库存，返回已存在订单
            if (!StringUtils.hasText(req.getRequestId())) {
                throw e;
            }
            for (OrderItem item : orderItems) {
                productSkuMapper.releaseStock(item.getSkuId(), item.getQuantity());
            }
            OrderInfo exist = orderMapper.selectOne(new LambdaQueryWrapper<OrderInfo>()
                    .eq(OrderInfo::getRequestId, req.getRequestId())
                    .eq(OrderInfo::getUserId, user.id()));
            if (exist == null) {
                throw e;
            }
            Map<String, Object> view = detail(exist.getOrderNo());
            view.put("duplicated", true);
            return view;
        }

        for (OrderItem item : orderItems) {
            item.setOrderId(order.getId());
            item.setOrderNo(order.getOrderNo());
            orderItemMapper.insert(item);
        }
        statusLogMapper.insert(new OrderStatusLog(order.getOrderNo(), null,
                OrderStatus.PENDING_PAYMENT.name(), user.id(), user.username(), "创建订单"));

        // 清理已结算的购物车条目
        cartItemMapper.delete(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getUserId, user.id()).eq(CartItem::getSelected, 1));

        return detail(order.getOrderNo());
    }

    /**
     * 订单列表：按角色过滤数据范围（用户本人 / 商家本店商品相关 / 管理员全部）。
     */
    public PageResult<Map<String, Object>> page(int page, int size, String status, String orderNo) {
        LoginUser user = SecurityUtils.current();
        Page<OrderInfo> p;
        if (user.role() == RoleEnum.MERCHANT) {
            p = orderMapper.selectPageForMerchant(new Page<>(page, size), user.id(), status, orderNo);
        } else {
            LambdaQueryWrapper<OrderInfo> qw = new LambdaQueryWrapper<>();
            if (user.role() == RoleEnum.USER) {
                qw.eq(OrderInfo::getUserId, user.id());
            }
            if (StringUtils.hasText(status)) {
                qw.eq(OrderInfo::getStatus, status);
            }
            if (StringUtils.hasText(orderNo)) {
                qw.like(OrderInfo::getOrderNo, orderNo);
            }
            qw.orderByDesc(OrderInfo::getCreatedAt);
            p = orderMapper.selectPage(new Page<>(page, size), qw);
        }
        List<Map<String, Object>> records = p.getRecords().stream().map(this::toListView).toList();
        return new PageResult<>(p.getTotal(), p.getCurrent(), p.getSize(), records);
    }

    public Map<String, Object> detail(String orderNo) {
        OrderInfo order = requireOrder(orderNo);
        assertOrderVisible(order);
        Map<String, Object> map = toListView(order);
        map.put("remark", order.getRemark());
        map.put("promotionId", order.getPromotionId());
        map.put("preStatus", order.getPreStatus());
        map.put("cancelReason", order.getCancelReason());
        map.put("createdAt", order.getCreatedAt());
        map.put("paidAt", order.getPaidAt());
        map.put("shippedAt", order.getShippedAt());
        map.put("receivedAt", order.getReceivedAt());
        map.put("completedAt", order.getCompletedAt());
        map.put("cancelledAt", order.getCancelledAt());
        List<Map<String, Object>> items = orderItemMapper.selectList(
                        new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderNo, orderNo))
                .stream().map(item -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("id", item.getId());
                    m.put("productId", item.getProductId());
                    m.put("skuId", item.getSkuId());
                    m.put("productName", item.getProductName());
                    m.put("skuSpec", item.getSkuSpec());
                    m.put("image", item.getImage());
                    m.put("price", item.getPrice());
                    m.put("quantity", item.getQuantity());
                    m.put("subtotal", item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity())));
                    return m;
                }).toList();
        map.put("items", items);
        map.put("statusLogs", statusLogMapper.selectList(
                        new LambdaQueryWrapper<OrderStatusLog>().eq(OrderStatusLog::getOrderNo, orderNo))
                .stream().map(log -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("fromStatus", log.getFromStatus());
                    m.put("toStatus", log.getToStatus());
                    m.put("operatorName", log.getOperatorName());
                    m.put("remark", log.getRemark());
                    m.put("createdAt", log.getCreatedAt());
                    return m;
                }).toList());
        return map;
    }

    @Transactional
    public void cancel(String orderNo, String reason) {
        LoginUser user = SecurityUtils.current();
        OrderInfo order = requireOrder(orderNo);
        assertOwner(order, user);
        if (!OrderStatus.PENDING_PAYMENT.name().equals(order.getStatus())) {
            throw new BizException(400, "仅待支付订单可以取消");
        }
        String cause = StringUtils.hasText(reason) ? reason : "用户主动取消";
        stateMachine.transition(order, OrderStatus.CANCELLED, user.id(), user.username(), cause,
                uw -> uw.set(OrderInfo::getCancelledAt, LocalDateTime.now())
                        .set(OrderInfo::getCancelReason, cause));
        releaseOrderStock(orderNo);
        operationLogService.log(user.id(), user.username(), "ORDER_CANCEL", "order", orderNo, cause, null);
    }

    @Transactional
    public void accept(String orderNo) {
        LoginUser user = SecurityUtils.current();
        SecurityUtils.requireRole(RoleEnum.MERCHANT);
        OrderInfo order = requireOrder(orderNo);
        assertMerchantRelated(order, user);
        stateMachine.transition(order, OrderStatus.PENDING_SHIPMENT, user.id(), user.username(), "商家接单",
                uw -> uw.set(OrderInfo::getAcceptedAt, LocalDateTime.now()));
    }

    @Transactional
    public void confirmReceipt(String orderNo) {
        LoginUser user = SecurityUtils.current();
        OrderInfo order = requireOrder(orderNo);
        assertOwner(order, user);
        if (!OrderStatus.SHIPPED.name().equals(order.getStatus())) {
            throw new BizException(400, "订单未发货，不能确认收货");
        }
        stateMachine.transition(order, OrderStatus.RECEIVED, user.id(), user.username(), "用户确认收货",
                uw -> uw.set(OrderInfo::getReceivedAt, LocalDateTime.now()));
        shipmentMapper.update(null, new LambdaUpdateWrapper<Shipment>()
                .eq(Shipment::getOrderNo, orderNo)
                .eq(Shipment::getStatus, "SHIPPED")
                .set(Shipment::getStatus, "RECEIVED"));
    }

    public OrderInfo requireOrder(String orderNo) {
        OrderInfo order = orderMapper.selectOne(
                new LambdaQueryWrapper<OrderInfo>().eq(OrderInfo::getOrderNo, orderNo));
        if (order == null) {
            throw new BizException(404, "订单不存在");
        }
        return order;
    }

    /**
     * 释放订单全部明细的预占库存（取消 / 超时场景）。
     */
    public void releaseOrderStock(String orderNo) {
        for (OrderItem item : orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderNo, orderNo))) {
            productSkuMapper.releaseStock(item.getSkuId(), item.getQuantity());
        }
    }

    private void assertOwner(OrderInfo order, LoginUser user) {
        if (user.role() == RoleEnum.USER && !order.getUserId().equals(user.id())) {
            throw new BizException(403, "无权访问他人订单");
        }
    }

    /**
     * 可见性校验：用户本人 / 商品属于该商家的商家 / 管理员。
     */
    public void assertOrderVisible(OrderInfo order) {
        LoginUser user = SecurityUtils.current();
        switch (user.role()) {
            case USER -> {
                if (!order.getUserId().equals(user.id())) {
                    throw new BizException(403, "无权访问他人订单");
                }
            }
            case MERCHANT -> assertMerchantRelated(order, user);
            case ADMIN -> {
            }
        }
    }

    private void assertMerchantRelated(OrderInfo order, LoginUser user) {
        Long count = orderMapper.selectMerchantOrderCount(order.getOrderNo(), user.id());
        if (count == null || count == 0) {
            throw new BizException(403, "该订单不包含本店商品");
        }
    }

    private Map<String, Object> toListView(OrderInfo order) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("orderNo", order.getOrderNo());
        map.put("userId", order.getUserId());
        map.put("status", order.getStatus());
        map.put("totalAmount", order.getTotalAmount());
        map.put("discountAmount", order.getDiscountAmount());
        map.put("freightAmount", order.getFreightAmount());
        map.put("payAmount", order.getPayAmount());
        map.put("promotionDesc", order.getPromotionDesc());
        map.put("refundAmount", order.getRefundAmount());
        map.put("addressSnapshot", parseJson(order.getAddressSnapshot()));
        map.put("version", order.getVersion());
        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderNo, order.getOrderNo()));
        map.put("itemCount", items.stream().mapToInt(OrderItem::getQuantity).sum());
        map.put("items", items.stream().map(item -> {
            Map<String, Object> m = new HashMap<>();
            m.put("productName", item.getProductName());
            m.put("skuSpec", item.getSkuSpec());
            m.put("image", item.getImage());
            m.put("price", item.getPrice());
            m.put("quantity", item.getQuantity());
            return m;
        }).toList());
        return map;
    }

    private String productName(Product product, ProductSku sku) {
        return product != null ? product.getName() : "SKU-" + sku.getId();
    }

    private String toJson(Address address) {
        try {
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("receiver", address.getReceiver());
            snapshot.put("phone", address.getPhone());
            snapshot.put("province", address.getProvince());
            snapshot.put("city", address.getCity());
            snapshot.put("district", address.getDistrict());
            snapshot.put("detail", address.getDetail());
            return objectMapper.writeValueAsString(snapshot);
        } catch (Exception e) {
            throw new BizException(500, "地址序列化失败");
        }
    }

    private Object parseJson(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            return json;
        }
    }
}
