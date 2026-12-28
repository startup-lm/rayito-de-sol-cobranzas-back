package ar.com.rayitodesol.cobranzas.api;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import ar.com.rayitodesol.cobranzas.domain.settlement.Draft;
import ar.com.rayitodesol.cobranzas.domain.settlement.DraftLine;
import ar.com.rayitodesol.cobranzas.domain.settlement.SettlementError;
import ar.com.rayitodesol.cobranzas.persistence.DiscountBase;
import ar.com.rayitodesol.cobranzas.persistence.DiscountMode;
import ar.com.rayitodesol.cobranzas.persistence.SettlementRepository.Stored;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Liquidación de un mes tal como la ve el front. Los totales los calcula siempre el back. */
public record SettlementResponse(String period, String status, LocalDate publishedOn, List<Line> lines,
		List<Problem> errors, List<Deleted> deletedLines, Totals totals) {

	public record Discount(DiscountMode mode, BigDecimal value, DiscountBase base) {
	}

	public record Line(UUID id, UUID studentId, UUID familyId, String kind, String label, long amount,
			UUID scheduleOptionId, UUID addonId, String consumptionMonth, Integer quantity, boolean edited,
			String editReason, Discount discount) {
	}

	public record Problem(UUID studentId, UUID familyId, String message) {
	}

	public record Deleted(Line line, String reason) {
	}

	public record Total(UUID id, long total) {
	}

	public record Totals(long total, List<StudentTotal> byStudent, List<FamilyTotal> byFamily,
			long editedStudentCount, long missingStudentCount) {
	}

	public record StudentTotal(UUID studentId, long total) {
	}

	public record FamilyTotal(UUID familyId, long total) {
	}

	static SettlementResponse of(Stored stored) {
		Draft d = stored.draft();
		Map<UUID, Long> byStudent = new LinkedHashMap<>();
		Map<UUID, Long> byFamily = new LinkedHashMap<>();
		for (DraftLine l : d.lines()) {
			byStudent.merge(UUID.fromString(l.studentId()), l.amount(), Long::sum);
			byFamily.merge(UUID.fromString(l.familyId()), l.amount(), Long::sum);
		}
		return new SettlementResponse(d.period().toString(), d.published() ? "published" : "draft",
				stored.publishedOn(), d.lines().stream().map(l -> line(l, d.period())).toList(),
				d.errors().stream().map(SettlementResponse::problem).toList(),
				d.deletedLines().stream().map(x -> new Deleted(line(x.line(), d.period()), x.reason())).toList(),
				new Totals(d.total(),
						byStudent.entrySet().stream().map(e -> new StudentTotal(e.getKey(), e.getValue())).toList(),
						byFamily.entrySet().stream().map(e -> new FamilyTotal(e.getKey(), e.getValue())).toList(),
						d.editedStudentCount(), stored.missingStudentCount()));
	}

	static Problem problem(SettlementError e) {
		return new Problem(UUID.fromString(e.studentId()), UUID.fromString(e.familyId()), e.message());
	}

	private static Line line(DraftLine l, YearMonth period) {
		boolean bonus = l.kind() == ChargeKind.BONIF;
		return new Line(UUID.fromString(l.id()), UUID.fromString(l.studentId()), UUID.fromString(l.familyId()),
				l.kind().name().toLowerCase(Locale.ROOT), l.label(), l.amount(),
				l.scheduleOptionId() == null ? null : UUID.fromString(l.scheduleOptionId()),
				l.addonId() == null ? null : UUID.fromString(l.addonId()),
				l.kind() == ChargeKind.ADICIONAL ? period.minusMonths(1).toString() : null,
				l.kind() == ChargeKind.ADICIONAL ? l.quantity() : null, l.edited(),
				l.editReason(),
				bonus ? new Discount(l.discountMode() == ar.com.rayitodesol.cobranzas.domain.fee.DiscountLine.Mode.PCT
						? DiscountMode.PCT : DiscountMode.FIJO, l.discountValue(),
						l.discountBase() == ar.com.rayitodesol.cobranzas.domain.fee.DiscountLine.Base.CUOTA
								? DiscountBase.CUOTA : DiscountBase.TOTAL) : null);
	}
}
