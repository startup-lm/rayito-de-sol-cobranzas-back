package ar.com.rayitodesol.cobranzas.api;

import static org.springframework.http.HttpMethod.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import java.util.UUID;

class SettingsAndFamiliesTest extends ApiTest {

	private UUID room() throws Exception {
		return create("/api/rooms", """
				{"name":"Sala inventada","roomGroup":"MATERNAL"}""");
	}

	private UUID option(String group) throws Exception {
		return create("/api/schedule-options", """
				{"roomGroup":"%s","name":"Jornada %s","hours":"8 a 12","monthlyFee":1000}""".formatted(group, group));
	}

	private UUID family() throws Exception {
		return create("/api/families", """
				{"name":"Familia Inventada","emails":["a-%s@example.com"]}""".formatted(UUID.randomUUID()));
	}

	private String student(UUID room, UUID option, String addons) {
		return """
				{"name":"Alumno Inventado","roomId":"%s","scheduleOptionId":"%s","shift":"MORNING",
				 "enrolledFrom":"2027-02-01","addonIds":[%s]}""".formatted(room, option, addons);
	}

	@Test
	void savesAndReadsSettings() throws Exception {
		UUID option = option("MATERNAL");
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
		UUID option = option("MATERNAL");
		UUID addon = create("/api/addons", """
				{"name":"Comedor","monthlyPrice":100}""");
		UUID family = family();
		UUID id = create("/api/families/" + family + "/students", student(room, option, "\"" + addon + "\""));
		call(admin, PUT, "/api/students/" + id, student(room, option, "")).andExpect(status().isNoContent());

		call(admin, GET, "/api/families/" + family, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.students[0].name").value("Alumno Inventado"))
				.andExpect(jsonPath("$.students[0].addonIds").isEmpty());
	}

	@Test
	void rejectsScheduleOfAnotherRoomGroup() throws Exception {
		call(admin, POST, "/api/families/" + family() + "/students", student(room(), option("ROOMS_2_TO_4"), ""))
				.andExpect(status().isUnprocessableContent());
	}

	@Test
	void rejectsInvalidCuitAndThirdEmail() throws Exception {
		call(admin, POST, "/api/families/" + family() + "/billing-profiles", """
				{"documentType":"CUIT","documentNumber":"20000000002","legalName":"X","vatCondition":"X"}""")
				.andExpect(status().isUnprocessableContent());
		call(admin, POST, "/api/families", """
				{"name":"X","emails":["a@example.com","b@example.com","c@example.com"]}""")
				.andExpect(status().isBadRequest());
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
				{"name":"X","emails":[]}""").andExpect(status().isForbidden());
	}
}
