package ar.com.rayitodesol.cobranzas.domain.settlement;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Genera las líneas de un mes. Portado de {@code generateSettlement} del front. */
public final class SettlementGenerator {

	private SettlementGenerator() {
	}

	public static GeneratedSettlement generate(YearMonth period, SettlementSettings settings,
			List<StudentInput> students) {
		List<GeneratedLine> lines = new ArrayList<>();
		List<SettlementError> errors = new ArrayList<>();
		for (StudentInput student : students) {
			if (!isActiveIn(student, period)) {
				continue;
			}
			generateStudent(period, settings, student, lines, errors);
		}
		return new GeneratedSettlement(List.copyOf(lines), List.copyOf(errors));
	}

	/** Activo en el mes: ya dio de alta y la baja, si hay, es posterior al último día. */
	public static boolean isActiveIn(StudentInput student, YearMonth period) {
		boolean started = !student.enrolledFrom().isAfter(period.atEndOfMonth());
		boolean withdrawn = student.withdrawnFrom() != null && !student.withdrawnFrom().isAfter(period.atEndOfMonth());
		return started && !withdrawn;
	}

	/** Cuota {@code index} (desde 1) de {@code total}: partes iguales redondeadas a 100; la última lleva el resto. */
	public static long enrollmentInstallment(long fee, int index, int total) {
		long base = roundToHundreds(BigDecimal.valueOf(fee).divide(BigDecimal.valueOf(total), 10, RoundingMode.HALF_UP));
		return index < total ? base : fee - base * (total - 1);
	}

	/**
	 * Monto de la cuota de matrícula de {@code period}: lo que falta cobrar (el valor menos lo ya publicado) se
	 * reparte entre los meses del ciclo que todavía no están publicados. Devuelve null si el mes no es una cuota
	 * pendiente de ese alumno.
	 */
	public static Long enrollmentInstallmentFor(long fee, StudentInput student, YearMonth period,
			List<YearMonth> months) {
		List<YearMonth> open = months.stream().filter(m -> !student.publishedEnrollmentMonths().contains(m)).toList();
		int index = open.indexOf(period);
		if (index < 0) {
			return null;
		}
		return enrollmentInstallment(Math.max(0, fee - student.billedEnrollment()), index + 1, open.size());
	}

	/**
	 * Cuota del mes de alta: (días del mes - día de alta + 1) / días del mes, al múltiplo de 100 más cercano.
	 * Regla provisoria, a confirmar con el cliente.
	 */
	public static long proratedFee(long fee, LocalDate enrolledFrom) {
		int days = YearMonth.from(enrolledFrom).lengthOfMonth();
		int remaining = days - enrolledFrom.getDayOfMonth() + 1;
		return roundToHundreds(
				BigDecimal.valueOf(fee).multiply(BigDecimal.valueOf(remaining)).divide(BigDecimal.valueOf(days), 10,
						RoundingMode.HALF_UP));
	}

	private static long roundToHundreds(BigDecimal value) {
		return value.divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValueExact() * 100;
	}

	/** Genera las líneas de un alumno y devuelve el error si no tiene precio. */
	public static void generateStudent(YearMonth period, SettlementSettings settings, StudentInput student,
			List<GeneratedLine> lines, List<SettlementError> errors) {
		ScheduleOption option = settings.option(student.scheduleOptionId());
		if (option == null || option.monthlyFee() <= 0) {
			String message = option == null ? "Falta la jornada del alumno"
					: "Falta el precio de " + option.roomGroup() + " · " + option.name();
			errors.add(new SettlementError(student.id(), student.familyId(), message));
			return;
		}
		boolean startsThisMonth = YearMonth.from(student.enrolledFrom()).equals(period);
		long cuota = startsThisMonth && student.enrolledFrom().getDayOfMonth() > 1
				? proratedFee(option.monthlyFee(), student.enrolledFrom())
				: option.monthlyFee();
		lines.add(new GeneratedLine(student.id(), student.familyId(), ChargeKind.CUOTA, "Cuota " + option.name(),
				cuota, option.id(), null, null, null));

		if (settings.materialsMonths().getOrDefault(option.id(), Set.of()).contains(period)) {
			lines.add(new GeneratedLine(student.id(), student.familyId(), ChargeKind.MATERIALES, "Materiales",
					settings.materialsAmount(), option.id(), null, null, null));
		}

		List<YearMonth> months = settings.enrollmentMonths();
		int position = months.indexOf(period);
		int year = settings.enrollmentSchoolYear();
		Long installment = position < 0 || student.paidEnrollmentYears().contains(year) ? null
				: enrollmentInstallmentFor(option.enrollmentFee(), student, period, months);
		if (installment != null) {
			int total = months.size();
			lines.add(new GeneratedLine(student.id(), student.familyId(), ChargeKind.MATRICULA,
					"Matrícula " + year + " (cuota " + (position + 1) + " de " + total + ")", installment,
					option.id(), year, position + 1, total));
		}
	}
}
