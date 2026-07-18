package dev.oranegonzales.settlivo.api;

import dev.oranegonzales.settlivo.deadletter.DeadLetterRecord;
import dev.oranegonzales.settlivo.deadletter.DeadLetterService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/dead-letters")
public class DeadLetterController {

    private final DeadLetterService deadLetterService;

    public DeadLetterController(DeadLetterService deadLetterService) {
        this.deadLetterService = deadLetterService;
    }

    @GetMapping
    public ResponseEntity<List<DeadLetterRecord>> recent(
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int limit) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(deadLetterService.recent(limit));
    }

    @GetMapping("/{id}")
    public ResponseEntity<DeadLetterRecord> get(@PathVariable UUID id) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(deadLetterService.get(id));
    }

    @PostMapping("/{id}/replay")
    public ResponseEntity<DeadLetterRecord> replay(@PathVariable UUID id) {
        return ResponseEntity.accepted()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(deadLetterService.replay(id));
    }
}
