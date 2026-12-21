package ar.com.rayitodesol.cobranzas.domain.fee;

import static ar.com.rayitodesol.cobranzas.domain.fee.FeeStatus.*;
import static ar.com.rayitodesol.cobranzas.domain.fee.ReceiptStatus.*;
import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Mismos casos y valores que {@code fee.test.ts} del front. */
class FeesTest {

	private static final LocalDate DUE = LocalDate.parse("2026-12-10");
	private static final LocalDate LATE = LocalDate.parse("2026-12-11");

	private static FeeLine cuota(long amount) {
		return new ChargeLine(ChargeKind.CUOTA, "Cuota", amount);
	}

	private static FeeLine matricula(long amount) {
		return new ChargeLine(ChargeKind.MATRICULA, "Matrícula", amount);
	}

	private static FeeLine adicional(long amount) {
		return new ChargeLine(ChargeKind.ADICIONAL, "Adicional", amount);
	}

	private static FeeLine bonif(DiscountLine.Mode mode, long value, DiscountLine.Base base) {
		return new DiscountLine("Bonificación", mode, BigDecimal.valueOf(value), base, 0);
	}

	private static FeeLine pctCuota(long value) {
		return bonif(DiscountLine.Mode.PCT, value, DiscountLine.Base.CUOTA);
	}

	@Test
	void appliesSiblingDiscountOnCuota() {
		var out = Fees.applyDiscounts(List.of(cuota(254000), matricula(65000), pctCuota(10)));
		assertEquals(-25400, out.get(2).amount());
		assertEquals(293600, Fees.sumLines(out));
	}

	@Test
	void sumsWithoutDiscount() {
		var lines = List.of(cuota(312000), matricula(65000), adicional(86000));
		assertEquals(463000, Fees.sumLines(Fees.applyDiscounts(lines)));
	}

	@Test
	void appliesFixedScholarship() {
		var out = Fees.applyDiscounts(List.of(cuota(312000), matricula(65000), adicional(86000),
				bonif(DiscountLine.Mode.FIJO, 60000, DiscountLine.Base.CUOTA)));
		assertEquals(403000, Fees.sumLines(out));
	}

	@Test
	void appliesTeacherDiscount() {
		var out = Fees.applyDiscounts(List.of(cuota(229000), matricula(65000), pctCuota(30)));
		assertEquals(-68700, out.get(2).amount());
		assertEquals(225300, Fees.sumLines(out));
	}

	@Test
	void usesTotalBaseAndRoundsHalfUp() {
		var out = Fees.applyDiscounts(List.of(cuota(100005), adicional(0),
				bonif(DiscountLine.Mode.PCT, 10, DiscountLine.Base.TOTAL)));
		assertEquals(-10001, out.get(2).amount());
	}

	@Test
	void zeroPercentDiscountIsZero() {
		var out = Fees.applyDiscounts(List.of(cuota(100000), pctCuota(0)));
		assertEquals(0, out.get(1).amount());
	}

	@Test
	void doesNotMutateInput() {
		var input = List.of(cuota(254000), pctCuota(10));
		var out = Fees.applyDiscounts(input);
		assertEquals(List.of(cuota(254000), pctCuota(10)), input);
		assertNotSame(input, out);
		assertNotSame(input.get(1), out.get(1));
	}

	@ParameterizedTest
	@CsvSource({ "246000, 10, 270600", "229000, 5, 240500", "268000, 7.5, 288100", "312000, 12.35, 350500",
			"86000, 3, 88600", "42050, 0, 42050" })
	void adjustsAmount(long amount, BigDecimal pct, long expected) {
		assertEquals(expected, Fees.adjustAmount(amount, pct));
	}

	@Test
	void adjustsCuotaOnlyAndRecalculatesDiscounts() {
		var input = List.of(cuota(254000), matricula(65000), adicional(86000), pctCuota(10));
		var out = Fees.adjustLines(input, BigDecimal.TEN, true, false);
		assertEquals(List.of(279400L, 65000L, 86000L, -27940L), out.stream().map(FeeLine::amount).toList());
		assertEquals(254000, input.get(0).amount());
	}

