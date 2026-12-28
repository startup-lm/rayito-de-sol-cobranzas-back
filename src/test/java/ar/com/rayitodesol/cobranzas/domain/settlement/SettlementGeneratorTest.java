package ar.com.rayitodesol.cobranzas.domain.settlement;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Casos portados de {@code lib/demo/settlement.test.ts} del front. */
class SettlementGeneratorTest {

	private static final YearMonth MARCH = YearMonth.of(2027, 3);
	private static final YearMonth AUGUST = YearMonth.of(2027, 8);
	private static final YearMonth NOVEMBER = YearMonth.of(2027, 11);
	private static final List<YearMonth> ENROLLMENT_MONTHS = List.of(AUGUST, YearMonth.of(2027, 9),
			YearMonth.of(2027, 10), NOVEMBER);

	private static final ScheduleOption MATERNAL = new ScheduleOption("maternal-simple", "Ciclo maternal", "Simple",
			960_000, 960_000);
	private static final ScheduleOption FULL = new ScheduleOption("rooms-full", "Salas de 2, 3 y 4 años", "Completa",
			1_300_000, 1_300_000);

	private static SettlementSettings settings(ScheduleOption... options) {
		return new SettlementSettings(List.of(options), 100_000,
				Map.of("maternal-simple", Set.of(MARCH, AUGUST), "rooms-full",
						Set.of(MARCH, YearMonth.of(2027, 7), YearMonth.of(2027, 10))),
				2028, ENROLLMENT_MONTHS);
	}

	private static final SettlementSettings SETTINGS = settings(MATERNAL, FULL);

	private static StudentInput student(String id, String option) {
		return new StudentInput(id, "f1", option, LocalDate.of(2027, 2, 1), null, Set.of());
	}

	private static final List<StudentInput> STUDENTS = List.of(student("a", "maternal-simple"),
			student("b", "rooms-full"));

	private static long total(GeneratedSettlement s, String studentId) {
		return s.lines().stream().filter(l -> l.studentId().equals(studentId)).mapToLong(GeneratedLine::amount).sum();
	}

	private static List<Object> kindsAndAmounts(GeneratedSettlement s, String studentId) {
		return s.lines().stream().filter(l -> l.studentId().equals(studentId))
				.map(l -> (Object) (l.kind() + ":" + l.amount())).toList();
	}

	@Test
	void marchHasCuotaAndMaterialsButNoEnrollment() {
		GeneratedSettlement s = SettlementGenerator.generate(MARCH, SETTINGS, STUDENTS);
		assertTrue(s.errors().isEmpty());
		assertEquals(List.of("CUOTA:960000", "MATERIALES:100000"), kindsAndAmounts(s, "a"));
		assertEquals(List.of("CUOTA:1300000", "MATERIALES:100000"), kindsAndAmounts(s, "b"));
		assertEquals(1_060_000, total(s, "a"));
		assertEquals(1_400_000, total(s, "b"));
		assertTrue(s.lines().stream().noneMatch(l -> l.kind() == ChargeKind.MATRICULA));
	}

	@Test
	void linesAreLabeledAndLinked() {
		GeneratedLine cuota = SettlementGenerator.generate(MARCH, SETTINGS, STUDENTS).lines().getFirst();
		assertEquals("Cuota Simple", cuota.label());
		assertEquals("maternal-simple", cuota.scheduleOptionId());
		assertEquals("f1", cuota.familyId());
	}

	@Test
	void augustHasFirstEnrollmentInstallmentAndMaterialsOnlyWhereConfigured() {
		GeneratedSettlement s = SettlementGenerator.generate(AUGUST, SETTINGS, STUDENTS);
		assertEquals(List.of("CUOTA:960000", "MATERIALES:100000", "MATRICULA:240000"), kindsAndAmounts(s, "a"));
		assertEquals(List.of("CUOTA:1300000", "MATRICULA:325000"), kindsAndAmounts(s, "b"));
		GeneratedLine enrollment = s.lines().stream()
				.filter(l -> l.kind() == ChargeKind.MATRICULA && l.studentId().equals("a")).findFirst().orElseThrow();
		assertEquals("Matrícula 2028 (cuota 1 de 4)", enrollment.label());
		assertEquals(2028, enrollment.enrollmentYear());
		assertEquals(1_300_000, total(s, "a"));
		assertEquals(1_625_000, total(s, "b"));
	}

