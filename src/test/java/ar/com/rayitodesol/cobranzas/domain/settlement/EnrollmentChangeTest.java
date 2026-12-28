package ar.com.rayitodesol.cobranzas.domain.settlement;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Cambiar los meses o el valor de la matrícula con cuotas ya publicadas o en borrador. */
class EnrollmentChangeTest {

	private static final YearMonth AUG = YearMonth.of(2027, 8);
	private static final YearMonth SEP = YearMonth.of(2027, 9);
	private static final YearMonth OCT = YearMonth.of(2027, 10);
	private static final YearMonth NOV = YearMonth.of(2027, 11);
	private static final ScheduleOption FULL = new ScheduleOption("full", "rooms", "Completa", 500_000, 1_000_000);

	private static SettlementSettings settings(ScheduleOption option, List<YearMonth> months) {
		return new SettlementSettings(List.of(option), 0, Map.of(), 2028, months);
	}

	/** Alumno con agosto publicado: $250.000 ya incluidos. */
	private static StudentInput withAugustPublished(long billed, Set<YearMonth> published) {
		return new StudentInput("a", "f1", "full", LocalDate.of(2027, 2, 1), null, Set.of(), billed, published);
	}

	private final AtomicInteger counter = new AtomicInteger();

	private Draft draft(YearMonth period, SettlementSettings settings, StudentInput student) {
		return Draft.of(period, SettlementGenerator.generate(period, settings, List.of(student)),
				() -> "id-" + counter.incrementAndGet());
	}

	private static long enrollment(Draft d) {
		return d.lines().stream().filter(l -> l.kind() == ChargeKind.MATRICULA).mapToLong(DraftLine::amount).sum();
	}

	@Test
	void whatIsLeftIsSpreadOverTheOpenMonthsSoTheTotalAddsUp() {
		SettlementSettings three = settings(FULL, List.of(AUG, SEP, OCT));
		StudentInput student = withAugustPublished(250_000, Set.of(AUG));
		long sep = enrollment(draft(SEP, three, student));
		long oct = enrollment(draft(OCT, three, student));
		assertEquals(375_000, sep);
		assertEquals(375_000, oct);
		assertEquals(1_000_000, 250_000 + sep + oct);
	}

	@Test
	void theLastOpenInstallmentTakesTheRemainder() {
		SettlementSettings three = settings(new ScheduleOption("full", "rooms", "Completa", 500_000, 1_000_050),
				List.of(AUG, SEP, OCT));
		StudentInput student = withAugustPublished(250_000, Set.of(AUG));
		// 750.050 / 2 = 375.025 -> 375.000; la última: 375.050.
		assertEquals(375_000, enrollment(draft(SEP, three, student)));
		assertEquals(375_050, enrollment(draft(OCT, three, student)));
	}

	@Test
	void numberingFollowsTheMonthsOfTheCycle() {
		SettlementSettings three = settings(FULL, List.of(AUG, SEP, OCT));
		DraftLine line = draft(OCT, three, withAugustPublished(250_000, Set.of(AUG))).lines().stream()
				.filter(l -> l.kind() == ChargeKind.MATRICULA).findFirst().orElseThrow();
		assertEquals("Matrícula 2028 (cuota 3 de 3)", line.label());
		assertEquals(3, line.installment());
		assertEquals(3, line.installments());
	}

	@Test
	void aPublishedMonthIsNeverGeneratedAgain() {
		SettlementSettings three = settings(FULL, List.of(AUG, SEP, OCT));
		StudentInput student = withAugustPublished(250_000, Set.of(AUG));
		assertTrue(draft(AUG, three, student).lines().stream().noneMatch(l -> l.kind() == ChargeKind.MATRICULA));
	}

	@Test
	void withNothingPublishedTheFeeIsSplitAsBefore() {
		SettlementSettings four = settings(FULL, List.of(AUG, SEP, OCT, NOV));
		StudentInput student = withAugustPublished(0, Set.of());
		assertEquals(250_000, enrollment(draft(SEP, four, student)));
	}

