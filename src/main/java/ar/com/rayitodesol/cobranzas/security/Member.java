package ar.com.rayitodesol.cobranzas.security;

import java.util.UUID;

/** Jardín y rol del usuario del request. {@code familyId} es nulo para la administración. */
public record Member(UUID userId, UUID schoolId, Role role, UUID familyId) {

	public enum Role { ADMIN, FAMILIA }
}
