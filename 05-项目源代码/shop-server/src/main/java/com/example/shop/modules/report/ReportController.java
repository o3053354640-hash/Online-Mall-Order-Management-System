package com.example.shop.modules.report;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/export")
    public void export(@RequestParam String type,
                       @RequestParam(defaultValue = "xlsx") String format,
                       @RequestParam(required = false) String start,
                       @RequestParam(required = false) String end,
                       HttpServletResponse response) throws IOException {
        String filename = URLEncoder.encode(
                type + "-report-" + System.currentTimeMillis() + "." + format.toLowerCase(),
                StandardCharsets.UTF_8);
        response.setContentType("csv".equalsIgnoreCase(format)
                ? "text/csv;charset=UTF-8"
                : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + filename);
        reportService.export(type, format, start, end, response.getOutputStream());
    }
}
