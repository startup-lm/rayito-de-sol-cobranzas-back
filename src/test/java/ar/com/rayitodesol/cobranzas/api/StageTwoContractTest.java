package ar.com.rayitodesol.cobranzas.api;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Comprueba la estructura de {@code docs/openapi-etapa-2.yaml}: referencias que resuelven, operationId únicos,
 * parámetros de ruta declarados y errores documentados en cada escritura.
 */
class StageTwoContractTest {

	private static final List<String> METHODS = List.of("get", "post", "put", "patch", "delete");

	private static JsonNode contract;

	@BeforeAll
	static void load() {
		contract = YAMLMapper.builder().build().readTree(new File("docs/openapi-etapa-2.yaml"));
	}

	private static List<JsonNode> operations() {
		List<JsonNode> operations = new ArrayList<>();
		contract.get("paths").forEachEntry((path, item) -> METHODS.stream().filter(item::has)
				.forEach(method -> operations.add(item.get(method))));
		return operations;
	}

	@Test
	void declaresOpenApiThree() {
		assertTrue(contract.get("openapi").asString().startsWith("3."));
	}

	@Test
	void everyReferenceResolves() {
		List<String> broken = new ArrayList<>();
		collectRefs(contract, broken);
		assertEquals(List.of(), broken);
	}

	private static void collectRefs(JsonNode node, List<String> broken) {
		if (node.isObject()) {
			node.forEachEntry((key, value) -> {
				if (key.equals("$ref")) {
					JsonNode target = contract.at(value.asString().substring(1));
					if (target.isMissingNode()) {
						broken.add(value.asString());
					}
				}
				else {
					collectRefs(value, broken);
				}
			});
		}
		else if (node.isArray()) {
			node.forEach(child -> collectRefs(child, broken));
		}
	}

	@Test
	void operationIdsAreUnique() {
		Set<String> ids = new HashSet<>();
		for (JsonNode operation : operations()) {
			assertTrue(operation.has("operationId"), operation.toString());
			assertTrue(ids.add(operation.get("operationId").asString()), operation.get("operationId").asString());
		}
	}

	@Test
	void everyPathParameterIsDeclared() {
		Pattern variable = Pattern.compile("\\{(\\w+)}");
		contract.get("paths").forEachEntry((path, item) -> {
			Matcher matcher = variable.matcher(path);
			while (matcher.find()) {
				String name = matcher.group(1);
				boolean declared = false;
				for (JsonNode parameter : item.get("parameters")) {
					JsonNode resolved = parameter.has("$ref") ? contract.at(parameter.get("$ref").asString().substring(1))
							: parameter;
					declared |= resolved.get("name").asString().equals(name) && resolved.get("in").asString().equals("path");
				}
				assertTrue(declared, path + " no declara {" + name + "}");
			}
		});
	}

	@Test
	void everyWriteWithABodyDocumentsItsErrors() {
		for (JsonNode operation : operations()) {
			if (operation.has("requestBody")) {
				boolean documented = false;
				for (String code : operation.get("responses").propertyNames()) {
					documented |= code.startsWith("4");
				}
				assertTrue(documented, operation.get("operationId").asString());
			}
		}
	}
}
