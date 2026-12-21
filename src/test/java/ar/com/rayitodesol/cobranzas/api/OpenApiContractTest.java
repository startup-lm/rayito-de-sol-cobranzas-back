package ar.com.rayitodesol.cobranzas.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

class OpenApiContractTest extends ApiTest {

	@Test
	void committedContractMatchesTheApi() throws Exception {
		String body = call(admin, HttpMethod.GET, "/v3/api-docs", null)
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		Path file = Path.of("docs/openapi.json");
		String current = json.writerWithDefaultPrettyPrinter().writeValueAsString(json.readTree(body)) + "\n";

		if (Boolean.getBoolean("openapi.write")) {
			Files.createDirectories(file.getParent());
			Files.writeString(file, current);
		}
		assertEquals(json.readTree(Files.readString(file)), json.readTree(current),
				"Regenerar con ./mvnw test -Dopenapi.write=true");
	}
}
