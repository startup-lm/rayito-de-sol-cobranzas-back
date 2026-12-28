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

/** Casos portados de la edición del borrador en {@code lib/demo/settlement.test.ts}. */
class DraftTest {

	private static final YearMonth MARCH = YearMonth.of(2027, 3);
	private static final String ROOMS = "rooms_2_to_4";
	private static final ScheduleOption MATERNAL = new ScheduleOption("maternal-simple", "maternal", "Simple", 960_000,
			960_000);
	private static final ScheduleOption MATERNAL_FULL = new ScheduleOption("maternal-full", "maternal", "Completa",
			1_480_000, 1_480_000);
	private static final ScheduleOption FULL = new ScheduleOption("rooms-full", ROOMS, "Completa", 1_300_000,
			1_300_000);
	private static final ScheduleOption LUNCH = new ScheduleOption("rooms-simple-lunch", ROOMS, "Simple con comedor",
			960_000, 960_000);
	private static final SettlementSettings SETTINGS = new SettlementSettings(
			List.of(MATERNAL, MATERNAL_FULL, FULL, LUNCH), 100_000,
			Map.of("maternal-simple", Set.of(MARCH), "rooms-full", Set.of(MARCH), "rooms-simple-lunch", Set.of(MARCH)),
			2028, List.of(YearMonth.of(2027, 8)));
	private static final AddonSetting DAILY_LUNCH = new AddonSetting("daily-lunch", "Comedor diario", 20_000);

	private static StudentInput student(String id, String option, LocalDate withdrawn) {
		return new StudentInput(id, "f1", option, LocalDate.of(2027, 2, 1), withdrawn, Set.of());
	}

	private final AtomicInteger counter = new AtomicInteger();

	private String nextId() {
		return "id-" + counter.incrementAndGet();
	}

	private Draft draft(YearMonth period, List<StudentInput> students) {
		return Draft.of(period, SettlementGenerator.generate(period, SETTINGS, students), this::nextId);
	}

	private final StudentInput a = student("a", "maternal-simple", null);
	private final StudentInput b = student("b", "rooms-full", null);

	private DraftLine find(Draft d, String studentId, ChargeKind kind) {
		return d.lines().stream().filter(l -> l.studentId().equals(studentId) && l.kind() == kind).findFirst()
				.orElseThrow();
	}

	@Test
	void editChangesTheAmountMarksItEditedAndDoesNotMutate() {
		Draft d = draft(MARCH, List.of(a, b));
		String id = find(d, "a", ChargeKind.CUOTA).id();
		Draft next = d.editLine(id, 900_000, "  Beca parcial ");
		DraftLine edited = find(next, "a", ChargeKind.CUOTA);
		assertEquals(900_000, edited.amount());
		assertTrue(edited.edited());
		assertEquals("Beca parcial", edited.editReason());
		assertEquals(1_000_000, next.studentTotal("a"));
		assertEquals(2_400_000, next.familyTotal("f1"));
		assertEquals(2_400_000, next.total());
		assertEquals(960_000, find(d, "a", ChargeKind.CUOTA).amount());
	}

	@Test
	void editAcceptsZero() {
		Draft d = draft(MARCH, List.of(a, b));
		assertEquals(2_360_000, d.editLine(find(d, "a", ChargeKind.MATERIALES).id(), 0, "Bonificado").total());
	}

	@Test
	void editRejectsNegativeAmountAndMissingReason() {
		Draft d = draft(MARCH, List.of(a, b));
		String id = find(d, "a", ChargeKind.CUOTA).id();
		assertEquals("invalid_amount", assertThrows(SettlementRuleException.class, () -> d.editLine(id, -1, "x")).code());
		assertEquals("reason_required", assertThrows(SettlementRuleException.class, () -> d.editLine(id, 1, "")).code());
		assertEquals("reason_required", assertThrows(SettlementRuleException.class, () -> d.editLine(id, 1, "  ")).code());
		assertEquals("reason_required", assertThrows(SettlementRuleException.class, () -> d.editLine(id, 1, null)).code());
	}

	@Test
	void editOfAnUnknownLineFails() {
		Draft d = draft(MARCH, List.of(a));
		assertEquals("line_not_found",
				assertThrows(SettlementRuleException.class, () -> d.editLine("nope", 1, "x")).code());
	}

	@Test
	void deleteKeepsTheLineWithItsReason() {
		Draft d = draft(MARCH, List.of(a, b));
		DraftLine materials = find(d, "a", ChargeKind.MATERIALES);
		Draft next = d.deleteLine(materials.id(), "Ya los trajo");
		assertTrue(next.lines().stream().noneMatch(l -> l.id().equals(materials.id())));
		assertEquals(1, next.deletedLines().size());
		assertEquals("Ya los trajo", next.deletedLines().getFirst().reason());
		assertEquals(100_000, next.deletedLines().getFirst().line().amount());
		assertEquals(960_000, next.studentTotal("a"));
		assertEquals(2_360_000, next.total());
		assertThrows(SettlementRuleException.class, () -> d.deleteLine(materials.id(), " "));
	}

