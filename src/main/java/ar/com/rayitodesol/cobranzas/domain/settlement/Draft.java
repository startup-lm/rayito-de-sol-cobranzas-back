package ar.com.rayitodesol.cobranzas.domain.settlement;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Liquidación en borrador y sus operaciones. Es inmutable: cada operación devuelve un borrador nuevo.
 * Una liquidación publicada rechaza cualquier cambio.
 */
public record Draft(YearMonth period, boolean published, List<DraftLine> lines, List<SettlementError> errors,
		List<DeletedLine> deletedLines) {

	public Draft {
		lines = List.copyOf(lines);
		errors = List.copyOf(errors);
		deletedLines = List.copyOf(deletedLines);
	}

	/** Arma un borrador desde lo generado; {@code ids} da el id de cada línea. */
	public static Draft of(YearMonth period, GeneratedSettlement generated, Supplier<String> ids) {
		return new Draft(period, false, toDraftLines(generated.lines(), ids), generated.errors(), List.of());
	}

	private static List<DraftLine> toDraftLines(List<GeneratedLine> generated, Supplier<String> ids) {
		return generated.stream()
				.map(g -> new DraftLine(ids.get(), g.studentId(), g.familyId(), g.kind(), g.label(), g.amount(),
						g.scheduleOptionId(), null, g.enrollmentYear(), g.installment(), g.installments(), false, null))
				.toList();
	}

	private void requireDraft() {
		if (published) {
			throw new SettlementRuleException("settlement_published", "La liquidación está publicada");
		}
	}

	private static String requireReason(String reason) {
		if (reason == null || reason.isBlank()) {
			throw new SettlementRuleException("reason_required", "El motivo es obligatorio");
		}
		return reason.strip();
	}

	private Draft withLines(List<DraftLine> newLines) {
		return new Draft(period, published, newLines, errors, deletedLines);
	}

	private DraftLine line(String lineId) {
		return lines.stream().filter(l -> l.id().equals(lineId)).findFirst()
				.orElseThrow(() -> new SettlementRuleException("line_not_found", "La línea no existe"));
	}

	/** Cambia el monto de una línea y registra el motivo. */
	public Draft editLine(String lineId, long amount, String reason) {
		requireDraft();
		if (amount < 0) {
			throw new SettlementRuleException("invalid_amount", "Monto inválido");
		}
		String stripped = requireReason(reason);
		DraftLine target = line(lineId);
		return withLines(lines.stream().map(l -> l == target ? l.withAmount(amount, stripped) : l).toList());
	}

	/** Quita la línea del mes y la conserva con su motivo. */
	public Draft deleteLine(String lineId, String reason) {
		requireDraft();
		String stripped = requireReason(reason);
		DraftLine target = line(lineId);
		List<DeletedLine> deleted = new ArrayList<>(deletedLines);
		deleted.add(new DeletedLine(target, stripped));
		return new Draft(period, published, lines.stream().filter(l -> l != target).toList(), errors, deleted);
	}

	/** Cambia la jornada del alumno, solo dentro del grupo de su sala. */
	public Draft changeSchedule(StudentInput student, String roomGroup, String scheduleOptionId, String reason,
			SettlementSettings settings) {
		requireDraft();
		ScheduleOption option = settings.option(scheduleOptionId);
		if (option == null || !option.roomGroup().equals(roomGroup)) {
			throw new SettlementRuleException("schedule_outside_room_group", "Jornada fuera del grupo de la sala");
		}
		String stripped = requireReason(reason);
		if (lines.stream().noneMatch(l -> l.studentId().equals(student.id()) && l.kind() == ChargeKind.CUOTA)) {
			throw new SettlementRuleException("no_cuota_in_period", "El alumno no tiene cuota en este mes");
		}
		boolean startsThisMonth = YearMonth.from(student.enrolledFrom()).equals(period)
				&& student.enrolledFrom().getDayOfMonth() > 1;
		long amount = startsThisMonth ? SettlementGenerator.proratedFee(option.monthlyFee(), student.enrolledFrom())
				: option.monthlyFee();
		return withLines(lines.stream().map(l -> l.studentId().equals(student.id()) && l.kind() == ChargeKind.CUOTA
				? l.withSchedule(option, amount, stripped) : l).toList());
	}

	/** Marca o desmarca un adicional que el alumno usó el mes anterior (mes vencido). */
	public Draft setAddon(String studentId, String familyId, AddonSetting addon, boolean used, Supplier<String> ids) {
		requireDraft();
		if (period.getMonthValue() <= 2) {
			throw new SettlementRuleException("no_addons_in_february", "No hay adicionales para marcar en febrero");
		}
		DraftLine existing = lines.stream().filter(
				l -> l.kind() == ChargeKind.ADICIONAL && l.studentId().equals(studentId) && addon.id().equals(l.addonId()))
				.findFirst().orElse(null);
		if (!used) {
			return existing == null ? this : withLines(lines.stream().filter(l -> l != existing).toList());
		}
		if (existing != null) {
			return this;
		}
		String month = period.minusMonths(1).getMonth()
				.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.forLanguageTag("es"));
		List<DraftLine> next = new ArrayList<>(lines);
		next.add(new DraftLine(ids.get(), studentId, familyId, ChargeKind.ADICIONAL, addon.name() + " (" + month + ")",
				addon.monthlyPrice(), null, addon.id(), null, null, null, false, null));
		return withLines(next);
	}

	private boolean hasTrace(String studentId) {
		return lines.stream().anyMatch(l -> l.studentId().equals(studentId))
				|| errors.stream().anyMatch(e -> e.studentId().equals(studentId))
				|| deletedLines.stream().anyMatch(d -> d.line().studentId().equals(studentId));
	}

	/** Alumnos activos del mes sin ninguna línea, error ni línea borrada (altas nuevas). */
	public List<StudentInput> missingStudents(List<StudentInput> students) {
		return students.stream().filter(s -> SettlementGenerator.isActiveIn(s, period) && !hasTrace(s.id())).toList();
	}

	/** Genera solo a los alumnos sin rastro; no revive líneas borradas ni toca las existentes. */
	public Draft addMissingStudents(SettlementSettings settings, List<StudentInput> students, Supplier<String> ids) {
		requireDraft();
		List<StudentInput> missing = missingStudents(students);
		if (missing.isEmpty()) {
			return this;
		}
		GeneratedSettlement generated = SettlementGenerator.generate(period, settings, missing);
		List<DraftLine> nextLines = new ArrayList<>(lines);
		nextLines.addAll(toDraftLines(generated.lines(), ids));
		List<SettlementError> nextErrors = new ArrayList<>(errors);
		nextErrors.addAll(generated.errors());
		return new Draft(period, published, nextLines, nextErrors, deletedLines);
	}

	/** Publica el borrador. No se publica con alumnos sin precio; una vez publicada ya no cambia. */
	public Draft publish() {
		requireDraft();
		if (!errors.isEmpty()) {
			throw new SettlementRuleException("students_without_price", "Hay alumnos sin precio");
		}
		return new Draft(period, true, lines, errors, deletedLines);
	}

	/**
	 * Quita las cuotas de matrícula del ciclo de un alumno que la pagó en un solo pago. No es una corrección, así
	 * que no queda en las líneas borradas. Una liquidación publicada no se toca: se rechaza.
	 */
	public Draft withoutEnrollment(String studentId, int schoolYear) {
		requireDraft();
		return withLines(lines.stream().filter(l -> !(l.studentId().equals(studentId)
				&& l.kind() == ChargeKind.MATRICULA && l.enrollmentYear() != null && l.enrollmentYear() == schoolYear))
				.toList());
	}

	/** Alumnos con al menos una línea editada o borrada. */
	public long editedStudentCount() {
		return java.util.stream.Stream.concat(lines.stream().filter(DraftLine::edited).map(DraftLine::studentId),
				deletedLines.stream().map(d -> d.line().studentId())).distinct().count();
	}

	public long total() {
		return lines.stream().mapToLong(DraftLine::amount).sum();
	}

	public long studentTotal(String studentId) {
		return lines.stream().filter(l -> l.studentId().equals(studentId)).mapToLong(DraftLine::amount).sum();
	}

	public long familyTotal(String familyId) {
		return lines.stream().filter(l -> l.familyId().equals(familyId)).mapToLong(DraftLine::amount).sum();
	}
}
