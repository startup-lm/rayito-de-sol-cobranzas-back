package ar.com.rayitodesol.cobranzas.domain.fee;

/** Renglón de la cuota de un alumno en un mes. Los montos son en pesos. */
public sealed interface FeeLine permits ChargeLine, DiscountLine {
	String label();

	long amount();
}
