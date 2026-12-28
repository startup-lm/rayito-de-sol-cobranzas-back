package ar.com.rayitodesol.cobranzas.domain.settlement;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;

/**
 * Línea generada para un alumno. Los campos de matrícula son null en los demás tipos.
 */
public record GeneratedLine(String studentId, String familyId, ChargeKind kind, String label, long amount,
		String scheduleOptionId, Integer enrollmentYear, Integer installment, Integer installments) {
}
