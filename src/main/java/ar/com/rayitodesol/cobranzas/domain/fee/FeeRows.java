package ar.com.rayitodesol.cobranzas.domain.fee;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Filas y totales de la cobranza, portados de {@code lib/domain/fee-rows.ts} del front. */
public final class FeeRows {

	public record Period(String label, LocalDate dueDate, LocalDate today, boolean published,
			BigDecimal surchargePct, long surchargeFixed) {
	}

	public record Student(String id, String name, String room, List<FeeLine> lines) {
	}

	public record Family(String id, String name, List<Student> students, long paid, List<ReceiptStatus> receipts,
			boolean noticeSent, boolean noticeOpened) {
	}

	public record StudentTotal(String name, String room, long total) {
	}

	public record Row(String familyId, String familyName, List<StudentTotal> students, long subtotal, long paid,
			long surcharge, long owed, FeeStatus status, boolean overdue) {
	}

	public record Summary(long billed, long collected, long owed, long surcharges, int overdueCount) {
	}

	private FeeRows() {
	}

	public static List<Row> build(Period period, List<Family> families) {
		return families.stream().map(family -> row(period, family)).toList();
	}

	private static Row row(Period period, Family family) {
		List<StudentTotal> students = family.students().stream()
				.map(s -> new StudentTotal(s.name(), s.room(), Fees.sumLines(Fees.applyDiscounts(s.lines()))))
				.toList();
		long subtotal = students.stream().mapToLong(StudentTotal::total).sum();
		SurchargeInput input = new SurchargeInput(period.published(), family.noticeSent(), subtotal, family.paid(),
				period.today(), period.dueDate(), period.surchargePct(), period.surchargeFixed());
		FeeStatus status = Fees.feeStatus(new FeeStatusInput(period.published(), subtotal, family.paid(),
				family.receipts(), family.noticeSent(), family.noticeOpened()));
		return new Row(family.id(), family.name(), students, subtotal, family.paid(), Fees.surcharge(input),
				Fees.amountOwed(input), status, Fees.isOverdue(status, period.today(), period.dueDate()));
	}

	public static Summary summarize(List<Row> rows) {
		return new Summary(
				rows.stream().mapToLong(Row::subtotal).sum(),
				rows.stream().mapToLong(Row::paid).sum(),
				rows.stream().mapToLong(Row::owed).sum(),
				rows.stream().mapToLong(Row::surcharge).sum(),
				(int) rows.stream().filter(Row::overdue).count());
	}
}