	@Test
	void publishedDraftRejectsEveryChange() {
		Draft d = draft(MARCH, List.of(a));
		Draft published = new Draft(MARCH, true, d.lines(), d.errors(), d.deletedLines());
		String id = d.lines().getFirst().id();
		for (Runnable change : List.<Runnable>of(() -> published.editLine(id, 1, "x"),
				() -> published.deleteLine(id, "x"),
				() -> published.changeSchedule(a, "maternal", "maternal-full", "x", SETTINGS),
				() -> published.setAddon("a", "f1", DAILY_LUNCH, true, this::nextId),
				() -> published.addMissingStudents(SETTINGS, List.of(b), this::nextId))) {
			assertEquals("settlement_published", assertThrows(SettlementRuleException.class, change::run).code());
		}
	}

	@Test
	void changeScheduleReplacesTheCuotaAndKeepsMaterials() {
		StudentInput c = student("c", "rooms-full", null);
		Draft d = draft(MARCH, List.of(c));
		Draft next = d.changeSchedule(c, ROOMS, "rooms-simple-lunch", "Cambio de jornada", SETTINGS);
		DraftLine cuota = find(next, "c", ChargeKind.CUOTA);
		assertEquals("Cuota Simple con comedor", cuota.label());
		assertEquals(960_000, cuota.amount());
		assertEquals("rooms-simple-lunch", cuota.scheduleOptionId());
		assertTrue(cuota.edited());
		assertEquals("Cambio de jornada", cuota.editReason());
		assertEquals(100_000, find(next, "c", ChargeKind.MATERIALES).amount());
		assertEquals(1_060_000, next.studentTotal("c"));
	}

	@Test
	void changeScheduleRejectsAnotherRoomGroupAndMissingReason() {
		StudentInput c = student("c", "rooms-full", null);
		Draft d = draft(MARCH, List.of(c));
		assertEquals("schedule_outside_room_group", assertThrows(SettlementRuleException.class,
				() -> d.changeSchedule(c, ROOMS, "maternal-full", "x", SETTINGS)).code());
		assertEquals("reason_required", assertThrows(SettlementRuleException.class,
				() -> d.changeSchedule(c, ROOMS, "rooms-simple-lunch", " ", SETTINGS)).code());
	}

	@Test
	void changeScheduleKeepsTheProrationOfTheStartMonth() {
		StudentInput c = new StudentInput("c", "f1", "rooms-full", LocalDate.of(2027, 3, 16), null, Set.of());
		Draft d = draft(MARCH, List.of(c));
		// 16/31 de 960.000 = 495.483,87 -> 495.500.
		assertEquals(495_500, find(d.changeSchedule(c, ROOMS, "rooms-simple-lunch", "x", SETTINGS), "c",
				ChargeKind.CUOTA).amount());
	}

	@Test
	void addonLineIsAddedWithTheMonthOfConsumptionAndRemovedWhenUnchecked() {
		Draft april = draft(YearMonth.of(2027, 4), List.of(a, b));
		Draft marked = april.setAddon("a", "f1", DAILY_LUNCH, true, this::nextId);
		DraftLine line = find(marked, "a", ChargeKind.ADICIONAL);
		assertEquals("Comedor diario (marzo)", line.label());
		assertEquals(20_000, line.amount());
		assertEquals("daily-lunch", line.addonId());
		assertEquals(980_000, marked.studentTotal("a"));
		assertEquals(2_280_000, marked.total());
		assertEquals(0, marked.editedStudentCount());
		assertEquals(april.lines(), marked.setAddon("a", "f1", DAILY_LUNCH, false, this::nextId).lines());
	}

	@Test
	void markingAnAddonTwiceDoesNotDuplicate() {
		Draft once = draft(YearMonth.of(2027, 4), List.of(a)).setAddon("a", "f1", DAILY_LUNCH, true, this::nextId);
		Draft twice = once.setAddon("a", "f1", DAILY_LUNCH, true, this::nextId);
		assertEquals(1, twice.lines().stream().filter(l -> l.kind() == ChargeKind.ADICIONAL).count());
	}

