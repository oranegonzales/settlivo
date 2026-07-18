package dev.oranegonzales.settlivo.provider;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChaosProfileService {

    public static final List<String> DEFAULT_PROVIDERS = List.of(
            "sandbox-bank",
            "sandbox-wallet",
            "sandbox-card");

    private final ChaosProfileDao chaosProfileDao;
    private final ProviderCircuitBreakers circuitBreakers;
    private final Clock clock;

    public ChaosProfileService(
            ChaosProfileDao chaosProfileDao,
            ProviderCircuitBreakers circuitBreakers,
            Clock clock) {
        this.chaosProfileDao = chaosProfileDao;
        this.circuitBreakers = circuitBreakers;
        this.clock = clock;
    }

    public ChaosProfile get(String provider) {
        return chaosProfileDao.find(provider).orElseGet(() -> ChaosProfile.normal(provider, clock.instant()));
    }

    public List<ChaosProfile> list() {
        Map<String, ChaosProfile> profiles = new LinkedHashMap<>();
        DEFAULT_PROVIDERS.forEach(provider -> profiles.put(provider, ChaosProfile.normal(provider, clock.instant())));
        chaosProfileDao.findAll().forEach(profile -> profiles.put(profile.provider(), profile));
        return List.copyOf(profiles.values());
    }

    @Transactional
    public ChaosProfile update(
            String provider,
            ProviderMode mode,
            int delayMs,
            int settlementPendingChecks) {
        ChaosProfile profile = new ChaosProfile(
                provider,
                mode,
                delayMs,
                settlementPendingChecks,
                clock.instant());
        chaosProfileDao.upsert(profile);
        circuitBreakers.reset(provider);
        return profile;
    }

    @Transactional
    public ChaosProfile reset(String provider) {
        chaosProfileDao.delete(provider);
        circuitBreakers.reset(provider);
        return ChaosProfile.normal(provider, clock.instant());
    }
}
