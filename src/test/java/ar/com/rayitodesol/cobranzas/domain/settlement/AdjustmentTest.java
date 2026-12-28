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
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Casos portados de {@code lib/demo/adjustment.test.ts} del front. */
class AdjustmentTest {

	private static final String ROOMS = "rooms_2_to_4";
	private static final ScheduleOption LUNCH = new ScheduleOption("rooms-simple-lunch", ROOMS, "Simple con comedor",
			960_000, 960_000);
	private static final ScheduleOption NO_LUNCH = new ScheduleOption("rooms-simple-no-lunch", ROOMS,
			"Simple sin comedor", 740_000, 740_000);
	private static final ScheduleOption EXTENDED = new ScheduleOption("rooms-extended", ROOMS, "Simple extendida",
			1_128_000, 1_128_000);
	private static final ScheduleOption FULL = new ScheduleOption("rooms-full", ROOMS, "Completa", 1_300_000,
			1_300_000);
	private static final List<YearMonth> MONTHS = List.of(YearMonth.of(2027, 8), YearMonth.of(2027, 9),
			YearMonth.of(2027, 10), YearMonth.of(2027, 11));
	private static final SettlementSettings SETTINGS = new SettlementSettings(
			List.of(LUNCH, NO_LUNCH, EXTENDED, FULL), 100_000,
			Map.of("rooms-extended", Set.of(YearMonth.of(2027, 3), YearMonth.of(2027, 7), YearMonth.of(2027, 10))),
			2028, MONTHS);
	private static final Set<String> EXT = Set.of("rooms-extended");

	private final AtomicInteger counter = new AtomicInteger();
	private final StudentInput e1 = new StudentInput("e1", "f1", "rooms-extended", LocalDate.of(2027, 2, 1), null,
			Set.of());
	private final StudentInput e2 = new StudentInput("e2", "f1", "rooms-extended", LocalDate.of(2027, 2, 1), null,
			Set.of(2028));
	private final StudentInput full = new StudentInput("full", "f1", "rooms-full", LocalDate.of(2027, 2, 1), null,
			Set.of());
	private final List<StudentInput> students = List.of(e1, e2, full);
	private final Map<String, StudentInput> byId = students.stream()
			.collect(Collectors.toMap(StudentInput::id, Function.identity()));

	private Draft draft(YearMonth period, List<StudentInput> list) {
		return Draft.of(period, SettlementGenerator.generate(period, SETTINGS, list),
				() -> "id-" + counter.incrementAndGet());
	}

	private Draft draft(YearMonth period) {
		return draft(period, students);
	}

	private DraftLine line(Draft d, String studentId, ChargeKind kind) {
		return d.lines().stream().filter(l -> l.studentId().equals(studentId) && l.kind() == kind).findFirst()
				.orElseThrow();
	}

	private Draft adjust(Draft d, Set<String> ids, String pct) {
		SettlementSettings adjusted = Adjustment.apply(SETTINGS, ids, new BigDecimal(pct));
		return Adjustment.adjustDraft(d, adjusted, ids, byId);
	}

	@Test
	void previewTenPercentOnTheLunchSchedule() {
		PriceAdjustmentRow row = Adjustment.preview(SETTINGS, Set.of("rooms-simple-lunch"), new BigDecimal("10")).getFirst();
		assertEquals(960_000, row.monthlyBefore());
		assertEquals(1_056_000, row.monthlyAfter());
		assertEquals(1_056_000, row.enrollmentAfter());
		assertEquals(ROOMS, row.roomGroup());
		assertEquals("Simple con comedor", row.scheduleName());
	}

	@Test
	void previewSevenPointFivePercent() {
		PriceAdjustmentRow row = Adjustment.preview(SETTINGS, EXT, new BigDecimal("7.5")).getFirst();
		assertEquals(1_212_600, row.monthlyAfter());
		assertEquals(1_212_600, row.enrollmentAfter());
	}

