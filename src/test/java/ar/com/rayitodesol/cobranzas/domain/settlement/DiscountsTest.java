package ar.com.rayitodesol.cobranzas.domain.settlement;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import ar.com.rayitodesol.cobranzas.domain.fee.DiscountLine.Base;
import ar.com.rayitodesol.cobranzas.domain.fee.DiscountLine.Mode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Bonificaciones y descuento por hermanos. Valores provisorios, a confirmar con el cliente. */
class DiscountsTest {

	private static final YearMonth MARCH = YearMonth.of(2027, 3);
	private static final ScheduleOption FULL = new ScheduleOption("rooms-full", "rooms_2_to_4", "Completa", 1_000_000,
			1_000_000);
	private static final SettlementSettings SETTINGS = new SettlementSettings(List.of(FULL), 100_000,
			Map.of("rooms-full", Set.of(MARCH)), 2028, List.of(YearMonth.of(2027, 8)));

	private final AtomicInteger counter = new AtomicInteger();

	private String id() {
		return "id-" + counter.incrementAndGet();
	}

	private static StudentInput student(String id, String family, LocalDate withdrawn) {
		return new StudentInput(id, family, "rooms-full", LocalDate.of(2026, 3, 1), withdrawn, Set.of());
	}

	private Draft draft(List<StudentInput> students) {
		return Draft.of(MARCH, SettlementGenerator.generate(MARCH, SETTINGS, students), this::id);
	}

	private DraftLine line(Draft d, String studentId, ChargeKind kind) {
		return d.lines().stream().filter(l -> l.studentId().equals(studentId) && l.kind() == kind).findFirst()
				.orElseThrow();
	}

	private final StudentInput a = student("a", "f1", null);

	@Test
	void percentageDiscountOnTheCuota() {
		Draft d = draft(List.of(a)).addDiscount("a", "f1", Mode.PCT, new BigDecimal("10"), Base.CUOTA, "Beca", this::id);
		DraftLine bonif = line(d, "a", ChargeKind.BONIF);
		assertEquals(-100_000, bonif.amount());
		assertEquals("Beca", bonif.editReason());
		assertFalse(bonif.edited());
		// 1.000.000 + 100.000 - 100.000
		assertEquals(1_000_000, d.studentTotal("a"));
	}

	@Test
	void fixedDiscountOnTheTotal() {
		Draft d = draft(List.of(a)).addDiscount("a", "f1", Mode.FIJO, new BigDecimal("50000"), Base.TOTAL, "Beca",
				this::id);
		assertEquals(-50_000, line(d, "a", ChargeKind.BONIF).amount());
		assertEquals(1_050_000, d.studentTotal("a"));
	}

	@Test
	void percentageOnTheTotalUsesAllCharges() {
		Draft d = draft(List.of(a)).addDiscount("a", "f1", Mode.PCT, new BigDecimal("10"), Base.TOTAL, "x", this::id);
		// 10% de 1.100.000
		assertEquals(-110_000, line(d, "a", ChargeKind.BONIF).amount());
	}

	@Test
	void discountIsRecalculatedWhenTheChargesChange() {
		Draft d = draft(List.of(a)).addDiscount("a", "f1", Mode.PCT, new BigDecimal("10"), Base.CUOTA, "Beca", this::id);
		Draft edited = d.editLine(line(d, "a", ChargeKind.CUOTA).id(), 500_000, "Ajuste");
		assertEquals(-50_000, line(edited, "a", ChargeKind.BONIF).amount());
		Draft deleted = d.deleteLine(line(d, "a", ChargeKind.CUOTA).id(), "Baja");
		assertEquals(0, line(deleted, "a", ChargeKind.BONIF).amount());
	}

	@Test
	void halfRoundsUpLikeTheFront() {
		Draft d = draft(List.of(a));
		d = d.editLine(line(d, "a", ChargeKind.CUOTA).id(), 15, "x");
		d = d.addDiscount("a", "f1", Mode.PCT, new BigDecimal("50"), Base.CUOTA, "x", this::id);
		// 7,5 -> 8
		assertEquals(-8, line(d, "a", ChargeKind.BONIF).amount());
	}

