package ar.com.rayitodesol.cobranzas.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ar.com.rayitodesol.cobranzas.persistence.UserTransaction;
import ar.com.rayitodesol.cobranzas.support.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@AutoConfigureMockMvc
class SchoolIsolationTest extends IntegrationTest {

	@Autowired MockMvc mvc;
	@Autowired JdbcClient jdbc;
	@Autowired UserTransaction transaction;
	@Autowired JwtDecoder decoder;

	record School(UUID id, UUID admin, UUID family) {
	}

	School a;
	School b;

	@BeforeEach
	void seed() {
		a = school();
		b = school();
	}

	@AfterEach
	void clear() {
		SecurityContextHolder.clearContext();
	}

	private School school() {
		School s = new School(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
		jdbc.sql("insert into public.jardines (id, nombre) values (?, 'prueba')").param(s.id()).update();
		jdbc.sql("insert into auth.users (id) values (?)").param(s.admin()).update();
		jdbc.sql("insert into public.familias (id, jardin_id, apellido) values (?, ?, 'familia')")
				.params(s.family(), s.id()).update();
		jdbc.sql("insert into public.membresias (jardin_id, usuario_id, rol) values (?, ?, 'admin')")
				.params(s.id(), s.admin()).update();
		return s;
	}

	private void actAs(UUID user) {
		SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(decoder.decode(token(user))));
	}

	@Test
	void requestWithoutTokenIsUnauthorized() throws Exception {
		mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
	}

	@Test
	void expiredOrForeignTokenIsUnauthorized() throws Exception {
		for (String bad : List.of(
				token(a.admin(), SUPABASE_URL + "/auth/v1", Instant.now().minusSeconds(3600)),
				token(a.admin(), "http://otro.test/auth/v1", Instant.now().plusSeconds(600)))) {
			mvc.perform(get("/api/me").header("Authorization", "Bearer " + bad)).andExpect(status().isUnauthorized());
		}
	}

	@Test
	void resolvesSchoolAndRole() throws Exception {
		mvc.perform(get("/api/me").header("Authorization", "Bearer " + token(a.admin())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.schoolId").value(a.id().toString()))
				.andExpect(jsonPath("$.role").value("admin"));
	}

	@Test
	void userWithoutMembershipIsForbidden() throws Exception {
		mvc.perform(get("/api/me").header("Authorization", "Bearer " + token(UUID.randomUUID())))
				.andExpect(status().isForbidden());
	}

	@Test
	void adminCannotReadOrWriteAnotherSchool() {
		actAs(a.admin());

		List<UUID> visible = transaction.execute((member, db) ->
				db.sql("select id from public.familias").query(UUID.class).list());
		assertEquals(List.of(a.family()), visible);

		int updated = transaction.execute((member, db) ->
				db.sql("update public.familias set apellido = 'x' where id = ?").param(b.family()).update());
		assertEquals(0, updated);

		assertThrows(org.springframework.dao.DataAccessException.class, () -> transaction.execute((member, db) ->
				db.sql("insert into public.familias (jardin_id, apellido) values (?, 'x')").param(b.id()).update()));
	}

	@Test
	void roleAndClaimsDoNotOutliveTheTransaction() {
		actAs(a.admin());
		transaction.execute((member, db) -> null);

		assertEquals("postgres", jdbc.sql("select current_user").query(String.class).single());
	}
}