	@Test
	void previewRoundsToHundreds() {
		// 740.000 * 1,0333 = 764.642 -> 764.600
		assertEquals(764_600, Adjustment.preview(SETTINGS, Set.of("rooms-simple-no-lunch"), new BigDecimal("3.33"))
				.getFirst().monthlyAfter());
	}

	@Test
	void invalidPercentagesAreRejected() {
		for (String pct : List.of("0", "-5", "100.01", "101", "1.234")) {
			assertEquals("invalid_percentage", assertThrows(SettlementRuleException.class,
					() -> Adjustment.preview(SETTINGS, EXT, new BigDecimal(pct))).code(), pct);
		}
		assertThrows(SettlementRuleException.class, () -> Adjustment.preview(SETTINGS, EXT, null));
	}

	@Test
	void hundredAndTwoDecimalsAreAccepted() {
		assertDoesNotThrow(() -> Adjustment.preview(SETTINGS, EXT, new BigDecimal("100")));
		assertDoesNotThrow(() -> Adjustment.preview(SETTINGS, EXT, new BigDecimal("0.29")));
		assertDoesNotThrow(() -> Adjustment.preview(SETTINGS, EXT, new BigDecimal("7.500")));
	}

	@Test
	void emptyScheduleListIsRejected() {
		assertEquals("no_schedules_chosen", assertThrows(SettlementRuleException.class,
				() -> Adjustment.preview(SETTINGS, Set.of(), new BigDecimal("10"))).code());
	}

	@Test
	void applyChangesOnlyTheChosenOptions() {
		SettlementSettings next = Adjustment.apply(SETTINGS, EXT, new BigDecimal("7.5"));
		ScheduleOption ext = next.option("rooms-extended");
		assertEquals(1_212_600, ext.monthlyFee());
		assertEquals(1_212_600, ext.enrollmentFee());
		assertEquals(FULL, next.option("rooms-full"));
		assertEquals(LUNCH, next.option("rooms-simple-lunch"));
		assertEquals(SETTINGS.materialsAmount(), next.materialsAmount());
		assertEquals(SETTINGS.enrollmentMonths(), next.enrollmentMonths());
	}

	@Test
	void updatesUneditedCuotaKeepsEditedCuotaMaterialsAndAddons() {
		Draft march = draft(YearMonth.of(2027, 3));
		march = march.editLine(line(march, "full", ChargeKind.CUOTA).id(), 5, "x");
		march = march.setAddon("e1", "f1", new AddonSetting("daily-lunch", "Comedor diario", 20_000), true,
				() -> "add-" + counter.incrementAndGet());
		Draft next = adjust(march, Set.of("rooms-extended", "rooms-full"), "7.5");
		assertEquals(1_212_600, line(next, "e1", ChargeKind.CUOTA).amount());
		assertFalse(line(next, "e1", ChargeKind.CUOTA).edited());
		assertEquals(5, line(next, "full", ChargeKind.CUOTA).amount());
		assertEquals(100_000, line(next, "e1", ChargeKind.MATERIALES).amount());
		assertEquals(20_000, line(next, "e1", ChargeKind.ADICIONAL).amount());
	}

	@Test
	void recalculatesUneditedEnrollmentAndTheLastInstallmentTakesTheRest() {
		// 1.212.600 / 4 = 303.150 -> 303.200; la última: 1.212.600 - 3 * 303.200 = 303.000.
		SettlementSettings adjusted = Adjustment.apply(SETTINGS, EXT, new BigDecimal("7.5"));
		List<Long> amounts = MONTHS.stream()
				.map(m -> Adjustment.adjustDraft(draft(m), adjusted, EXT, byId))
				.map(d -> line(d, "e1", ChargeKind.MATRICULA).amount()).toList();
		assertEquals(List.of(303_200L, 303_200L, 303_200L, 303_000L), amounts);
		assertEquals(1_212_600, amounts.stream().mapToLong(Long::longValue).sum());
	}

