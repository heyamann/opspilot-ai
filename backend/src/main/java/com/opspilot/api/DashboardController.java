package com.opspilot.api;

import com.opspilot.api.dto.DashboardDtos;
import com.opspilot.service.DashboardService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
@Tag(name = "Dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/summary")
    public DashboardDtos.Summary summary() {
        return dashboardService.summary();
    }

    @GetMapping("/metrics")
    public DashboardDtos.Metrics metrics() {
        return dashboardService.metrics();
    }
}
