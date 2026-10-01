package com.example.shop.job;

import com.example.shop.modules.stats.mapper.StatsQueryMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * 每日凌晨重刷按日汇总表（幂等：先删后插）。
 */
@Component
public class SummaryRefreshJob {

    private static final Logger log = LoggerFactory.getLogger(SummaryRefreshJob.class);

    private final StatsQueryMapper statsQueryMapper;

    public SummaryRefreshJob(StatsQueryMapper statsQueryMapper) {
        this.statsQueryMapper = statsQueryMapper;
    }

    @Scheduled(cron = "0 0 2 * * ?")
    public void refresh() {
        LocalDate today = LocalDate.now();
        for (LocalDate d = today.minusDays(1); !d.isAfter(today); d = d.plusDays(1)) {
            try {
                statsQueryMapper.deleteSummary(d);
                statsQueryMapper.insertSummary(d);
            } catch (Exception e) {
                log.error("汇总表重刷失败 {}", d, e);
            }
        }
        log.info("按日汇总表重刷完成");
    }
}