	@Test
	void changingTheMonthsRecalculatesTheUneditedDraftsAndDropsTheMonthThatLeft() {
		SettlementSettings four = settings(FULL, List.of(AUG, SEP, OCT, NOV));
		StudentInput student = withAugustPublished(250_000, Set.of(AUG));
		SettlementSettings three = settings(FULL, List.of(AUG, SEP, OCT));

		Draft sep = draft(SEP, four, student);
		assertEquals(250_000, enrollment(sep));
		Draft sepNext = sep.syncEnrollment(three, List.of(student), () -> "n-" + counter.incrementAndGet());
		assertEquals(375_000, enrollment(sepNext));
		DraftLine line = sepNext.lines().stream().filter(l -> l.kind() == ChargeKind.MATRICULA).findFirst().orElseThrow();
		assertEquals("Matrícula 2028 (cuota 2 de 3)", line.label());
		assertEquals(3, line.installments());
		assertFalse(line.edited());

		Draft nov = draft(NOV, four, student);
		assertEquals(0, enrollment(nov.syncEnrollment(three, List.of(student), () -> "x")));
	}

	@Test
	void anEditedInstallmentIsKept() {
		SettlementSettings four = settings(FULL, List.of(AUG, SEP, OCT, NOV));
		StudentInput student = withAugustPublished(250_000, Set.of(AUG));
		Draft sep = draft(SEP, four, student);
		String id = sep.lines().stream().filter(l -> l.kind() == ChargeKind.MATRICULA).findFirst().orElseThrow().id();
		Draft edited = sep.editLine(id, 1, "Acuerdo");
		Draft next = edited.syncEnrollment(settings(FULL, List.of(AUG, SEP, OCT)), List.of(student), () -> "x");
		assertEquals(1, enrollment(next));
	}

	@Test
	void aMonthAddedToTheCycleGetsItsInstallmentInExistingDrafts() {
		SettlementSettings three = settings(FULL, List.of(AUG, SEP, OCT));
		StudentInput student = withAugustPublished(250_000, Set.of(AUG));
		Draft nov = draft(NOV, three, student);
		assertEquals(0, enrollment(nov));
		SettlementSettings four = settings(FULL, List.of(AUG, SEP, OCT, NOV));
		// Quedan 750.000 para sep, oct y nov: 250.000 cada una.
		Draft next = nov.syncEnrollment(four, List.of(student), () -> "n-" + counter.incrementAndGet());
		assertEquals(250_000, enrollment(next));
	}

	@Test
	void aDeletedInstallmentIsNotRevivedAndAPaidInFullStudentGetsNone() {
		SettlementSettings three = settings(FULL, List.of(AUG, SEP, OCT));
		StudentInput student = withAugustPublished(250_000, Set.of(AUG));
		Draft sep = draft(SEP, three, student);
		String id = sep.lines().stream().filter(l -> l.kind() == ChargeKind.MATRICULA).findFirst().orElseThrow().id();
		Draft deleted = sep.deleteLine(id, "Pidió la familia");
		assertEquals(0, enrollment(deleted.syncEnrollment(three, List.of(student), () -> "x")));

		StudentInput paid = new StudentInput("a", "f1", "full", LocalDate.of(2027, 2, 1), null, Set.of(2028));
		Draft other = draft(SEP, settings(FULL, List.of(AUG, SEP)), paid);
		assertEquals(0, enrollment(other.syncEnrollment(three, List.of(paid), () -> "x")));
	}

	@Test
	void theInflationAdjustmentAlsoSpreadsWhatIsLeft() {
		SettlementSettings three = settings(FULL, List.of(AUG, SEP, OCT));
		StudentInput student = withAugustPublished(250_000, Set.of(AUG));
		Draft sep = draft(SEP, three, student);
		SettlementSettings adjusted = Adjustment.apply(three, Set.of("full"), new BigDecimal("10"));
		Draft next = Adjustment.adjustDraft(sep, adjusted, Set.of("full"), Map.of("a", student));
		// Valor nuevo 1.100.000 - 250.000 ya incluidos = 850.000 en 2 cuotas de 425.000.
		assertEquals(425_000, enrollment(next));
	}
}