	@Test
	void severalDiscountsPerStudentAreAllowedAndOnlyOtherStudentsAreUnaffected() {
		StudentInput other = student("o", "f2", null);
		Draft d = draft(List.of(a, other));
		d = d.addDiscount("a", "f1", Mode.FIJO, new BigDecimal("1000"), Base.CUOTA, "x", this::id)
				.addDiscount("a", "f1", Mode.FIJO, new BigDecimal("2000"), Base.CUOTA, "y", this::id);
		assertEquals(2, d.lines().stream().filter(l -> l.kind() == ChargeKind.BONIF).count());
		assertEquals(1_100_000, d.studentTotal("o"));
		assertEquals(1_097_000, d.studentTotal("a"));
	}

	@Test
	void invalidDiscountsAreRejected() {
		Draft d = draft(List.of(a));
		for (BigDecimal v : new BigDecimal[] { BigDecimal.ZERO, new BigDecimal("-1"), new BigDecimal("1.234") }) {
			assertEquals("invalid_discount", assertThrows(SettlementRuleException.class,
					() -> d.addDiscount("a", "f1", Mode.FIJO, v, Base.CUOTA, "x", this::id)).code());
		}
		assertEquals("invalid_discount", assertThrows(SettlementRuleException.class,
				() -> d.addDiscount("a", "f1", Mode.PCT, new BigDecimal("100.5"), Base.CUOTA, "x", this::id)).code());
		assertEquals("reason_required", assertThrows(SettlementRuleException.class,
				() -> d.addDiscount("a", "f1", Mode.PCT, BigDecimal.TEN, Base.CUOTA, " ", this::id)).code());
		assertEquals("student_not_in_settlement", assertThrows(SettlementRuleException.class,
				() -> d.addDiscount("zz", "f1", Mode.PCT, BigDecimal.TEN, Base.CUOTA, "x", this::id)).code());
		Draft published = d.publish();
		assertEquals("settlement_published", assertThrows(SettlementRuleException.class,
				() -> published.addDiscount("a", "f1", Mode.PCT, BigDecimal.TEN, Base.CUOTA, "x", this::id)).code());
	}

	@Test
	void aDiscountCannotBeEditedButCanBeDeletedWithAReason() {
		Draft d = draft(List.of(a)).addDiscount("a", "f1", Mode.PCT, BigDecimal.TEN, Base.CUOTA, "Beca", this::id);
		String id = line(d, "a", ChargeKind.BONIF).id();
		assertEquals("discount_not_editable",
				assertThrows(SettlementRuleException.class, () -> d.editLine(id, 1, "x")).code());
		Draft deleted = d.deleteLine(id, "Se cayó la beca");
		assertEquals(1_100_000, deleted.studentTotal("a"));
		assertEquals(1, deleted.deletedLines().size());
	}

	// --- Descuento por hermanos ---

	private static final List<SiblingDiscountStep> STEPS = List.of(
			new SiblingDiscountStep(2, Mode.PCT, new BigDecimal("10"), Base.CUOTA),
			new SiblingDiscountStep(3, Mode.PCT, new BigDecimal("20"), Base.CUOTA));

	private static SiblingInput sibling(StudentInput s, int year) {
		return new SiblingInput(s, LocalDate.of(year, 5, 10));
	}

	@Test
	void theSecondGets10AndTheThirdGets20OrderedByBirthDateOldestFirst() {
		StudentInput oldest = student("old", "f1", null);
		StudentInput middle = student("mid", "f1", null);
		StudentInput youngest = student("young", "f1", null);
		List<StudentInput> students = List.of(youngest, oldest, middle);
		List<SiblingInput> siblings = List.of(sibling(youngest, 2025), sibling(oldest, 2021), sibling(middle, 2023));
		Draft d = draft(students).addSiblingDiscounts(siblings, STEPS, this::id);
		assertTrue(d.lines().stream().noneMatch(l -> l.studentId().equals("old") && l.kind() == ChargeKind.BONIF));
		assertEquals(-100_000, line(d, "mid", ChargeKind.BONIF).amount());
		assertEquals(-200_000, line(d, "young", ChargeKind.BONIF).amount());
		assertTrue(line(d, "mid", ChargeKind.BONIF).siblingDiscount());
		assertEquals("Descuento por hermanos (hijo 2)", line(d, "mid", ChargeKind.BONIF).label());
		assertEquals(900_000 + 100_000, d.studentTotal("mid"));
	}

