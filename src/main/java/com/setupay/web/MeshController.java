package com.setupay.web;

import com.setupay.mesh.Device;
import com.setupay.mesh.MeshSimulator;
import com.setupay.service.AnalyticsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class MeshController {

    private final MeshSimulator meshSimulator;
    private final AnalyticsService analyticsService;

    public MeshController(MeshSimulator meshSimulator, AnalyticsService analyticsService) {
        this.meshSimulator = meshSimulator;
        this.analyticsService = analyticsService;
    }

    @GetMapping("/mesh")
    public Map<String, Object> mesh() {
        List<Device> devices = meshSimulator.devices();
        return Map.of("devices", devices, "links", meshSimulator.links());
    }

    @GetMapping("/analytics")
    public AnalyticsService.Analytics analytics() {
        return analyticsService.analytics();
    }
}
