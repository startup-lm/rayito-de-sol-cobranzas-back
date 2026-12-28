package ar.com.rayitodesol.cobranzas.persistence;

import ar.com.rayitodesol.cobranzas.domain.fee.DiscountLine;
import com.fasterxml.jackson.annotation.JsonValue;

/** Base de una bonificación en la API: {@code cuota} o {@code total}. */
public enum DiscountBase {
	CUOTA("cuota", DiscountLine.Base.CUOTA), TOTAL("total", DiscountLine.Base.TOTAL);

	private final String json;
	private final DiscountLine.Base domain;

	DiscountBase(String json, DiscountLine.Base domain) {
		this.json = json;
		this.domain = domain;
	}

	@JsonValue
	public String json() {
		return json;
	}

	public DiscountLine.Base domain() {
		return domain;
	}

	static DiscountBase of(DiscountLine.Base base) {
		return base == DiscountLine.Base.CUOTA ? CUOTA : TOTAL;
	}
}
