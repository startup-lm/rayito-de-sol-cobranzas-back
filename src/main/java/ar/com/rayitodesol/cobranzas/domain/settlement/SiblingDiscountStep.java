package ar.com.rayitodesol.cobranzas.domain.settlement;

import ar.com.rayitodesol.cobranzas.domain.fee.DiscountLine;
import java.math.BigDecimal;

/**
 * Escalón del descuento por hermanos: desde el hijo número {@code fromChild} (2 o más) se aplica este descuento.
 * Valores provisorios, a confirmar con el cliente.
 */
public record SiblingDiscountStep(int fromChild, DiscountLine.Mode mode, BigDecimal value, DiscountLine.Base base) {

	public SiblingDiscountStep {
		if (fromChild < 2 || value == null || value.signum() < 0) {
			throw new SettlementRuleException("invalid_sibling_step", "Escalón inválido");
		}
	}
}
