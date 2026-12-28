package ar.com.rayitodesol.cobranzas.domain.settlement;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import java.util.List;

/** Cálculos de la matrícula de un ciclo lectivo. */
public final class Enrollment {

	private Enrollment() {
	}

	/**
	 * Lo que falta de la matrícula de un alumno: el valor menos las cuotas de las liquidaciones ya publicadas.
	 * Cuenta el monto publicado, también si se editó, y nunca baja de 0.
	 *
	 * @param publishedLines líneas de liquidaciones publicadas (cualquier alumno y tipo)
	 */
	public static long pendingAmount(long fee, String studentId, int schoolYear, List<DraftLine> publishedLines) {
		long billed = publishedLines.stream()
				.filter(l -> l.studentId().equals(studentId) && l.kind() == ChargeKind.MATRICULA
						&& l.enrollmentYear() != null && l.enrollmentYear() == schoolYear)
				.mapToLong(DraftLine::amount).sum();
		return Math.max(0, fee - billed);
	}
}