	@Test
	void anAddonIsQuantityTimesPriceAndRemarkingItRecalculates() {
		Draft april = draft(YearMonth.of(2027, 4), List.of(a));
		Draft five = april.setAddon("a", "f1", DAILY_LUNCH, true, 5, this::nextId);
		DraftLine line = find(five, "a", ChargeKind.ADICIONAL);
		assertEquals(5, line.quantity());
		assertEquals(100_000, line.amount());
		Draft eight = five.setAddon("a", "f1", DAILY_LUNCH, true, 8, this::nextId);
		assertEquals(1, eight.lines().stream().filter(l -> l.kind() == ChargeKind.ADICIONAL).count());
		assertEquals(160_000, find(eight, "a", ChargeKind.ADICIONAL).amount());
		assertEquals(line.id(), find(eight, "a", ChargeKind.ADICIONAL).id());
		assertSame(eight, eight.setAddon("a", "f1", DAILY_LUNCH, true, 8, this::nextId));
		assertEquals(april.lines(), eight.setAddon("a", "f1", DAILY_LUNCH, false, 8, this::nextId).lines());
	}

	@Test
	void theQuantityOfAnAddonMustBeAtLeastOne() {
		Draft april = draft(YearMonth.of(2027, 4), List.of(a));
		for (int quantity : new int[] { 0, -1 }) {
			assertEquals("invalid_quantity", assertThrows(SettlementRuleException.class,
					() -> april.setAddon("a", "f1", DAILY_LUNCH, true, quantity, this::nextId)).code());
		}
	}

	@Test
	void otherLinesHaveQuantityOne() {
		assertTrue(draft(MARCH, List.of(a)).lines().stream().allMatch(l -> l.quantity() == 1));
	}

	@Test
	void thereAreNoAddonsInFebruary() {
		Draft february = draft(YearMonth.of(2027, 2), List.of(a));
		assertEquals("no_addons_in_february", assertThrows(SettlementRuleException.class,
				() -> february.setAddon("a", "f1", DAILY_LUNCH, true, this::nextId)).code());
	}

	@Test
	void addMissingAddsOnlyNewStudentsKeepsEditsAndDoesNotReviveDeletedLines() {
		Draft d = draft(MARCH, List.of(a, b));
		d = d.editLine(find(d, "a", ChargeKind.CUOTA).id(), 900_000, "Beca");
		d = d.deleteLine(find(d, "b", ChargeKind.MATERIALES).id(), "Ya los trajo");
		assertTrue(d.missingStudents(List.of(a, b)).isEmpty());
		assertSame(d, d.addMissingStudents(SETTINGS, List.of(a, b), this::nextId));

		StudentInput n = student("n", "maternal-simple", null);
		List<StudentInput> all = List.of(a, b, n);
		assertEquals(List.of(n), d.missingStudents(all));
		Draft next = d.addMissingStudents(SETTINGS, all, this::nextId);
		assertEquals(1_060_000, next.studentTotal("n"));
		assertEquals(3_360_000, next.total());
		assertEquals(900_000, find(next, "a", ChargeKind.CUOTA).amount());
		assertTrue(next.lines().stream().noneMatch(l -> l.studentId().equals("b") && l.kind() == ChargeKind.MATERIALES));
		assertEquals(1, next.deletedLines().size());
		assertTrue(next.missingStudents(all).isEmpty());
	}

	@Test
	void aStudentWithAllLinesDeletedIsNotRevived() {
		Draft d = draft(MARCH, List.of(a, b));
		d = d.deleteLine(find(d, "b", ChargeKind.CUOTA).id(), "Baja de jornada");
		d = d.deleteLine(find(d, "b", ChargeKind.MATERIALES).id(), "Baja de jornada");
		Draft next = d.addMissingStudents(SETTINGS, List.of(a, b), this::nextId);
		assertTrue(next.lines().stream().noneMatch(l -> l.studentId().equals("b")));
		assertEquals(1_060_000, next.total());
	}

	@Test
	void missingSkipsWithdrawnStudentsAndRecordsErrors() {
		Draft d = draft(MARCH, List.of(a, b));
		StudentInput withdrawn = student("w", "rooms-full", LocalDate.of(2027, 3, 10));
		StudentInput ghost = student("g", "nope", null);
		Draft next = d.addMissingStudents(SETTINGS, List.of(a, b, withdrawn, ghost), this::nextId);
		assertEquals(d.lines(), next.lines());
		assertEquals(List.of("g"), next.errors().stream().map(SettlementError::studentId).toList());
		assertTrue(next.missingStudents(List.of(a, b, withdrawn, ghost)).isEmpty());
	}

	@Test
	void editedStudentCountCountsEachStudentOnce() {
		Draft d = draft(MARCH, List.of(a, b));
		d = d.editLine(find(d, "a", ChargeKind.CUOTA).id(), 1, "x");
		d = d.deleteLine(find(d, "a", ChargeKind.MATERIALES).id(), "x");
		d = d.deleteLine(find(d, "b", ChargeKind.MATERIALES).id(), "x");
		assertEquals(2, d.editedStudentCount());
		assertEquals(0, draft(MARCH, List.of(a)).editedStudentCount());
	}
}