	@Test
	void novemberHasTheLastInstallmentAndNoMaterials() {
		GeneratedSettlement s = SettlementGenerator.generate(NOVEMBER, SETTINGS, STUDENTS);
		assertTrue(s.lines().stream().anyMatch(l -> l.label().equals("Matrícula 2028 (cuota 4 de 4)")));
		assertEquals(1_200_000, total(s, "a"));
		assertEquals(1_625_000, total(s, "b"));
		assertTrue(s.lines().stream().noneMatch(l -> l.kind() == ChargeKind.MATERIALES));
	}

	@Test
	void installmentsAddUpToTheFee() {
		for (long fee : new long[] { 960_000, 1_280_000, 1_480_000, 740_000, 1_128_000, 1_300_000, 1_300_050 }) {
			long sum = 0;
			for (int i = 1; i <= 4; i++) {
				sum += SettlementGenerator.enrollmentInstallment(fee, i, 4);
			}
			assertEquals(fee, sum);
		}
	}

	@Test
	void lastInstallmentTakesTheRemainder() {
		assertEquals(List.of(325_000L, 325_000L, 325_000L, 325_050L), List.of(
				SettlementGenerator.enrollmentInstallment(1_300_050, 1, 4),
				SettlementGenerator.enrollmentInstallment(1_300_050, 2, 4),
				SettlementGenerator.enrollmentInstallment(1_300_050, 3, 4),
				SettlementGenerator.enrollmentInstallment(1_300_050, 4, 4)));
	}

	@Test
	void threeInstallments() {
		assertEquals(List.of(333_300L, 333_300L, 333_400L), List.of(
				SettlementGenerator.enrollmentInstallment(1_000_000, 1, 3),
				SettlementGenerator.enrollmentInstallment(1_000_000, 2, 3),
				SettlementGenerator.enrollmentInstallment(1_000_000, 3, 3)));
	}

	@Test
	void paidInFullEnrollmentGeneratesNoInstallments() {
		StudentInput paid = new StudentInput("p", "f1", "rooms-full", LocalDate.of(2027, 2, 1), null, Set.of(2028));
		GeneratedSettlement s = SettlementGenerator.generate(AUGUST, SETTINGS, List.of(paid));
		assertEquals(List.of("CUOTA:1300000"), kindsAndAmounts(s, "p"));
	}

	@Test
	void paidEnrollmentOfAnotherYearDoesNotCount() {
		StudentInput paid = new StudentInput("p", "f1", "rooms-full", LocalDate.of(2027, 2, 1), null, Set.of(2027));
		GeneratedSettlement s = SettlementGenerator.generate(AUGUST, SETTINGS, List.of(paid));
		assertTrue(s.lines().stream().anyMatch(l -> l.kind() == ChargeKind.MATRICULA));
	}

	@Test
	void withdrawalOnOrBeforeTheLastDayOfTheMonthGeneratesNothing() {
		for (LocalDate date : List.of(LocalDate.of(2027, 3, 15), LocalDate.of(2027, 3, 31), LocalDate.of(2027, 1, 10))) {
			StudentInput w = new StudentInput("w", "f1", "rooms-full", LocalDate.of(2026, 3, 1), date, Set.of());
			assertTrue(SettlementGenerator.generate(MARCH, SETTINGS, List.of(w)).lines().isEmpty(), date.toString());
		}
	}