	@Test
	void keepsAnEditedEnrollmentLine() {
		Draft aug = draft(MONTHS.getFirst());
		aug = aug.editLine(line(aug, "e1", ChargeKind.MATRICULA).id(), 1, "x");
		assertEquals(1, line(adjust(aug, EXT, "7.5"), "e1", ChargeKind.MATRICULA).amount());
	}

	@Test
	void leavesPublishedSettlementsUntouched() {
		Draft published = draft(MONTHS.getFirst()).publish();
		assertSame(published, adjust(published, EXT, "7.5"));
	}

	@Test
	void studentWithEnrollmentPaidInFullKeepsNoEnrollmentLines() {
		Draft aug = draft(MONTHS.getFirst());
		assertTrue(aug.lines().stream().noneMatch(l -> l.studentId().equals("e2") && l.kind() == ChargeKind.MATRICULA));
		Draft next = adjust(aug, EXT, "7.5");
		assertTrue(next.lines().stream().noneMatch(l -> l.studentId().equals("e2") && l.kind() == ChargeKind.MATRICULA));
		assertEquals(1_212_600, line(next, "e2", ChargeKind.CUOTA).amount());
	}

	@Test
	void doesNotChangeStudentsOfOtherOptions() {
		Draft next = adjust(draft(MONTHS.getFirst()), EXT, "7.5");
		assertEquals(1_300_000, line(next, "full", ChargeKind.CUOTA).amount());
		assertEquals(325_000, line(next, "full", ChargeKind.MATRICULA).amount());
	}

	@Test
	void rejectsInvalidInput() {
		assertThrows(SettlementRuleException.class, () -> Adjustment.apply(SETTINGS, EXT, BigDecimal.ZERO));
		assertThrows(SettlementRuleException.class, () -> Adjustment.apply(SETTINGS, Set.of(), new BigDecimal("5")));
	}

	@Test
	void enrollmentFollowsTheLinesOptionNotTheStudentsCurrentOne() {
		StudentInput moved = new StudentInput("moved", "f2", "rooms-extended", LocalDate.of(2027, 2, 1), null, Set.of());
		Draft aug = draft(MONTHS.getFirst(), List.of(moved));
		StudentInput nowFull = new StudentInput("moved", "f2", "rooms-full", LocalDate.of(2027, 2, 1), null, Set.of());
		Map<String, StudentInput> current = Map.of("moved", nowFull);
		SettlementSettings onFull = Adjustment.apply(SETTINGS, Set.of("rooms-full"), new BigDecimal("10"));
		// Ajustar la jornada nueva no toca la matrícula (1.128.000 / 4 = 282.000).
		assertEquals(282_000, line(Adjustment.adjustDraft(aug, onFull, Set.of("rooms-full"), current), "moved",
				ChargeKind.MATRICULA).amount());
		// Ajustar la vieja sí: 1.240.800 / 4 = 310.200.
		SettlementSettings onOld = Adjustment.apply(SETTINGS, EXT, new BigDecimal("10"));
		assertEquals(310_200, line(Adjustment.adjustDraft(aug, onOld, EXT, current), "moved", ChargeKind.MATRICULA)
				.amount());
	}

	@Test
	void keepsTheProrationOfTheStartMonth() {
		StudentInput late = new StudentInput("late", "f1", "rooms-extended", LocalDate.of(2027, 3, 16), null, Set.of());
		Draft march = draft(YearMonth.of(2027, 3), List.of(late));
		SettlementSettings adjusted = Adjustment.apply(SETTINGS, EXT, new BigDecimal("10"));
		// 1.240.800 * 16/31 = 640.412 -> 640.400
		assertEquals(640_400, line(Adjustment.adjustDraft(march, adjusted, EXT, Map.of("late", late)), "late",
				ChargeKind.CUOTA).amount());
	}
}
