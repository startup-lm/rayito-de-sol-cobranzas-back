package ar.com.rayitodesol.cobranzas.domain.settlement;

import java.util.List;

/** Se viola una regla de la liquidación. El {@code code} es estable para que la API lo traduzca. */
public class SettlementRuleException extends RuntimeException {

	private final String code;
	private final transient List<SettlementError> errors;

	public SettlementRuleException(String code, String message) {
		this(code, message, List.of());
	}

	public SettlementRuleException(String code, String message, List<SettlementError> errors) {
		super(message);
		this.code = code;
		this.errors = List.copyOf(errors);
	}

	public String code() {
		return code;
	}

	/** Alumnos que causan el error, si corresponde. */
	public List<SettlementError> errors() {
		return errors;
	}
}
