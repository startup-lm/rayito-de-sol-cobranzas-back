package ar.com.rayitodesol.cobranzas.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

class ArgentinaDateTest {

	@Test
	void lateEveningInArgentinaIsStillThatDayEvenThoughItIsTomorrowInUtc() {
		// 23:30 del 31 de marzo en Buenos Aires son las 02:30 del 1 de abril en UTC.
		assertEquals(LocalDate.of(2027, 3, 31),
				SettlementRepository.argentinaDate(OffsetDateTime.parse("2027-04-01T02:30:00Z")));
	}

	@Test
	void anInstantAlreadyInArgentinaKeepsItsDate() {
		assertEquals(LocalDate.of(2027, 3, 31),
				SettlementRepository.argentinaDate(OffsetDateTime.parse("2027-03-31T23:30:00-03:00")));
		assertEquals(LocalDate.of(2027, 4, 1),
				SettlementRepository.argentinaDate(OffsetDateTime.parse("2027-04-01T03:00:00Z")));
	}

	@Test
	void nullStaysNull() {
		assertNull(SettlementRepository.argentinaDate(null));
	}
}
