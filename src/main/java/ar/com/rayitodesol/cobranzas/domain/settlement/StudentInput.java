package ar.com.rayitodesol.cobranzas.domain.settlement;

import java.time.LocalDate;
import java.util.Set;

/**
 * Alumno tal como lo necesita la generación.
 *
 * @param scheduleOptionId jornada del alumno; puede ser null si falta
 * @param paidEnrollmentYears ciclos lectivos con la matrícula pagada en un solo pago
 */
public record StudentInput(String id, String familyId, String scheduleOptionId, LocalDate enrolledFrom,
		LocalDate withdrawnFrom, Set<Integer> paidEnrollmentYears) {

	public StudentInput {
		paidEnrollmentYears = Set.copyOf(paidEnrollmentYears);
	}
}
