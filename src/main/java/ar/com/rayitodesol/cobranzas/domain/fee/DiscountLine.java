package ar.com.rayitodesol.cobranzas.domain.fee;

import java.math.BigDecimal;

/** Bonificación. {@code amount} lo calcula {@link Fees#applyDiscounts} y nunca es positivo. */
public record DiscountLine(String label, Mode mode, BigDecimal value, Base base, long amount) implements FeeLine {

	public enum Mode { PCT, FIJO }

	public enum Base { CUOTA, TOTAL }
}
