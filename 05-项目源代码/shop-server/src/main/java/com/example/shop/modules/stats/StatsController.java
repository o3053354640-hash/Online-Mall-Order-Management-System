package com.example.shop.modules.stats;

import com.example.shop.common.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/stats")
public class StatsController {

    private final StatsService statsService;

    public StatsController(StatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping("/sales")
    public Result<Map<String, Object>> sales(@RequestParam(defaultValue = "day") String dim,
                                             @RequestParam(required = false) String start,
                                             @RequestParam(required = false) String end,
                                             @RequestParam(required = false) Integer limit) {
        return Result.ok(statsService.sales(dim, start, end, limit));
    }

    @GetMapping("/overview")
    public Result<Map<String, Object>> overview(@RequestParam(required = false) String start,
                                                @RequestParam(required = false) String end) {
        return Result.ok(statsService.overview(start, end));
    }

    @PostMapping("/summary/refresh")
    public Result<Map<String, Object>> refresh(@RequestBody(required = false) Map<String, String> body) {
        return Result.ok(statsService.refreshSummary(
                body != null ? body.get("start") : null, body != null ? body.get("end") : null));
    }
}
