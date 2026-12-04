package com.grantora.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class HealthController {

    @GetMapping("/")
    public String health() {
        return "Grantora Backend is Running!";
    }

    @GetMapping("/api/health")
    public Map<String, String> apiHealth() {
        return Map.of(
                "status", "UP",
                "service", "Grantora"
        );
    }
}
