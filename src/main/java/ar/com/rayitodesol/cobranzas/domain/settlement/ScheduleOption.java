package ar.com.rayitodesol.cobranzas.domain.settlement;

/** Jornada con sus precios. {@code monthlyFee} y {@code enrollmentFee} son pesos enteros; 0 significa sin precio. */
public record ScheduleOption(String id, String roomGroup, String name, long monthlyFee, long enrollmentFee) {
}
