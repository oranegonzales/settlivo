package dev.oranegonzales.settlivo.api;

import dev.oranegonzales.settlivo.domain.PayoutService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@Validated
@RestController
@RequestMapping("/api/v1/payouts")
public class PayoutController {

    private static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    private static final String IDEMPOTENCY_REPLAYED = "Idempotency-Replayed";

    private final PayoutService payoutService;

    public PayoutController(PayoutService payoutService) {
        this.payoutService = payoutService;
    }

    @PostMapping
    public ResponseEntity<PayoutResponse> create(
            @Valid @RequestBody CreatePayoutRequest request,
            @RequestHeader(IDEMPOTENCY_KEY)
            @Pattern(
                    regexp = "[A-Za-z0-9._:-]{16,128}",
                    message = "must be 16-128 safe characters")
            String idempotencyKey) {
        var result = payoutService.create(request, idempotencyKey);
        var response = PayoutResponse.from(result.payout(), result.replayed());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(response.id())
                .toUri();

        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status)
                .location(location)
                .header(IDEMPOTENCY_REPLAYED, Boolean.toString(result.replayed()))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(response);
    }

    @GetMapping("/{payoutId}")
    public ResponseEntity<PayoutResponse> get(@PathVariable UUID payoutId) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(PayoutResponse.from(payoutService.get(payoutId), false));
    }
}
