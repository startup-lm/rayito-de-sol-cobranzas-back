package ar.com.rayitodesol.cobranzas.api;

import static org.springframework.http.HttpMethod.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import java.util.UUID;

class SettingsAndFamiliesTest extends ApiTest {

	private UUID room() throws Exception {
		return create("/api/rooms", """
				{"name":"Sala inventada","roomGroup":"maternal"}""");
	}

	private UUID option(String group) throws Exception {
		return create("/api/schedule-options", """
				{"roomGroup":"%s","name":"Jornada %s","hours":"8 a 12","monthlyFee":1000}""".formatted(group, group));
	}

	private UUID family() throws Exception {
		UUID family = create("/api/families", """
				{"surname":"Inventada","familyNumber":null}""");
		create("/api/families/" + family + "/contacts", contact("a-" + UUID.randomUUID() + "@example.com"));
		return family;
	}

	private static String contact(String email) {
		return """
				{"firstName":"Contacto","lastName":"Inventado","email":"%s"}""".formatted(email);
	}

	private String student(UUID room, UUID option) {
		return """
				{"firstName":"Alumno","lastName":"Inventado","birthDate":"2024-05-10","roomId":"%s",
				 "scheduleOptionId":"%s","shift":"morning","enrolledFrom":"2027-02-01"}""".formatted(room, option);
	}

	@Test
	void savesAndReadsSettings() throws Exception {
		UUID option = option("maternal");
		call(admin, PUT, "/api/settings/billing", """
				{"dueDay":10,"surchargePct":3.5,"surchargeFixed":0,"materialsAmount":500}""")
				.andExpect(status().isNoContent());
		call(admin, PUT, "/api/enrollments/2027", """
				{"schoolYear":2027,"fees":[{"scheduleOptionId":"%s","amount":2000}],"months":["2026-09-01"]}"""
				.formatted(option)).andExpect(status().isNoContent());
		call(admin, PUT, "/api/schedule-options/" + option + "/materials-months", """
				{"months":["2027-03-01"]}""").andExpect(status().isNoContent());

		call(admin, GET, "/api/settings", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.billing.surchargePct").value(3.5))
				.andExpect(jsonPath("$.enrollments[0].fees[0].amount").value(2000))
				.andExpect(jsonPath("$.enrollments[0].months[0]").value("2026-09-01"))
				.andExpect(jsonPath("$.materials[0].months[0]").value("2027-03-01"));
	}

	@Test
	void managesFamilyWithStudent() throws Exception {
		UUID room = room();
		UUID option = option("maternal");
		UUID family = family();
		UUID id = create("/api/families/" + family + "/students", student(room, option));
		call(admin, PUT, "/api/students/" + id, student(room, option).replace("2024-05-10", "2023-01-02"))
				.andExpect(status().isNoContent());

		call(admin, GET, "/api/families/" + family, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.surname").value("Inventada"))
				.andExpect(jsonPath("$.students[0].firstName").value("Alumno"))
				.andExpect(jsonPath("$.students[0].birthDate").value("2023-01-02"))
				.andExpect(jsonPath("$.students[0].shift").value("morning"))
				.andExpect(jsonPath("$.contacts[0].lastName").value("Inventado"));
	}

	@Test
	void rejectsScheduleOfAnotherRoomGroup() throws Exception {
		call(admin, POST, "/api/families/" + family() + "/students", student(room(), option("rooms_2_to_4")))
				.andExpect(status().isUnprocessableContent());
	}

	@Test
	void familyAcceptsManyContactsButKeepsOne() throws Exception {
		UUID family = family();
		UUID second = create("/api/families/" + family + "/contacts", contact("segundo@example.com"));
		create("/api/families/" + family + "/contacts", contact("tercero@example.com"));
		call(admin, GET, "/api/families/" + family, null).andExpect(jsonPath("$.contacts.length()").value(3));

		call(admin, POST, "/api/families/" + family + "/contacts", contact("segundo@example.com"))
				.andExpect(status().isConflict());
		call(admin, PUT, "/api/families/" + family + "/contacts/" + second, contact("otro@example.com"))
				.andExpect(status().isNoContent());

		var contacts = json.readTree(call(admin, GET, "/api/families/" + family, null).andReturn().getResponse()
				.getContentAsString()).get("contacts");
		for (int i = 0; i < contacts.size() - 1; i++) {
			call(admin, DELETE, "/api/families/" + family + "/contacts/" + contacts.get(i).get("id").asString(), null)
					.andExpect(status().isNoContent());
		}
		call(admin, DELETE, "/api/families/" + family + "/contacts/"
				+ contacts.get(contacts.size() - 1).get("id").asString(), null)
				.andExpect(status().isUnprocessableContent());
	}

	@Test
	void rejectsInvalidCuit() throws Exception {
		call(admin, POST, "/api/families/" + family() + "/billing-profiles", """
				{"documentType":"cuit","documentNumber":"20000000002","legalName":"X","vatCondition":"X"}""")
				.andExpect(status().isUnprocessableContent());
	}

	@Test
	void familyUserReadsOnlyItsFamilyAndCannotWrite() throws Exception {
		UUID mine = family();
		UUID other = family();
		UUID user = UUID.randomUUID();
		jdbc.sql("insert into auth.users (id) values (?)").param(user).update();
		jdbc.sql("insert into public.membresias (jardin_id, usuario_id, rol, familia_id) values (?, ?, 'familia', ?)")
				.params(school, user, mine).update();

		call(user, GET, "/api/families", null).andExpect(jsonPath("$.length()").value(1));
		call(user, GET, "/api/families/" + other, null).andExpect(status().isNotFound());
		call(user, POST, "/api/families", """
				{"surname":"X"}""").andExpect(status().isForbidden());
	}
}
