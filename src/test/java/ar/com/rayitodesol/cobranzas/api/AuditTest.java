package ar.com.rayitodesol.cobranzas.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpMethod.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

class AuditTest extends ApiTest {

	private List<String> entries() {
		return jdbc.sql("""
				select accion || ' ' || entidad from public.registro_auditoria
				where jardin_id = ? and usuario_id = ? order by creado_el""")
				.params(school, admin).query(String.class).list();
	}

	@Test
	void recordsAdminChanges() throws Exception {
		UUID addon = create("/api/addons", """
				{"name":"Comedor","monthlyPrice":100,"active":true}""");
		String changed = """
				{"name":"Comedor","monthlyPrice":200,"active":true}""";
		call(admin, PUT, "/api/addons/" + addon, changed).andExpect(status().isNoContent());
		call(admin, PUT, "/api/addons/" + addon, changed).andExpect(status().isNoContent());
		call(admin, DELETE, "/api/addons/" + addon, null).andExpect(status().isNoContent());

		assertEquals(List.of("alta adicionales", "edicion adicionales", "baja adicionales"), entries());
		assertEquals("100 200", jdbc.sql("""
				select (datos #>> '{antes,precio_mensual}') || ' ' || (datos #>> '{despues,precio_mensual}')
				from public.registro_auditoria where jardin_id = ? and accion = 'edicion'""")
				.param(school).query(String.class).single());
	}

	@Test
	void doesNotCopyPersonalData() throws Exception {
		UUID family = create("/api/families", """
				{"surname":"Apellido Secreto","familyNumber":"4455"}""");
		create("/api/families/" + family + "/contacts", """
				{"firstName":"Nombre Secreto","lastName":"Otro Secreto","email":"secreto@example.com","phone":"1100000000"}""");
		create("/api/families/" + family + "/billing-profiles", """
				{"documentType":"cuit","documentNumber":"20000000001","legalName":"Razon Secreta","vatCondition":"X"}""");

		String data = jdbc.sql("select string_agg(datos::text, ' ') from public.registro_auditoria where jardin_id = ?")
				.param(school).query(String.class).single();
		for (String secret : List.of("Secret", "secreto@", "1100000000", "20000000001", "4455")) {
			assertFalse(data.contains(secret), secret);
		}
		assertEquals(3, entries().size());
	}

	@Test
	void rejectedChangeLeavesNoEntry() throws Exception {
		String addon = """
				{"name":"Comedor","monthlyPrice":100,"active":true}""";
		create("/api/addons", addon);
		call(admin, POST, "/api/addons", addon).andExpect(status().isConflict());
		assertEquals(1, entries().size());
	}
}
