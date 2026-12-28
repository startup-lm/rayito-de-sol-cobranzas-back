package ar.com.rayitodesol.cobranzas.domain.settlement;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import ar.com.rayitodesol.cobranzas.domain.fee.ChargeLine;
import ar.com.rayitodesol.cobranzas.domain.fee.DiscountLine;
import ar.com.rayitodesol.cobranzas.domain.fee.FeeLine;
import ar.com.rayitodesol.cobranzas.domain.fee.Fees;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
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

	/** Cambia las líneas y recalcula las bonificaciones, que dependen de los montos del alumno. */
	Draft withLines(List<DraftLine> newLines) {
		return new Draft(period, published, withDiscountsRecalculated(newLines), errors, deletedLines);
	}

	private static List<DraftLine> withDiscountsRecalculated(List<DraftLine> all) {
		Map<String, List<Integer>> byStudent = new LinkedHashMap<>();
		for (int i = 0; i < all.size(); i++) {
			byStudent.computeIfAbsent(all.get(i).studentId(), k -> new ArrayList<>()).add(i);
		}
		List<DraftLine> result = new ArrayList<>(all);
		for (List<Integer> indexes : byStudent.values()) {
			if (indexes.stream().noneMatch(i -> all.get(i).kind() == ChargeKind.BONIF)) {
				continue;
			}
			List<FeeLine> fee = indexes.stream().map(i -> toFeeLine(all.get(i))).toList();
			List<FeeLine> computed = Fees.applyDiscounts(fee);
			for (int k = 0; k < indexes.size(); k++) {
				DraftLine line = all.get(indexes.get(k));
				if (line.kind() == ChargeKind.BONIF) {
					result.set(indexes.get(k), line.withAmount(computed.get(k).amount()));
				}
			}
		}
		return result;
	}

	private static FeeLine toFeeLine(DraftLine l) {
		return l.kind() == ChargeKind.BONIF
				? new DiscountLine(l.label(), l.discountMode(), l.discountValue(), l.discountBase(), 0)
				: new ChargeLine(l.kind(), l.label(), l.amount());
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
		if (target.kind() == ChargeKind.BONIF) {
			throw new SettlementRuleException("discount_not_editable",
					"Una bonificación no se edita: se borra y se agrega otra");
		}
		return withLines(lines.stream().map(l -> l == target ? l.withAmount(amount, stripped) : l).toList());
	}

	/** Quita la línea del mes y la conserva con su motivo. */
	public Draft deleteLine(String lineId, String reason) {
		requireDraft();
		String stripped = requireReason(reason);
		DraftLine target = line(lineId);
		List<DeletedLine> deleted = new ArrayList<>(deletedLines);
		deleted.add(new DeletedLine(target, stripped));
		return new Draft(period, published, lines, errors, deleted)
				.withLines(lines.stream().filter(l -> l != target).toList());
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

	/** Marca un adicional con cantidad 1 o lo desmarca. */
	public Draft setAddon(String studentId, String familyId, AddonSetting addon, boolean used, Supplier<String> ids) {
		return setAddon(studentId, familyId, addon, used, 1, ids);
	}

	/**
	 * Marca o desmarca un adicional que el alumno usó el mes anterior (mes vencido). El monto es la cantidad por el
	 * precio mensual del adicional. Volver a marcarlo con otra cantidad recalcula la línea.
	 */
	public Draft setAddon(String studentId, String familyId, AddonSetting addon, boolean used, int quantity,
			Supplier<String> ids) {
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
		if (quantity < 1) {
			throw new SettlementRuleException("invalid_quantity", "La cantidad debe ser al menos 1");
		}
		long amount = Math.multiplyExact((long) quantity, addon.monthlyPrice());
		if (existing != null) {
			if (existing.quantity() == quantity && !existing.edited()) {
				return this;
			}
			return withLines(lines.stream().map(l -> l == existing ? l.withQuantity(quantity, amount) : l).toList());
		}
		String month = period.minusMonths(1).getMonth()
				.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.forLanguageTag("es"));
		List<DraftLine> next = new ArrayList<>(lines);
		next.add(new DraftLine(ids.get(), studentId, familyId, ChargeKind.ADICIONAL, addon.name() + " (" + month + ")",
				amount, null, addon.id(), null, null, null, false, null, null, null, null, false, quantity));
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

	/** Agrega una bonificación a un alumno que ya tiene líneas en el mes. El monto lo calcula {@code applyDiscounts}. */
	public Draft addDiscount(String studentId, String familyId, DiscountLine.Mode mode, BigDecimal value,
			DiscountLine.Base base, String reason, Supplier<String> ids) {
		requireDraft();
		String stripped = requireReason(reason);
		boolean valid = mode != null && base != null && value != null && value.signum() > 0
				&& value.stripTrailingZeros().scale() <= 2
				&& (mode != DiscountLine.Mode.PCT || value.compareTo(BigDecimal.valueOf(100)) <= 0);
		if (!valid) {
			throw new SettlementRuleException("invalid_discount", "Valor de bonificación inválido");
		}
		if (lines.stream().noneMatch(l -> l.studentId().equals(studentId))) {
			throw new SettlementRuleException("student_not_in_settlement", "El alumno no tiene líneas en este mes");
		}
		List<DraftLine> next = new ArrayList<>(lines);
		next.add(discountLine(ids.get(), studentId, familyId, "Bonificación", mode, value, base, stripped, false));
		return withLines(next);
	}

	private static DraftLine discountLine(String id, String studentId, String familyId, String label,
			DiscountLine.Mode mode, BigDecimal value, DiscountLine.Base base, String reason, boolean sibling) {
		return new DraftLine(id, studentId, familyId, ChargeKind.BONIF, label, 0, null, null, null, null, null,
				false, reason, mode, value, base, sibling);
	}

	/**
	 * Descuento por hermanos. Dentro de cada familia se ordena por fecha de nacimiento, del mayor al menor, a los
	 * alumnos activos del mes; cada hijo desde el segundo recibe el escalón más alto cuyo {@code fromChild} no
	 * supera su posición. Sin escalones no hay descuento. Es idempotente y no revive descuentos borrados: se
	 * agrega solo a quien tiene líneas y no tiene rastro de un descuento por hermanos.
	 */
	public Draft addSiblingDiscounts(List<SiblingInput> siblings, List<SiblingDiscountStep> steps,
			Supplier<String> ids) {
		requireDraft();
		if (steps.isEmpty()) {
			return this;
		}
		Map<String, List<SiblingInput>> byFamily = new LinkedHashMap<>();
		for (SiblingInput s : siblings) {
			if (SettlementGenerator.isActiveIn(s.student(), period)) {
				byFamily.computeIfAbsent(s.student().familyId(), k -> new ArrayList<>()).add(s);
			}
		}
		List<DraftLine> next = new ArrayList<>(lines);
		for (List<SiblingInput> family : byFamily.values()) {
			family.sort(Comparator.comparing(SiblingInput::birthDate).thenComparing(s -> s.student().id()));
			for (int i = 1; i < family.size(); i++) {
				int rank = i + 1;
				StudentInput student = family.get(i).student();
				SiblingDiscountStep step = steps.stream().filter(st -> st.fromChild() <= rank)
						.max(Comparator.comparingInt(SiblingDiscountStep::fromChild)).orElse(null);
				boolean hasLines = lines.stream().anyMatch(l -> l.studentId().equals(student.id()));
				boolean hasTrace = lines.stream().anyMatch(l -> l.studentId().equals(student.id()) && l.siblingDiscount())
						|| deletedLines.stream().anyMatch(d -> d.line().studentId().equals(student.id())
								&& d.line().siblingDiscount());
				if (step != null && hasLines && !hasTrace) {
					next.add(discountLine(ids.get(), student.id(), student.familyId(),
							"Descuento por hermanos (hijo " + rank + ")", step.mode(), step.value(), step.base(), null,
							true));
				}
			}
		}
		return next.size() == lines.size() ? this : withLines(next);
	}

	/** Publica el borrador. No se publica con alumnos sin precio; una vez publicada ya no cambia. */
	public Draft publish() {
		requireDraft();
		if (!errors.isEmpty()) {
			throw new SettlementRuleException("students_without_price", "Hay alumnos sin precio", errors);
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

	/**
	 * Recalcula las cuotas de matrícula de un ciclo cuando cambian sus meses o su valor. Las cuotas sin editar
	 * toman el nuevo monto y la nueva numeración; las que ya no corresponden a un mes del ciclo se quitan; se
	 * agrega la del mes si falta. Las cuotas editadas, las borradas y las de quien pagó la matrícula en un solo
	 * pago no se tocan ni se reviven.
	 */
	public Draft syncEnrollment(SettlementSettings settings, List<StudentInput> students, Supplier<String> ids) {
		requireDraft();
		int year = settings.enrollmentSchoolYear();
		List<YearMonth> months = settings.enrollmentMonths();
		int position = months.indexOf(period);
		List<DraftLine> next = new ArrayList<>();
		java.util.Set<String> handled = new java.util.HashSet<>();
		for (DraftLine line : lines) {
			boolean target = line.kind() == ChargeKind.MATRICULA && line.enrollmentYear() != null
					&& line.enrollmentYear() == year;
			if (!target || line.edited()) {
				next.add(line);
				continue;
			}
			StudentInput student = students.stream().filter(s -> s.id().equals(line.studentId())).findFirst()
					.orElse(null);
			ScheduleOption option = settings.option(line.scheduleOptionId());
			Long amount = student == null || option == null || position < 0 ? null
					: SettlementGenerator.enrollmentInstallmentFor(option.enrollmentFee(), student, period, months);
			if (amount == null) {
				continue;
			}
			handled.add(line.studentId());
			next.add(line.withInstallment(amount, "Matrícula " + year + " (cuota " + (position + 1) + " de "
					+ months.size() + ")", position + 1, months.size()));
		}
		for (StudentInput student : students) {
			boolean covered = handled.contains(student.id()) || lines.stream().anyMatch(l -> l.studentId().equals(student.id())
					&& l.kind() == ChargeKind.MATRICULA && l.enrollmentYear() != null && l.enrollmentYear() == year)
					|| deletedLines.stream().anyMatch(d -> d.line().studentId().equals(student.id())
							&& d.line().kind() == ChargeKind.MATRICULA);
			boolean hasLines = lines.stream().anyMatch(l -> l.studentId().equals(student.id()));
			ScheduleOption option = settings.option(student.scheduleOptionId());
			if (covered || !hasLines || option == null || position < 0
					|| student.paidEnrollmentYears().contains(year)
					|| !SettlementGenerator.isActiveIn(student, period)) {
				continue;
			}
			Long amount = SettlementGenerator.enrollmentInstallmentFor(option.enrollmentFee(), student, period, months);
			if (amount != null) {
				next.add(new DraftLine(ids.get(), student.id(), student.familyId(), ChargeKind.MATRICULA,
						"Matrícula " + year + " (cuota " + (position + 1) + " de " + months.size() + ")", amount,
						option.id(), null, year, position + 1, months.size(), false, null));
			}
		}
		return withLines(next);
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
