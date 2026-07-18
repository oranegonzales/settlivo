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
                "purpose", "Event-sourced payout saga orchestration sandbox",
                "realMoney", false,
                "version", "v1",
                "endpoints", List.of(
                        "POST /api/v1/sagas",
                        "GET /api/v1/sagas",
                        "GET /api/v1/sagas/{sagaId}",
                        "GET /api/v1/sagas/{sagaId}/events",
                        "GET /api/v1/chaos/providers",
                        "PUT /api/v1/chaos/providers/{provider}",
                        "GET /api/v1/dead-letters",
                        "POST /api/v1/dead-letters/{id}/replay",
                        "GET /actuator/health"));
    }
}
