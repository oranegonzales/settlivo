package dev.oranegonzales.settlivo.api;

import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ApiIndexController {

    @GetMapping
    public Map<String, Object> index() {
        return Map.of(
                "name", "Settlivo",
                "purpose", "Event-driven payout reliability sandbox",
                "realMoney", false,
                "version", "v1",
                "endpoints", List.of(
                        "POST /api/v1/payouts",
                        "GET /api/v1/payouts/{payoutId}",
                        "GET /actuator/health"));
    }
}
