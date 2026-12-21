package ar.com.rayitodesol.cobranzas.domain.fee;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Mismos casos y valores que {@code fee-rows.test.ts} del front. */
class FeeRowsTest {

	private static FeeRows.Period period(boolean published) {
		return new FeeRows.Period("diciembre 2026", LocalDate.parse("2026-12-10"), LocalDate.parse("2026-12-12"),
				published, BigDecimal.valueOf(3), 0);
	}

	private static FeeLine cuota(long amount) {
		return new ChargeLine(ChargeKind.CUOTA, "Cuota", amount);
	}

	private static FeeRows.Family family(String id, long paid) {
		var student = new FeeRows.Student("s1", "A", "Sala 1", List.of(cuota(100000)));
		return new FeeRows.Family(id, "Familia", List.of(student), paid, List.of(), true, false);
	}

	@Test
	void sumsTwoStudentsWithDiscount() {
		var sibling = new DiscountLine("Hermanos", DiscountLine.Mode.PCT, BigDecimal.TEN, DiscountLine.Base.CUOTA, 0);
		var family = new FeeRows.Family("f", "Familia",
				List.of(new FeeRows.Student("s1", "A", "R1", List.of(cuota(100000))),
						new FeeRows.Student("s2", "B", "R2", List.of(cuota(200000), sibling))),
				280000, List.of(ReceiptStatus.APROBADO), true, false);
		var row = FeeRows.build(period(true), List.of(family)).getFirst();
		assertEquals(List.of(100000L, 180000L), row.students().stream().map(FeeRows.StudentTotal::total).toList());
		assertEquals(280000, row.subtotal());
		assertEquals(FeeStatus.FACTURADA, row.status());
		assertEquals(0, row.owed());
		assertFalse(row.overdue());
	}

	@Test
	void handlesOverdueFamilyWithPartialPayment() {
		var row = FeeRows.build(period(true), List.of(family("f", 40000))).getFirst();
		assertEquals(FeeStatus.PARCIAL, row.status());
		assertEquals(1800, row.surcharge());
		assertEquals(61800, row.owed());
		assertTrue(row.overdue());
	}

	@Test
	void handlesUnpublishedPeriod() {
		var row = FeeRows.build(period(false), List.of(family("f", 0))).getFirst();
		assertEquals(FeeStatus.BORRADOR, row.status());
		assertEquals(0, row.surcharge());
		assertFalse(row.overdue());
	}

	@Test
	void keepsInputOrderAndSummarizes() {
		var rows = FeeRows.build(period(true), List.of(family("a", 40000), family("b", 0)));
		assertEquals(List.of("a", "b"), rows.stream().map(FeeRows.Row::familyId).toList());
		assertEquals(new FeeRows.Summary(200000, 40000, 161800 + 3000, 1800 + 3000, 2), FeeRows.summarize(rows));
	}
}
