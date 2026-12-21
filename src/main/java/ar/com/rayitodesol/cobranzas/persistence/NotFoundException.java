package ar.com.rayitodesol.cobranzas.persistence;

/** El registro no existe o las reglas de acceso no lo dejan ver. */
public class NotFoundException extends RuntimeException {

	public NotFoundException() {
		super("No encontrado");
	}
}
