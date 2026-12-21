package ar.com.rayitodesol.cobranzas.arca;

import java.time.Instant;

/** Credenciales que entrega WSAA. Son secretas: no van a los logs. */
public record AccessTicket(String token, String sign, Instant expiresAt) {

	@Override
	public String toString() {
		return "AccessTicket[vence " + expiresAt + "]";
	}
}
