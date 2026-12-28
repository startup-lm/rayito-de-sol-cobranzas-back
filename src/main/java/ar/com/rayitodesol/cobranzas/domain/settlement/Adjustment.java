package ar.com.rayitodesol.cobranzas.domain.settlement;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import ar.com.rayitodesol.cobranzas.domain.fee.Fees;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Ajuste por inflación sobre los precios de una o más jornadas. Portado de {@code lib/demo/adjustment.ts}.
 * Se aplica solo a líneas de borrador sin editar y a cuotas de matrícula pendientes; nunca a meses publicados,
 * líneas editadas, materiales, adicionales ni matrícula pagada en un solo pago.
 */
public final class Adjustment {

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

	private Adjustment() {
	}

	/** El porcentaje es mayor que 0 y hasta 100, con hasta 2 decimales. */
	public static void validatePct(BigDecimal pct) {
		boolean valid = pct != null && pct.signum() > 0 && pct.compareTo(HUNDRED) <= 0
				&& pct.stripTrailingZeros().scale() <= 2;
		if (!valid) {
			throw new SettlementRuleException("invalid_percentage",
					"El porcentaje debe ser mayor a 0 y hasta 100, con hasta 2 decimales");
		}
	}

	private static Set<String> chosen(SettlementSettings settings, Set<String> optionIds) {
		if (optionIds == null || optionIds.isEmpty()) {
			throw new SettlementRuleException("no_schedules_chosen", "Elegí al menos una jornada");
		}
		return settings.options().stream().map(ScheduleOption::id).filter(optionIds::contains)
				.collect(Collectors.toUnmodifiableSet());
	}

	public static List<PriceAdjustmentRow> preview(SettlementSettings settings, Set<String> optionIds,
			BigDecimal pct) {
		validatePct(pct);
		Set<String> ids = chosen(settings, optionIds);
		return settings.options().stream().filter(o -> ids.contains(o.id()))
				.map(o -> new PriceAdjustmentRow(o.id(), o.roomGroup(), o.name(), o.monthlyFee(),
						Fees.adjustAmount(o.monthlyFee(), pct), o.enrollmentFee(),
						Fees.adjustAmount(o.enrollmentFee(), pct)))
				.toList();
	}

	/** Configuración con los precios de las jornadas elegidas ajustados. */
	public static SettlementSettings apply(SettlementSettings settings, Set<String> optionIds, BigDecimal pct) {
		validatePct(pct);
		Set<String> ids = chosen(settings, optionIds);
		List<ScheduleOption> options = settings.options().stream()
				.map(o -> ids.contains(o.id()) ? new ScheduleOption(o.id(), o.roomGroup(), o.name(),
						Fees.adjustAmount(o.monthlyFee(), pct), Fees.adjustAmount(o.enrollmentFee(), pct)) : o)
				.toList();
		return new SettlementSettings(options, settings.materialsAmount(), settings.materialsMonths(),
				settings.enrollmentSchoolYear(), settings.enrollmentMonths());
	}

	/**
	 * Recalcula las líneas sin editar del borrador con los precios ya ajustados. Un mes publicado se devuelve igual.
	 *
	 * @param adjusted configuración que devolvió {@link #apply}
	 * @param students alumnos por id, para mantener la cuota proporcional del mes de alta
	 */
	public static Draft adjustDraft(Draft draft, SettlementSettings adjusted, Set<String> optionIds,
			Map<String, StudentInput> students) {
		if (draft.published()) {
			return draft;
		}
		Set<String> ids = chosen(adjusted, optionIds);
		return draft.withLines(draft.lines().stream().map(line -> {
			if (line.edited() || line.scheduleOptionId() == null || !ids.contains(line.scheduleOptionId())) {
				return line;
			}
			ScheduleOption option = adjusted.option(line.scheduleOptionId());
			if (line.kind() == ChargeKind.CUOTA) {
				return line.withAmount(cuotaFor(option, draft.period(), students.get(line.studentId())));
			}
			if (line.kind() == ChargeKind.MATRICULA && line.enrollmentYear() != null
					&& line.enrollmentYear() == adjusted.enrollmentSchoolYear() && line.installment() != null
					&& line.installments() != null) {
				StudentInput student = students.get(line.studentId());
				Long amount = student == null ? null : SettlementGenerator.enrollmentInstallmentFor(
						option.enrollmentFee(), student, draft.period(), adjusted.enrollmentMonths());
				return line.withAmount(amount != null ? amount : SettlementGenerator
						.enrollmentInstallment(option.enrollmentFee(), line.installment(), line.installments()));
			}
			return line;
		}).toList());
	}

	private static long cuotaFor(ScheduleOption option, YearMonth period, StudentInput student) {
		boolean startsThisMonth = student != null && YearMonth.from(student.enrolledFrom()).equals(period)
				&& student.enrolledFrom().getDayOfMonth() > 1;
		return startsThisMonth ? SettlementGenerator.proratedFee(option.monthlyFee(), student.enrolledFrom())
				: option.monthlyFee();
	}
}
