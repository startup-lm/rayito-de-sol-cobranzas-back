package ar.com.rayitodesol.cobranzas.domain.fee;

public enum FeeStatus {
	BORRADOR("Sin liquidar", StatusTone.NEUTRAL),
	SIN_AVISO("Sin avisar", StatusTone.NEUTRAL),
	AVISADA("Avisada", StatusTone.INFO),
	ABIERTA("Abrió el aviso", StatusTone.INFO),
	VERIFICAR("Para verificar", StatusTone.WARN),
	PARCIAL("Pago parcial", StatusTone.WARN),
	RECHAZADA("Comprobante rechazado", StatusTone.BAD),
	FACTURADA("Facturada", StatusTone.GOOD);

	private final String label;
	private final StatusTone tone;

	FeeStatus(String label, StatusTone tone) {
		this.label = label;
		this.tone = tone;
	}

	public String label() {
		return label;
	}

	public StatusTone tone() {
		return tone;
	}
}
