package ar.com.rayitodesol.cobranzas.domain.settlement;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Set;

/**
 * Alumno tal como lo necesita la generación.
 *
 * @param scheduleOptionId jornada del alumno; puede ser null si falta
 * @param paidEnrollmentYears ciclos lectivos con la matrícula pagada en un solo pago
 * @param billedEnrollment lo ya incluido en meses publicados de la matrícula del ciclo que se liquida
 * @param publishedEnrollmentMonths meses publicados que ya traen una cuota de esa matrícula
 */
public record StudentInput(String id, String familyId, String scheduleOptionId, LocalDate enrolledFrom,
		LocalDate withdrawnFrom, Set<Integer> paidEnrollmentYears, long billedEnrollment,
		Set<YearMonth> publishedEnrollmentMonths) {

	public StudentInput {
		paidEnrollmentYears = Set.copyOf(paidEnrollmentYears);
		publishedEnrollmentMonths = Set.copyOf(publishedEnrollmentMonths);
	}

	/** Alumno sin cuotas de matrícula publicadas. */
	public StudentInput(String id, String familyId, String scheduleOptionId, LocalDate enrolledFrom,
			LocalDate withdrawnFrom, Set<Integer> paidEnrollmentYears) {
		this(id, familyId, scheduleOptionId, enrolledFrom, withdrawnFrom, paidEnrollmentYears, 0, Set.of());
	}
}
