package com.example.shop.modules.report;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.shop.modules.log.OperationLogService;
import com.example.shop.modules.order.entity.OrderInfo;
import com.example.shop.modules.order.mapper.OrderMapper;
import com.example.shop.modules.stats.mapper.StatsQueryMapper;
import com.example.shop.security.LoginUser;
import com.example.shop.security.SecurityUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 报表导出：按筛选条件分页拉取，上限 5 万行（技术方案 6.5）。
 */
@Service
public class ReportService {

    static final long MAX_ROWS = 50_000;
    static final int BATCH = 2000;

    private static final String[] ORDER_HEADERS = {
            "订单号", "状态", "用户ID", "商品总额", "优惠金额", "运费", "实付金额",
            "退款金额", "下单时间", "支付时间", "发货时间", "完成时间", "取消时间"};

    private final OrderMapper orderMapper;
    private final StatsQueryMapper statsQueryMapper;
    private final OperationLogService operationLogService;

    public ReportService(OrderMapper orderMapper, StatsQueryMapper statsQueryMapper,
                         OperationLogService operationLogService) {
        this.orderMapper = orderMapper;
        this.statsQueryMapper = statsQueryMapper;
        this.operationLogService = operationLogService;
    }

    public void export(String type, String format, String start, String end,
                       OutputStream out) throws IOException {
        LoginUser user = SecurityUtils.current();
        LocalDate s = start != null && !start.isBlank() ? LocalDate.parse(start.trim()) : LocalDate.now().minusDays(29);
        LocalDate e = end != null && !end.isBlank() ? LocalDate.parse(end.trim()) : LocalDate.now();
        if (s.isAfter(e)) {
            throw new com.example.shop.common.BizException(400, "开始日期不能晚于结束日期");
        }

        if ("csv".equalsIgnoreCase(format)) {
            exportCsv(type, s, e, out);
        } else if ("xlsx".equalsIgnoreCase(format)) {
            exportXlsx(type, s, e, out);
        } else {
            throw new com.example.shop.common.BizException(400, "format 仅支持 xlsx / csv");
        }
        operationLogService.log(user.id(), user.username(), "REPORT_EXPORT", "report",
                type + "/" + format, "导出 " + s + "~" + e, null);
    }

    private void exportCsv(String type, LocalDate s, LocalDate e, OutputStream out) {
        // UTF-8 带 BOM，Excel 打开中文无乱码
        PrintWriter writer = new PrintWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        writer.write('﻿');
        if ("order".equals(type)) {
            writer.println(String.join(",", ORDER_HEADERS));
            long pageNo = 1;
            long exported = 0;
            while (exported < MAX_ROWS) {
                Page<OrderInfo> page = queryOrderPage(pageNo, s, e);
                if (page.getRecords().isEmpty()) {
                    break;
                }
                for (OrderInfo o : page.getRecords()) {
                    writer.println(orderRow(o));
                    exported++;
                }
                if (page.getRecords().size() < BATCH) {
                    break;
                }
                pageNo++;
            }
        } else if ("sales".equals(type)) {
            writer.println("日期,净销售额,订单数,退款金额,购买用户数,客单价");
            for (Map<String, Object> row : statsQueryMapper.dayTrend(s, e)) {
                writer.println(csvDayRow(row));
            }
        } else {
            throw new com.example.shop.common.BizException(400, "type 仅支持 order / sales");
        }
        writer.flush();
    }

