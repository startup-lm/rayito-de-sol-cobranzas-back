package ar.com.rayitodesol.cobranzas.persistence;

import ar.com.rayitodesol.cobranzas.domain.settlement.SiblingDiscountStep;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

/** Escalón del descuento por hermanos. Valores provisorios, a confirmar con el cliente. */
public record SiblingStep(@Min(2) int fromChild, @NotNull DiscountMode mode, @NotNull @PositiveOrZero BigDecimal value,
		@NotNull DiscountBase base) {

	static SiblingStep of(SiblingDiscountStep step) {
		return new SiblingStep(step.fromChild(), DiscountMode.of(step.mode()), step.value(),
				DiscountBase.of(step.base()));
	}

	SiblingDiscountStep domain() {
		return new SiblingDiscountStep(fromChild, mode.domain(), value, base.domain());
	}
}
