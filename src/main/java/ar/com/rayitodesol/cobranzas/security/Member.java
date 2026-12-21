package ar.com.rayitodesol.cobranzas.security;

import java.util.UUID;

/** Jardín y rol del usuario del request. {@code familiaId} es nulo para la administración. */
public record Member(UUID userId, UUID jardinId, Role role, UUID familiaId) {

	public enum Role { ADMIN, FAMILIA }
}
