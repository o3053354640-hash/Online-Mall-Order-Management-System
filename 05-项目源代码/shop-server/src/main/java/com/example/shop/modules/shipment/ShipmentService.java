package com.example.shop.modules.shipment;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.shop.common.BizException;
import com.example.shop.common.enums.OrderStatus;
import com.example.shop.common.enums.RoleEnum;
import com.example.shop.modules.log.OperationLogService;
import com.example.shop.modules.order.OrderService;
import com.example.shop.modules.order.OrderStateMachine;
import com.example.shop.modules.order.entity.OrderInfo;
import com.example.shop.modules.shipment.entity.LogisticsCompany;
import com.example.shop.modules.shipment.entity.LogisticsTrace;
import com.example.shop.modules.shipment.entity.Shipment;
import com.example.shop.modules.shipment.mapper.LogisticsCompanyMapper;
import com.example.shop.modules.shipment.mapper.LogisticsTraceMapper;
import com.example.shop.modules.shipment.mapper.ShipmentMapper;
import com.example.shop.security.LoginUser;
import com.example.shop.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ShipmentService {

    private final ShipmentMapper shipmentMapper;
    private final LogisticsCompanyMapper logisticsCompanyMapper;
    private final LogisticsTraceMapper logisticsTraceMapper;
    private final OrderService orderService;
    private final OrderStateMachine stateMachine;
    private final OperationLogService operationLogService;

    public ShipmentService(ShipmentMapper shipmentMapper, LogisticsCompanyMapper logisticsCompanyMapper,
                           LogisticsTraceMapper logisticsTraceMapper, OrderService orderService,
                           OrderStateMachine stateMachine, OperationLogService operationLogService) {
        this.shipmentMapper = shipmentMapper;
        this.logisticsCompanyMapper = logisticsCompanyMapper;
        this.logisticsTraceMapper = logisticsTraceMapper;
        this.orderService = orderService;
        this.stateMachine = stateMachine;
        this.operationLogService = operationLogService;
    }

    public List<LogisticsCompany> companies() {
        return logisticsCompanyMapper.selectList(new LambdaQueryWrapper<LogisticsCompany>()
                .orderByAsc(LogisticsCompany::getSort));
    }

    /**
     * 商家发货：填写物流公司与运单号，订单流转为已发货。
     */
    @Transactional
    public Map<String, Object> ship(String orderNo, String companyCode, String trackingNo) {
        LoginUser user = SecurityUtils.current();
        SecurityUtils.requireRole(RoleEnum.MERCHANT);
        OrderInfo order = orderService.requireOrder(orderNo);
        orderService.assertOrderVisible(order);

        if (!OrderStatus.PAID.name().equals(order.getStatus())
                && !OrderStatus.PENDING_SHIPMENT.name().equals(order.getStatus())) {
            throw new BizException(400, "订单不在可发货状态");
        }
        LogisticsCompany company = logisticsCompanyMapper.selectById(companyCode);
        if (company == null) {
            throw new BizException(400, "物流公司不存在");
        }
        if (trackingNo == null || !trackingNo.matches("^[A-Za-z0-9-]{6,32}$")) {
            throw new BizException(400, "运单号须为 6-32 位字母、数字或短横线");
        }

        Shipment shipment = new Shipment();
        shipment.setOrderNo(orderNo);
        shipment.setCompanyCode(company.getCode());
        shipment.setCompanyName(company.getName());
        shipment.setTrackingNo(trackingNo);
        shipment.setStatus("SHIPPED");
        shipment.setShippedAt(LocalDateTime.now());
        try {
            shipmentMapper.insert(shipment);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new BizException(400, "该订单已发货，请勿重复操作");
        }

        stateMachine.transition(order, OrderStatus.SHIPPED, user.id(), user.username(), "商家发货",
                uw -> uw.set(OrderInfo::getShippedAt, LocalDateTime.now()));

        // 模拟物流轨迹
        LocalDateTime now = LocalDateTime.now();
        logisticsTraceMapper.insert(new LogisticsTrace(orderNo, now, "包裹已出库，" + company.getName() + "揽收成功"));
        logisticsTraceMapper.insert(new LogisticsTrace(orderNo, now.minusMinutes(1), "商家已打单，等待快递员揽收"));
        operationLogService.log(user.id(), user.username(), "ORDER_SHIP", "order", orderNo,
                company.getName() + " " + trackingNo, null);

        Map<String, Object> map = new HashMap<>();
        map.put("orderNo", orderNo);
        map.put("companyName", company.getName());
        map.put("trackingNo", trackingNo);
        map.put("shippedAt", shipment.getShippedAt());
        return map;
    }

    /**
     * 物流信息与（模拟）轨迹。用户本人 / 相关商家 / 管理员可见。
     */
    public Map<String, Object> logistics(String orderNo) {
        OrderInfo order = orderService.requireOrder(orderNo);
        orderService.assertOrderVisible(order);
        Shipment shipment = shipmentMapper.selectOne(
                new LambdaQueryWrapper<Shipment>().eq(Shipment::getOrderNo, orderNo));
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("orderNo", orderNo);
        if (shipment != null) {
            Map<String, Object> s = new HashMap<>();
            s.put("companyCode", shipment.getCompanyCode());
            s.put("companyName", shipment.getCompanyName());
            s.put("trackingNo", shipment.getTrackingNo());
            s.put("status", shipment.getStatus());
            s.put("shippedAt", shipment.getShippedAt());
            map.put("shipment", s);
            map.put("traces", logisticsTraceMapper.selectList(
                            new LambdaQueryWrapper<LogisticsTrace>().eq(LogisticsTrace::getOrderNo, orderNo)
                                    .orderByDesc(LogisticsTrace::getTraceTime))
                    .stream().map(t -> {
                        Map<String, Object> m = new HashMap<>();
                        m.put("time", t.getTraceTime());
                        m.put("content", t.getContent());
                        return m;
                    }).toList());
        } else {
            map.put("shipment", null);
            map.put("traces", List.of());
        }
        return map;
    }

    /**
     * 确认收货时联动物流单状态。
     */
    public void markReceived(String orderNo) {
        shipmentMapper.update(null, new LambdaUpdateWrapper<Shipment>()
                .eq(Shipment::getOrderNo, orderNo)
                .eq(Shipment::getStatus, "SHIPPED")
                .set(Shipment::getStatus, "RECEIVED"));
    }
}
