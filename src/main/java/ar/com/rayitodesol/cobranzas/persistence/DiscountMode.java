package ar.com.rayitodesol.cobranzas.persistence;

import ar.com.rayitodesol.cobranzas.domain.fee.DiscountLine;
import com.fasterxml.jackson.annotation.JsonValue;

/** Modo de una bonificación en la API: {@code pct} o {@code fijo}. */
public enum DiscountMode {
	PCT("pct", DiscountLine.Mode.PCT), FIJO("fijo", DiscountLine.Mode.FIJO);

	private final String json;
	private final DiscountLine.Mode domain;

	DiscountMode(String json, DiscountLine.Mode domain) {
		this.json = json;
		this.domain = domain;
	}

	@JsonValue
	public String json() {
		return json;
	}

	public DiscountLine.Mode domain() {
		return domain;
	}

	static DiscountMode of(DiscountLine.Mode mode) {
		return mode == DiscountLine.Mode.PCT ? PCT : FIJO;
	}
}
