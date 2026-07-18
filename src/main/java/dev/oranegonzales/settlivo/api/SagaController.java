package dev.oranegonzales.settlivo.api;

import dev.oranegonzales.settlivo.application.SagaApplicationService;
import dev.oranegonzales.settlivo.application.SagaQueryService;
import dev.oranegonzales.settlivo.domain.SagaStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@Validated
@RestController
@RequestMapping("/api/v1/sagas")
public class SagaController {

    private static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    private static final String IDEMPOTENCY_REPLAYED = "Idempotency-Replayed";

    private final SagaApplicationService applicationService;
    private final SagaQueryService queryService;

    public SagaController(SagaApplicationService applicationService, SagaQueryService queryService) {
        this.applicationService = applicationService;
        this.queryService = queryService;
    }

    @PostMapping
    public ResponseEntity<SagaResponse> create(
            @Valid @RequestBody CreateSagaRequest request,
            @RequestHeader(IDEMPOTENCY_KEY)
            @Pattern(
                    regexp = "[A-Za-z0-9._:-]{16,128}",
                    message = "must be 16-128 safe characters")
            String idempotencyKey) {
        var result = applicationService.create(request, idempotencyKey);
        SagaResponse response = SagaResponse.from(result.saga(), result.replayed(), List.of());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(response.id())
                .toUri();
        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status)
                .location(location)
                .header(IDEMPOTENCY_REPLAYED, Boolean.toString(result.replayed()))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(response);
    }

    @GetMapping("/{sagaId}")
    public ResponseEntity<SagaResponse> get(@PathVariable UUID sagaId) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(SagaResponse.from(queryService.get(sagaId), false, queryService.timeline(sagaId)));
    }

    @GetMapping
    public ResponseEntity<List<SagaResponse>> recent(
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int limit,
            @RequestParam(required = false) SagaStatus status) {
        List<SagaResponse> response = queryService.recent(limit, status)
                .stream()
                .map(SagaResponse::summary)
                .toList();
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(response);
    }

    @GetMapping("/{sagaId}/events")
    public ResponseEntity<List<SagaEventResponse>> events(@PathVariable UUID sagaId) {
        List<SagaEventResponse> response = queryService.timeline(sagaId)
                .stream()
                .map(SagaEventResponse::from)
                .toList();
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(response);
    }
}
