package ar.com.rayitodesol.cobranzas.domain.settlement;

/** Vista previa del ajuste de una jornada: precios antes y después. */
public record PriceAdjustmentRow(String optionId, String roomGroup, String scheduleName, long monthlyBefore,
		long monthlyAfter, long enrollmentBefore, long enrollmentAfter) {
}