    private void exportXlsx(String type, LocalDate s, LocalDate e, OutputStream out) throws IOException {
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(500)) {
            Sheet sheet = workbook.createSheet("report");
            Row header = sheet.createRow(0);
            String[] headers = "order".equals(type) ? ORDER_HEADERS
                    : new String[]{"日期", "净销售额", "订单数", "退款金额", "购买用户数", "客单价"};
            for (int i = 0; i < headers.length; i++) {
                Cell cell = header.createCell(i);
                cell.setCellValue(headers[i]);
            }
            int rowIdx = 1;
            if ("order".equals(type)) {
                long pageNo = 1;
                while (rowIdx - 1 < MAX_ROWS) {
                    Page<OrderInfo> page = queryOrderPage(pageNo, s, e);
                    if (page.getRecords().isEmpty()) {
                        break;
                    }
                    for (OrderInfo o : page.getRecords()) {
                        Row row = sheet.createRow(rowIdx++);
                        Object[] values = orderValues(o);
                        for (int i = 0; i < values.length; i++) {
                            Cell cell = row.createCell(i);
                            if (values[i] instanceof BigDecimal bd) {
                                cell.setCellValue(bd.doubleValue());
                            } else if (values[i] instanceof Number n) {
                                cell.setCellValue(n.doubleValue());
                            } else if (values[i] != null) {
                                cell.setCellValue(String.valueOf(values[i]));
                            }
                        }
                    }
                    if (page.getRecords().size() < BATCH) {
                        break;
                    }
                    pageNo++;
                }
            } else if ("sales".equals(type)) {
                for (Map<String, Object> r : statsQueryMapper.dayTrend(s, e)) {
                    Row row = sheet.createRow(rowIdx++);
                    Object[] values = {String.valueOf(r.get("dt")), r.get("salesAmount"), r.get("orderCnt"),
                            r.get("refundAmount"), r.get("buyerCnt"), r.get("avgOrderValue")};
                    for (int i = 0; i < values.length; i++) {
                        Cell cell = row.createCell(i);
                        if (values[i] instanceof BigDecimal bd) {
                            cell.setCellValue(bd.doubleValue());
                        } else if (values[i] instanceof Number n) {
                            cell.setCellValue(n.doubleValue());
                        } else if (values[i] != null) {
                            cell.setCellValue(String.valueOf(values[i]));
                        }
                    }
                }
            } else {
                throw new com.example.shop.common.BizException(400, "type 仅支持 order / sales");
            }
            workbook.write(out);
            workbook.dispose();
        }
    }

    private Page<OrderInfo> queryOrderPage(long pageNo, LocalDate s, LocalDate e) {
        LambdaQueryWrapper<OrderInfo> qw = new LambdaQueryWrapper<>();
        qw.ge(OrderInfo::getCreatedAt, s.atStartOfDay());
        qw.lt(OrderInfo::getCreatedAt, e.plusDays(1).atStartOfDay());
        qw.orderByAsc(OrderInfo::getCreatedAt);
        return orderMapper.selectPage(new Page<>(pageNo, BATCH), qw);
    }

    private Object[] orderValues(OrderInfo o) {
        return new Object[]{o.getOrderNo(), o.getStatus(), o.getUserId(), o.getTotalAmount(),
                o.getDiscountAmount(), o.getFreightAmount(), o.getPayAmount(), o.getRefundAmount(),
                fmt(o.getCreatedAt()), fmt(o.getPaidAt()), fmt(o.getShippedAt()),
                fmt(o.getCompletedAt()), fmt(o.getCancelledAt())};
    }

    private String orderRow(OrderInfo o) {
        List<String> cells = new ArrayList<>();
        for (Object v : orderValues(o)) {
            cells.add(csv(v));
        }
        return String.join(",", cells);
    }

    private String csvDayRow(Map<String, Object> r) {
        return csv(r.get("dt")) + "," + csv(r.get("salesAmount")) + "," + csv(r.get("orderCnt")) + ","
                + csv(r.get("refundAmount")) + "," + csv(r.get("buyerCnt")) + "," + csv(r.get("avgOrderValue"));
    }

    private String csv(Object v) {
        if (v == null) {
            return "";
        }
        String s = String.valueOf(v);
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return '"' + s.replace("\"", "\"\"") + '"';
        }
        return s;
    }

    private String fmt(LocalDateTime t) {
        return t == null ? null : t.toString().replace('T', ' ');
    }
}
