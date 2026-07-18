package dev.oranegonzales.settlivo.api;

import dev.oranegonzales.settlivo.provider.ChaosProfileService;
import dev.oranegonzales.settlivo.provider.ProviderCircuitBreakers;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/chaos/providers")
public class ChaosController {

    private final ChaosProfileService profileService;
    private final ProviderCircuitBreakers circuitBreakers;

    public ChaosController(
            ChaosProfileService profileService,
            ProviderCircuitBreakers circuitBreakers) {
        this.profileService = profileService;
        this.circuitBreakers = circuitBreakers;
    }

    @GetMapping
    public ResponseEntity<List<ChaosProfileResponse>> list() {
        List<ChaosProfileResponse> response = profileService.list()
                .stream()
                .map(profile -> ChaosProfileResponse.from(
                        profile,
                        circuitBreakers.snapshot(profile.provider())))
                .toList();
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(response);
    }

    @PutMapping("/{provider}")
    public ResponseEntity<ChaosProfileResponse> update(
            @PathVariable
            @Pattern(regexp = "sandbox-[a-z0-9-]{3,32}", message = "must identify a sandbox provider")
            String provider,
            @Valid @RequestBody UpdateChaosProfileRequest request) {
        var profile = profileService.update(
                provider,
                request.mode(),
                request.delayMs(),
                request.settlementPendingChecks());
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ChaosProfileResponse.from(profile, circuitBreakers.snapshot(provider)));
    }

    @DeleteMapping("/{provider}")
    public ResponseEntity<ChaosProfileResponse> reset(
            @PathVariable
            @Pattern(regexp = "sandbox-[a-z0-9-]{3,32}", message = "must identify a sandbox provider")
            String provider) {
        var profile = profileService.reset(provider);
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ChaosProfileResponse.from(profile, circuitBreakers.snapshot(provider)));
    }
}