	@Test
	void withdrawalOnTheFirstOfNextMonthStillBillsThisMonth() {
		StudentInput w = new StudentInput("w", "f1", "rooms-full", LocalDate.of(2026, 3, 1), LocalDate.of(2027, 4, 1),
				Set.of());
		assertEquals(1_400_000, total(SettlementGenerator.generate(MARCH, SETTINGS, List.of(w)), "w"));
		assertTrue(SettlementGenerator.generate(YearMonth.of(2027, 4), SETTINGS, List.of(w)).lines().isEmpty());
	}

	@Test
	void missingPriceOrScheduleIsAnErrorAndTheRestIsGenerated() {
		SettlementSettings noPrice = settings(MATERNAL,
				new ScheduleOption("rooms-full", "Salas de 2, 3 y 4 años", "Completa", 0, 1_300_000));
		List<StudentInput> students = List.of(student("ok", "maternal-simple"), student("zero", "rooms-full"),
				student("ghost", "nope"));
		GeneratedSettlement s = SettlementGenerator.generate(MARCH, noPrice, students);
		assertTrue(s.lines().stream().allMatch(l -> l.studentId().equals("ok")));
		assertEquals(1_060_000, total(s, "ok"));
		assertEquals(List.of(
				new SettlementError("zero", "f1", "Falta el precio de Salas de 2, 3 y 4 años · Completa"),
				new SettlementError("ghost", "f1", "Falta la jornada del alumno")), s.errors());
	}

	@Test
	void neverGeneratesAddons() {
		for (int month = 2; month <= 12; month++) {
			assertTrue(SettlementGenerator.generate(YearMonth.of(2027, month), SETTINGS, STUDENTS).lines().stream()
					.noneMatch(l -> l.kind() == ChargeKind.ADICIONAL));
		}
	}

	@Test
	void isDeterministic() {
		assertEquals(SettlementGenerator.generate(AUGUST, SETTINGS, STUDENTS),
				SettlementGenerator.generate(AUGUST, SETTINGS, STUDENTS));
	}

	@Test
	void studentNotStartedYetHasNoLines() {
		StudentInput later = new StudentInput("l", "f1", "rooms-full", LocalDate.of(2027, 4, 1), null, Set.of());
		assertTrue(SettlementGenerator.generate(MARCH, SETTINGS, List.of(later)).lines().isEmpty());
	}

	@Test
	void midMonthStartPaysAProratedCuotaRoundedToHundreds() {
		// Alta el 16 de marzo: (31 - 16 + 1) / 31 = 16/31 de 960.000 = 495.483,87 -> 495.500.
		StudentInput s = new StudentInput("n", "f1", "maternal-simple", LocalDate.of(2027, 3, 16), null, Set.of());
		GeneratedSettlement g = SettlementGenerator.generate(MARCH, SETTINGS, List.of(s));
		assertEquals(495_500, g.lines().getFirst().amount());
		// Materiales no se prorratean.
		assertEquals(100_000, g.lines().get(1).amount());
	}

	@Test
	void startOnTheFirstPaysTheWholeCuotaAndLastDayPaysOneDay() {
		StudentInput first = new StudentInput("n", "f1", "maternal-simple", LocalDate.of(2027, 3, 1), null, Set.of());
		assertEquals(960_000, SettlementGenerator.generate(MARCH, SETTINGS, List.of(first)).lines().getFirst().amount());
		// 1/31 de 960.000 = 30.967,7 -> 31.000.
		assertEquals(31_000, SettlementGenerator.proratedFee(960_000, LocalDate.of(2027, 3, 31)));
	}

	@Test
	void nextMonthAfterStartPaysTheWholeCuota() {
		StudentInput s = new StudentInput("n", "f1", "maternal-simple", LocalDate.of(2027, 3, 16), null, Set.of());
		assertEquals(960_000, SettlementGenerator.generate(YearMonth.of(2027, 4), SETTINGS, List.of(s)).lines()
				.getFirst().amount());
	}
}
