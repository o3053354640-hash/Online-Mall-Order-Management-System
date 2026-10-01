package com.example.shop.modules.stats;

import com.example.shop.modules.log.OperationLogService;
import com.example.shop.modules.stats.mapper.StatsQueryMapper;
import com.example.shop.security.LoginUser;
import com.example.shop.security.SecurityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class StatsService {

    private static final Logger log = LoggerFactory.getLogger(StatsService.class);
    private static final int DEFAULT_LIMIT = 20;

    private final StatsQueryMapper statsQueryMapper;
    private final OperationLogService operationLogService;

    public StatsService(StatsQueryMapper statsQueryMapper, OperationLogService operationLogService) {
        this.statsQueryMapper = statsQueryMapper;
        this.operationLogService = operationLogService;
    }

    /**
     * 统计查询。dim=day 走按日汇总表；dim=sku/category 走明细实时聚合。
     */
    public Map<String, Object> sales(String dim, String start, String end, Integer limit) {
        LocalDate s = parseDate(start, LocalDate.now().minusDays(29));
        LocalDate e = parseDate(end, LocalDate.now());
        int top = limit == null || limit < 1 ? DEFAULT_LIMIT : Math.min(limit, 200);

        Map<String, Object> data = new HashMap<>();
        data.put("start", s.toString());
        data.put("end", e.toString());
        switch (dim == null ? "day" : dim) {
            case "day" -> data.put("rows", statsQueryMapper.dayTrend(s, e));
            case "sku" -> data.put("rows", statsQueryMapper.bySku(
                    s.atStartOfDay().toString().replace('T', ' '), e.plusDays(1).atStartOfDay().toString().replace('T', ' '), top));
            case "category" -> data.put("rows", statsQueryMapper.byCategory(
                    s.atStartOfDay().toString().replace('T', ' '), e.plusDays(1).atStartOfDay().toString().replace('T', ' '), top));
            default -> throw new com.example.shop.common.BizException(400, "dim 仅支持 day / sku / category");
        }
        return data;
    }

    public Map<String, Object> overview(String start, String end) {
        LocalDate s = parseDate(start, LocalDate.now().minusDays(29));
        LocalDate e = parseDate(end, LocalDate.now());
        Map<String, Object> data = new HashMap<>();
        data.put("start", s.toString());
        data.put("end", e.toString());
        data.putAll(statsQueryMapper.overview(
                s.atStartOfDay().toString().replace('T', ' '), e.plusDays(1).atStartOfDay().toString().replace('T', ' ')));
        List<Map<String, Object>> today = statsQueryMapper.dayTrend(LocalDate.now(), LocalDate.now());
        data.put("today", today.isEmpty() ? null : today.get(0));
        return data;
    }

    /**
     * 重刷按日汇总表（区间），先删后插、幂等可重试。
     */
    public Map<String, Object> refreshSummary(String start, String end) {
        LoginUser user = SecurityUtils.current();
        LocalDate s = parseDate(start, LocalDate.now().minusDays(7));
        LocalDate e = parseDate(end, LocalDate.now());
        int days = 0;
        for (LocalDate d = s; !d.isAfter(e); d = d.plusDays(1)) {
            statsQueryMapper.deleteSummary(d);
            statsQueryMapper.insertSummary(d);
            days++;
        }
        log.info("sales_day_summary 重刷完成 {} ~ {} 共 {} 天", s, e, days);
        operationLogService.log(user.id(), user.username(), "STATS_REFRESH", "sales_day_summary",
                s + "~" + e, "重刷 " + days + " 天汇总", null);
        Map<String, Object> data = new HashMap<>();
        data.put("refreshedDays", days);
        data.put("start", s.toString());
        data.put("end", e.toString());
        return data;
    }

    private LocalDate parseDate(String raw, LocalDate fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (Exception e) {
            try {
                return LocalDateTime.parse(raw.trim().replace(' ', 'T')).toLocalDate();
            } catch (Exception ex) {
                return fallback;
            }
        }
    }
}