	private static SurchargeInput late(boolean published, boolean notice, long subtotal, long paid, LocalDate today,
			long fixed) {
		return new SurchargeInput(published, notice, subtotal, paid, today, DUE, BigDecimal.valueOf(3), fixed);
	}

	@Test
	void surcharge() {
		assertEquals(22698, Fees.surcharge(late(true, true, 756600, 0, LATE, 0)));
		assertEquals(13698, Fees.surcharge(late(true, true, 756600, 300000, LATE, 0)));
		assertEquals(0, Fees.surcharge(late(true, true, 756600, 0, DUE, 0)));
		assertEquals(0, Fees.surcharge(late(true, false, 756600, 0, LATE, 0)));
		assertEquals(0, Fees.surcharge(late(false, true, 756600, 0, LATE, 0)));
		assertEquals(0, Fees.surcharge(late(true, true, 756600, 756600, LATE, 0)));
		assertEquals(0, Fees.surcharge(late(true, true, 756600, 800000, LATE, 0)));
		assertEquals(35, Fees.surcharge(late(true, true, 1150, 0, LATE, 0)));
		assertEquals(23198, Fees.surcharge(late(true, true, 756600, 0, LATE, 500)));
	}

	@Test
	void amountOwed() {
		assertEquals(470298, Fees.amountOwed(late(true, true, 756600, 300000, LATE, 0)));
		assertEquals(0, Fees.amountOwed(late(true, true, 756600, 900000, LATE, 0)));
	}

	private static FeeStatus status(boolean published, long subtotal, long paid, boolean sent, boolean opened,
			ReceiptStatus... receipts) {
		return Fees.feeStatus(new FeeStatusInput(published, subtotal, paid, List.of(receipts), sent, opened));
	}

	@Test
	void feeStatus() {
		assertEquals(BORRADOR, status(false, 100000, 0, true, false));
		assertEquals(FACTURADA, status(true, 100000, 100000, true, false));
		assertEquals(VERIFICAR, status(true, 100000, 0, true, false, PENDIENTE));
		assertEquals(PARCIAL, status(true, 100000, 40000, true, false));
		assertEquals(RECHAZADA, status(true, 100000, 0, true, false, RECHAZADO));
		assertEquals(SIN_AVISO, status(true, 100000, 0, false, false));
		assertEquals(ABIERTA, status(true, 100000, 0, true, true));
		assertEquals(AVISADA, status(true, 100000, 0, true, false));
		assertEquals(FACTURADA, status(true, 100000, 100000, true, false, PENDIENTE));
		assertEquals(VERIFICAR, status(true, 100000, 40000, true, false, PENDIENTE));
		assertEquals(VERIFICAR, status(true, 100000, 0, true, false, RECHAZADO, PENDIENTE));
		assertEquals(PARCIAL, status(true, 100000, 40000, true, false, APROBADO, RECHAZADO));
		assertEquals(RECHAZADA, status(true, 100000, 0, false, false, RECHAZADO));
		assertEquals(FACTURADA, status(true, 0, 0, true, false));
	}

	@Test
	void overdue() {
		assertTrue(Fees.isOverdue(AVISADA, LATE, DUE));
		assertFalse(Fees.isOverdue(AVISADA, DUE, DUE));
		assertFalse(Fees.isOverdue(FACTURADA, LATE, DUE));
		assertFalse(Fees.isOverdue(VERIFICAR, LATE, DUE));
	}

	@Test
	void statusHasLabelAndTone() {
		assertEquals("Sin liquidar", BORRADOR.label());
		assertEquals(StatusTone.NEUTRAL, BORRADOR.tone());
		assertEquals("Facturada", FACTURADA.label());
		assertEquals(StatusTone.GOOD, FACTURADA.tone());
	}
}
