package ar.com.rayitodesol.cobranzas.security;

import com.fasterxml.jackson.annotation.JsonValue;

import java.util.UUID;

/** Jardín y rol del usuario del request. {@code familyId} es nulo para la administración. */
public record Member(UUID userId, UUID schoolId, Role role, UUID familyId) {

	public enum Role {
		ADMIN, FAMILIA;

		@JsonValue
		public String json() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}
}
