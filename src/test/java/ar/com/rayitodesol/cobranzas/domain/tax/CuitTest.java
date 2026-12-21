package ar.com.rayitodesol.cobranzas.domain.tax;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class CuitTest {

	@ParameterizedTest
	@ValueSource(strings = { "20000000001", "30000000007" })
	void acceptsValidCheckDigit(String cuit) {
		assertTrue(Cuit.isValid(cuit));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "20000000002", "2000000000", "20-00000000-1", "abcdefghijk" })
	void rejectsInvalid(String cuit) {
		assertFalse(Cuit.isValid(cuit));
	}
}
