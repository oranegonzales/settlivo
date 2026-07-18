package dev.oranegonzales.settlivo.idempotency;

import dev.oranegonzales.settlivo.api.CreateSagaRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

@Component
public class SagaRequestHasher {

    public String hash(CreateSagaRequest request) {
        String canonical = String.join(
                "\n",
                request.accountId().toString(),
                request.amount().toPlainString(),
                request.currency(),
                request.destinationToken(),
                request.provider());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 must be available", exception);
        }
    }
}
