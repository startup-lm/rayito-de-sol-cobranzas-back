package ar.com.rayitodesol.cobranzas.domain.fee;

public record ChargeLine(ChargeKind kind, String label, long amount) implements FeeLine {
}
