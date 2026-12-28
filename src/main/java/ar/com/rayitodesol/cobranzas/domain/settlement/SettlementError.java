package ar.com.rayitodesol.cobranzas.domain.settlement;

/** Alumno que no se pudo liquidar, por ejemplo porque no tiene precio. */
public record SettlementError(String studentId, String familyId, String message) {
}
