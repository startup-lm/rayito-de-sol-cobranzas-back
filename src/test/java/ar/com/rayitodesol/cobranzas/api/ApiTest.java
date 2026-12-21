package ar.com.rayitodesol.cobranzas.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import ar.com.rayitodesol.cobranzas.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

/** Un jardín nuevo por prueba, con un usuario de la administración. */
@AutoConfigureMockMvc
abstract class ApiTest extends IntegrationTest {

	@Autowired MockMvc mvc;
	@Autowired JdbcClient jdbc;
	@Autowired JsonMapper json;

	UUID school;
	UUID admin;

	@BeforeEach
	void createSchool() {
		school = UUID.randomUUID();
		admin = UUID.randomUUID();
		jdbc.sql("insert into public.jardines (id, nombre) values (?, 'prueba')").param(school).update();
		jdbc.sql("insert into auth.users (id) values (?)").param(admin).update();
		jdbc.sql("insert into public.membresias (jardin_id, usuario_id, rol) values (?, ?, 'admin')")
				.params(school, admin).update();
	}

	ResultActions call(UUID user, HttpMethod method, String path, String body) throws Exception {
		var request = request(method, path).header("Authorization", "Bearer " + token(user));
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mvc.perform(request);
	}

	UUID create(String path, String body) throws Exception {
		var response = call(admin, HttpMethod.POST, path, body)
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return UUID.fromString(json.readTree(response).get("id").asString());
	}
}