	@Test
	void theFourthChildGetsTheHighestStepThatAppliesToThem() {
		List<StudentInput> kids = List.of(student("k1", "f1", null), student("k2", "f1", null),
				student("k3", "f1", null), student("k4", "f1", null));
		List<SiblingInput> siblings = List.of(sibling(kids.get(0), 2020), sibling(kids.get(1), 2021),
				sibling(kids.get(2), 2022), sibling(kids.get(3), 2023));
		Draft d = draft(kids).addSiblingDiscounts(siblings, STEPS, this::id);
		assertEquals(-200_000, line(d, "k4", ChargeKind.BONIF).amount());
	}

	@Test
	void withdrawnStudentsAreNotRankedAndFamiliesAreIndependent() {
		StudentInput oldest = student("old", "f1", LocalDate.of(2027, 3, 10));
		StudentInput second = student("sec", "f1", null);
		StudentInput alone = student("alone", "f2", null);
		List<StudentInput> students = List.of(oldest, second, alone);
		List<SiblingInput> siblings = List.of(sibling(oldest, 2020), sibling(second, 2022), sibling(alone, 2024));
		Draft d = draft(students).addSiblingDiscounts(siblings, STEPS, this::id);
		// El mayor se dio de baja: "sec" pasa a ser el primero y no recibe descuento.
		assertTrue(d.lines().stream().noneMatch(l -> l.kind() == ChargeKind.BONIF));
	}

	@Test
	void withoutStepsThereIsNoDiscount() {
		StudentInput b = student("b", "f1", null);
		Draft d = draft(List.of(a, b));
		assertSame(d, d.addSiblingDiscounts(List.of(sibling(a, 2020), sibling(b, 2022)), List.of(), this::id));
	}

	@Test
	void isIdempotentAndDoesNotReviveADeletedDiscount() {
		StudentInput b = student("b", "f1", null);
		List<SiblingInput> siblings = List.of(sibling(a, 2020), sibling(b, 2022));
		Draft d = draft(List.of(a, b)).addSiblingDiscounts(siblings, STEPS, this::id);
		assertEquals(1, d.lines().stream().filter(l -> l.kind() == ChargeKind.BONIF).count());
		assertSame(d, d.addSiblingDiscounts(siblings, STEPS, this::id));
		Draft deleted = d.deleteLine(line(d, "b", ChargeKind.BONIF).id(), "Pidió la administración");
		Draft again = deleted.addSiblingDiscounts(siblings, STEPS, this::id);
		assertTrue(again.lines().stream().noneMatch(l -> l.kind() == ChargeKind.BONIF));
	}

	@Test
	void aStepWithAFixedAmountOnTheTotal() {
		StudentInput b = student("b", "f1", null);
		List<SiblingDiscountStep> steps = List.of(
				new SiblingDiscountStep(2, Mode.FIJO, new BigDecimal("30000"), Base.TOTAL));
		Draft d = draft(List.of(a, b)).addSiblingDiscounts(List.of(sibling(a, 2020), sibling(b, 2022)), steps, this::id);
		assertEquals(-30_000, line(d, "b", ChargeKind.BONIF).amount());
	}

	@Test
	void stepsBelowTheSecondChildAreRejected() {
		assertThrows(SettlementRuleException.class,
				() -> new SiblingDiscountStep(1, Mode.PCT, BigDecimal.TEN, Base.CUOTA));
		assertThrows(SettlementRuleException.class,
				() -> new SiblingDiscountStep(2, Mode.PCT, new BigDecimal("-1"), Base.CUOTA));
	}

	@Test
	void theInflationAdjustmentRecalculatesPercentageDiscounts() {
		Draft d = draft(List.of(a)).addDiscount("a", "f1", Mode.PCT, BigDecimal.TEN, Base.CUOTA, "Beca", this::id);
		Set<String> ids = Set.of("rooms-full");
		SettlementSettings adjusted = Adjustment.apply(SETTINGS, ids, new BigDecimal("10"));
		Draft next = Adjustment.adjustDraft(d, adjusted, ids, Map.of("a", a));
		assertEquals(1_100_000, line(next, "a", ChargeKind.CUOTA).amount());
		assertEquals(-110_000, line(next, "a", ChargeKind.BONIF).amount());
	}
}
