package dev.oranegonzales.settlivo.provider;

public class CircuitOpenException extends RuntimeException {

    public CircuitOpenException(String provider) {
        super("Provider circuit is open for %s".formatted(provider));
    }
}
