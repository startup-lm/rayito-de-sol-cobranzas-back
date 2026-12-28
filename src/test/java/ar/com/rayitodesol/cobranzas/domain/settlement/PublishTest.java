package ar.com.rayitodesol.cobranzas.domain.settlement;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Casos portados de {@code publishSettlement}, {@code pendingEnrollmentAmount} y matrícula en un solo pago. */
class PublishTest {

	private static final ScheduleOption MATERNAL = new ScheduleOption("maternal-simple", "maternal", "Simple", 960_000,
			960_000);
	private static final ScheduleOption FULL = new ScheduleOption("rooms-full", "rooms_2_to_4", "Completa", 1_300_000,
			1_300_000);
	private static final List<YearMonth> MONTHS = List.of(YearMonth.of(2027, 8), YearMonth.of(2027, 9),
			YearMonth.of(2027, 10), YearMonth.of(2027, 11));
	private static final SettlementSettings SETTINGS = new SettlementSettings(List.of(MATERNAL, FULL), 100_000,
			Map.of("maternal-simple", Set.of(YearMonth.of(2027, 3), YearMonth.of(2027, 8))), 2028, MONTHS);

	private final AtomicInteger counter = new AtomicInteger();
	private final StudentInput a = new StudentInput("a", "f1", "maternal-simple", LocalDate.of(2027, 2, 1), null,
			Set.of());
	private final StudentInput b = new StudentInput("b", "f1", "rooms-full", LocalDate.of(2027, 2, 1), null, Set.of());

	private Draft draft(YearMonth period, SettlementSettings settings, List<StudentInput> students) {
		return Draft.of(period, SettlementGenerator.generate(period, settings, students),
				() -> "id-" + counter.incrementAndGet());
	}

	@Test
	void publishesADraftWithoutErrorsAndKeepsTheLines() {
		Draft d = draft(YearMonth.of(2027, 3), SETTINGS, List.of(a, b));
		Draft published = d.publish();
		assertTrue(published.published());
		assertEquals(d.lines(), published.lines());
		assertFalse(d.published());
	}

	@Test
	void doesNotPublishWithStudentsWithoutPrice() {
		SettlementSettings noPrice = new SettlementSettings(
				List.of(MATERNAL, new ScheduleOption("rooms-full", "rooms_2_to_4", "Completa", 0, 1_300_000)), 100_000,
				Map.of(), 2028, MONTHS);
		Draft d = draft(YearMonth.of(2027, 3), noPrice, List.of(a, b));
		assertEquals(1, d.errors().size());
		assertEquals("students_without_price", assertThrows(SettlementRuleException.class, d::publish).code());
	}

	@Test
	void publishingTwiceIsRejected() {
		Draft published = draft(YearMonth.of(2027, 3), SETTINGS, List.of(a)).publish();
		assertEquals("settlement_published", assertThrows(SettlementRuleException.class, published::publish).code());
	}

	private List<DraftLine> publishedLines(YearMonth... months) {
		List<DraftLine> all = new ArrayList<>();
		for (YearMonth m : months) {
			all.addAll(draft(m, SETTINGS, List.of(a, b)).publish().lines());
		}
		return all;
	}

	@Test
	void pendingEnrollmentIsTheWholeFeeWithNothingPublished() {
		assertEquals(960_000, Enrollment.pendingAmount(960_000, "a", 2028, List.of()));
		assertEquals(1_300_000, Enrollment.pendingAmount(1_300_000, "b", 2028, List.of()));
	}

	@Test
	void pendingEnrollmentSubtractsPublishedInstallments() {
		List<DraftLine> two = publishedLines(MONTHS.get(0), MONTHS.get(1));
		assertEquals(480_000, Enrollment.pendingAmount(960_000, "a", 2028, two));
		assertEquals(650_000, Enrollment.pendingAmount(1_300_000, "b", 2028, two));
	}

	@Test
	void pendingEnrollmentIsZeroWhenEveryInstallmentIsPublished() {
		List<DraftLine> all = publishedLines(MONTHS.toArray(new YearMonth[0]));
		assertEquals(0, Enrollment.pendingAmount(960_000, "a", 2028, all));
		assertEquals(0, Enrollment.pendingAmount(1_300_000, "b", 2028, all));
	}

	@Test
	void pendingEnrollmentCountsEditedAmountsAndNeverGoesBelowZero() {
		Draft d = draft(MONTHS.get(0), SETTINGS, List.of(a));
		String id = d.lines().stream().filter(l -> l.kind() == ChargeKind.MATRICULA).findFirst().orElseThrow().id();
		List<DraftLine> lines = d.editLine(id, 2_000_000, "x").publish().lines();
		assertEquals(0, Enrollment.pendingAmount(960_000, "a", 2028, lines));
	}

	@Test
	void pendingEnrollmentIgnoresOtherYears() {
		assertEquals(960_000, Enrollment.pendingAmount(960_000, "a", 2027, publishedLines(MONTHS.get(0))));
	}

	@Test
	void withoutEnrollmentRemovesOnlyThatStudentsInstallmentsOfThatYear() {
		Draft d = draft(MONTHS.get(0), SETTINGS, List.of(a, b));
		String id = d.lines().stream().filter(l -> l.kind() == ChargeKind.MATRICULA && l.studentId().equals("a"))
				.findFirst().orElseThrow().id();
		Draft edited = d.editLine(id, 200_000, "ajuste");
		Draft next = edited.withoutEnrollment("a", 2028);
		assertTrue(next.lines().stream().noneMatch(l -> l.studentId().equals("a") && l.kind() == ChargeKind.MATRICULA));
		assertTrue(next.deletedLines().isEmpty());
		// Agosto sin la matrícula de a: 2.925.000 - 240.000.
		assertEquals(2_685_000, next.total());
		assertEquals(325_000, next.lines().stream()
				.filter(l -> l.studentId().equals("b") && l.kind() == ChargeKind.MATRICULA).findFirst().orElseThrow()
				.amount());
		assertSame(edited.lines().size(), d.lines().size());
		assertEquals(edited.lines().size(), edited.withoutEnrollment("a", 2027).lines().size());
	}

	@Test
	void withoutEnrollmentRejectsAPublishedSettlement() {
		Draft published = draft(MONTHS.get(0), SETTINGS, List.of(a)).publish();
		assertEquals("settlement_published",
				assertThrows(SettlementRuleException.class, () -> published.withoutEnrollment("a", 2028)).code());
	}

	@Test
	void paidInFullStudentGetsNoEnrollmentWhenGeneratedOrAddedLater() {
		StudentInput paid = new StudentInput("a", "f1", "maternal-simple", LocalDate.of(2027, 2, 1), null,
				Set.of(2028));
		Draft empty = draft(MONTHS.get(0), SETTINGS, List.of());
		Draft added = empty.addMissingStudents(SETTINGS, List.of(paid), () -> "id-" + counter.incrementAndGet());
		assertEquals(List.of(ChargeKind.CUOTA, ChargeKind.MATERIALES),
				added.lines().stream().map(DraftLine::kind).toList());
	}
}
