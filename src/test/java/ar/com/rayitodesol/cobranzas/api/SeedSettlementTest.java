package ar.com.rayitodesol.cobranzas.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Prueba de aceptación: genera meses completos con los datos del seed y compara los totales con un cálculo hecho a
 * mano.
 */
class SeedSettlementTest extends ApiTest {

	private UUID seedAdmin;

	@BeforeEach
	void loadSeed() throws Exception {
		jdbc.sql(Files.readString(Path.of("supabase/seed.sql"))).update();
		seedAdmin = UUID.randomUUID();
		jdbc.sql("insert into auth.users (id) values (?)").param(seedAdmin).update();
		jdbc.sql("""
				insert into public.membresias (jardin_id, usuario_id, rol)
				values ('00000000-0000-0000-0000-000000000001', ?, 'admin')""").param(seedAdmin).update();
	}

	@Test
	void marchAddsUpToTheHandCalculation() throws Exception {
		// Alumno (jornada completa, 20.000) + materiales 1.000 = 21.000.
		// Hermano menor (maternal simple, 10.000) - 10 % de la cuota = 9.000. Total: 30.000.
		call(seedAdmin, POST, "/api/settlements", "{\"period\":\"2027-03\"}").andExpect(status().isCreated())
				.andExpect(jsonPath("$.totals.total").value(30_000))
				.andExpect(jsonPath("$.totals.byStudent.length()").value(2))
				.andExpect(jsonPath("$.totals.byFamily.length()").value(1))
				.andExpect(jsonPath("$.totals.byFamily[0].total").value(30_000))
				.andExpect(jsonPath("$.lines[?(@.kind=='bonif')].amount").value(-1_000))
				.andExpect(jsonPath("$.errors.length()").value(0));
	}

	@Test
	void augustAddsTheFirstEnrollmentInstallment() throws Exception {
		// Alumno: 20.000 + matrícula 40.000 / 4 = 30.000. Hermano: 10.000 + 20.000 / 4 - 1.000 = 14.000.
		call(seedAdmin, POST, "/api/settlements", "{\"period\":\"2027-08\"}").andExpect(status().isCreated())
				.andExpect(jsonPath("$.totals.total").value(44_000));
		assertEquals(0, jdbc.sql("select count(*) from public.lineas_liquidacion where jardin_id = ? and borrada")
				.param(UUID.fromString("00000000-0000-0000-0000-000000000001")).query(Integer.class).single());
	}
}
