package ar.com.rayitodesol.cobranzas.domain.settlement;

/** Se viola una regla de la liquidación. El {@code code} es estable para que la API lo traduzca. */
public class SettlementRuleException extends RuntimeException {

	private final String code;

	public SettlementRuleException(String code, String message) {
		super(message);
		this.code = code;
	}

	public String code() {
		return code;
	}
}
