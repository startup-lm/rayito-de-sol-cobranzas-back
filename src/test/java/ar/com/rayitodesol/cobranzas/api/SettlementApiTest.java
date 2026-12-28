package ar.com.rayitodesol.cobranzas.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpMethod.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

class SettlementApiTest extends ApiTest {

	UUID room;
	UUID option;
	UUID otherOption;
	UUID family;
	UUID student;

	@BeforeEach
	void configure() throws Exception {
		room = create("/api/rooms", """
				{"name":"Sala inventada","roomGroup":"rooms_2_to_4"}""");
		option = create("/api/schedule-options", """
				{"roomGroup":"rooms_2_to_4","name":"Completa","hours":"8 a 18","monthlyFee":1000000}""");
		otherOption = create("/api/schedule-options", """
				{"roomGroup":"rooms_2_to_4","name":"Simple","hours":"8 a 12","monthlyFee":800000}""");
		call(admin, PUT, "/api/settings/billing", """
				{"dueDay":10,"surchargePct":0,"surchargeFixed":0,"materialsAmount":100000}""")
				.andExpect(status().isNoContent());
		call(admin, PUT, "/api/enrollments/2028", """
				{"schoolYear":2028,"fees":[{"scheduleOptionId":"%s","amount":1000000},
				 {"scheduleOptionId":"%s","amount":800000}],"months":["2027-08-01","2027-09-01","2027-10-01","2027-11-01"]}"""
				.formatted(option, otherOption)).andExpect(status().isNoContent());
		call(admin, PUT, "/api/schedule-options/" + option + "/materials-months", """
				{"months":["2027-03-01"]}""").andExpect(status().isNoContent());
		family = create("/api/families", """
				{"surname":"Inventada","familyNumber":null}""");
		create("/api/families/" + family + "/contacts", """
				{"firstName":"Contacto","lastName":"Inventado","email":"c-%s@example.com"}""".formatted(UUID.randomUUID()));
		student = addStudent(family, "2024-05-10", option);
	}

	UUID addStudent(UUID family, String birth, UUID scheduleOption) throws Exception {
		return create("/api/families/" + family + "/students", """
				{"firstName":"Alumno","lastName":"Inventado","birthDate":"%s","roomId":"%s","scheduleOptionId":"%s",
				 "shift":"morning","enrolledFrom":"2027-02-01"}""".formatted(birth, room, scheduleOption));
	}

	JsonNode generate(String period) throws Exception {
		String body = call(admin, POST, "/api/settlements", "{\"period\":\"" + period + "\"}")
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return json.readTree(body);
	}

	JsonNode read(String path) throws Exception {
		return json.readTree(call(admin, GET, path, null).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsString());
	}

	String lineId(JsonNode settlement, String kind) {
		for (JsonNode line : settlement.get("lines")) {
			if (line.get("kind").asString().equals(kind)) {
				return line.get("id").asString();
			}
		}
		throw new AssertionError("sin línea " + kind);
	}

	@Test
	void generatesTheMonthWithTotalsAndRejectsGeneratingItTwice() throws Exception {
		JsonNode march = generate("2027-03");
		assertEquals("draft", march.get("status").asString());
		assertEquals(2, march.get("lines").size());
		// cuota 1.000.000 + materiales 100.000
		assertEquals(1_100_000, march.get("totals").get("total").asLong());
		assertEquals(1_100_000, march.get("totals").get("byStudent").get(0).get("total").asLong());
		assertEquals(0, march.get("totals").get("missingStudentCount").asLong());
		call(admin, POST, "/api/settlements", "{\"period\":\"2027-03\"}").andExpect(status().isConflict());
		call(admin, POST, "/api/settlements", "{\"period\":\"2027-01\"}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("invalid_period"));
		call(admin, POST, "/api/settlements", "{\"period\":\"marzo\"}").andExpect(status().isBadRequest());
		assertEquals(1_100_000, read("/api/settlements/2027-03").get("totals").get("total").asLong());
	}

	@Test
	void generatesEnrollmentInstallmentsInAugust() throws Exception {
		JsonNode august = generate("2027-08");
		assertEquals(1_250_000, august.get("totals").get("total").asLong());
		for (JsonNode line : august.get("lines")) {
			if (line.get("kind").asString().equals("matricula")) {
				assertEquals("Matrícula 2028 (cuota 1 de 4)", line.get("label").asString());
				assertEquals(250_000, line.get("amount").asLong());
			}
		}
	}

	@Test
	void listsTheMonthsOfTheYear() throws Exception {
		generate("2027-03");
		JsonNode months = read("/api/settlements?year=2027");
		assertEquals(11, months.size());
		assertEquals("not_generated", months.get(0).get("status").asString());
		assertEquals("draft", months.get(1).get("status").asString());
		assertEquals(1_100_000, months.get(1).get("total").asLong());
	}

	@Test
	void editsAndDeletesLinesWithAReasonAndKeepsTheDeletedOnes() throws Exception {
		JsonNode march = generate("2027-03");
		String cuota = lineId(march, "cuota");
		call(admin, PUT, "/api/settlements/2027-03/lines/" + cuota, """
				{"amount":900000,"reason":""}""").andExpect(status().isBadRequest());
		call(admin, PUT, "/api/settlements/2027-03/lines/" + cuota, """
				{"amount":900000,"reason":"Beca"}""").andExpect(status().isOk())
				.andExpect(jsonPath("$.totals.total").value(1_000_000))
				.andExpect(jsonPath("$.totals.editedStudentCount").value(1));
		call(admin, PUT, "/api/settlements/2027-03/lines/" + UUID.randomUUID(), """
				{"amount":1,"reason":"x"}""").andExpect(status().isNotFound());

		String materials = lineId(march, "materiales");
		call(admin, DELETE, "/api/settlements/2027-03/lines/" + materials, "{\"reason\":\"Ya los trajo\"}")
				.andExpect(status().isOk()).andExpect(jsonPath("$.totals.total").value(900_000))
				.andExpect(jsonPath("$.deletedLines[0].reason").value("Ya los trajo"))
				.andExpect(jsonPath("$.deletedLines[0].line.kind").value("materiales"));
		assertEquals(1, read("/api/settlements/2027-03").get("deletedLines").size());
	}

	@Test
	void editsLeaveAnAuditTrail() throws Exception {
		JsonNode march = generate("2027-03");
		call(admin, PUT, "/api/settlements/2027-03/lines/" + lineId(march, "cuota"), """
				{"amount":900000,"reason":"Beca"}""").andExpect(status().isOk());
		Integer generated = jdbc.sql("select count(*) from public.registro_auditoria where jardin_id = ? "
				+ "and entidad = 'liquidaciones' and accion = 'alta'").param(school).query(Integer.class).single();
		Integer edited = jdbc.sql("select count(*) from public.registro_auditoria where jardin_id = ? "
				+ "and entidad = 'lineas_liquidacion' and accion = 'edicion'").param(school).query(Integer.class).single();
		assertEquals(1, generated);
		assertEquals(1, edited);
	}

	@Test
	void changesTheScheduleOnlyWithinTheRoomGroup() throws Exception {
		generate("2027-03");
		call(admin, PUT, "/api/settlements/2027-03/students/" + student + "/schedule", """
				{"scheduleOptionId":"%s","reason":"Cambio"}""".formatted(otherOption)).andExpect(status().isOk())
				.andExpect(jsonPath("$.totals.total").value(900_000));
		UUID maternal = create("/api/schedule-options", """
				{"roomGroup":"maternal","name":"Maternal","hours":"8 a 12","monthlyFee":500000}""");
		call(admin, PUT, "/api/settlements/2027-03/students/" + student + "/schedule", """
				{"scheduleOptionId":"%s","reason":"Cambio"}""".formatted(maternal)).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("schedule_outside_room_group"));
	}

	@Test
	void marksAddonsOnlyFromMarch() throws Exception {
		UUID addon = create("/api/addons", """
				{"name":"Comedor diario","monthlyPrice":20000,"active":true}""");
		generate("2027-02");
		call(admin, PUT, "/api/settlements/2027-02/students/" + student + "/addons/" + addon, "{\"enabled\":true}")
				.andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("no_addons_in_february"));
		generate("2027-04");
		call(admin, PUT, "/api/settlements/2027-04/students/" + student + "/addons/" + addon, "{\"enabled\":true}")
				.andExpect(status().isOk()).andExpect(jsonPath("$.totals.total").value(1_020_000))
				.andExpect(jsonPath("$.lines[?(@.kind=='adicional')].label").value("Comedor diario (marzo)"))
				.andExpect(jsonPath("$.lines[?(@.kind=='adicional')].consumptionMonth").value("2027-03"));
		call(admin, PUT, "/api/settlements/2027-04/students/" + student + "/addons/" + addon, "{\"enabled\":false}")
				.andExpect(status().isOk()).andExpect(jsonPath("$.totals.total").value(1_000_000));
		// Marcarlo de nuevo después de haberlo desmarcado funciona.
		call(admin, PUT, "/api/settlements/2027-04/students/" + student + "/addons/" + addon, "{\"enabled\":true}")
				.andExpect(status().isOk());
		// Un adicional inactivo no se puede marcar, pero sí desmarcar.
		call(admin, PUT, "/api/addons/" + addon, """
				{"name":"Comedor diario","monthlyPrice":20000,"active":false}""").andExpect(status().isNoContent());
		call(admin, PUT, "/api/settlements/2027-04/students/" + student + "/addons/" + addon, "{\"enabled\":false}")
				.andExpect(status().isOk());
		call(admin, PUT, "/api/settlements/2027-04/students/" + student + "/addons/" + addon, "{\"enabled\":true}")
				.andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("addon_inactive"));
	}

	@Test
	void addsStudentsRegisteredAfterGenerating() throws Exception {
		generate("2027-03");
		UUID second = addStudent(create("/api/families", """
				{"surname":"Otra","familyNumber":null}"""), "2025-01-01", option);
		call(admin, GET, "/api/settlements/2027-03", null).andExpect(jsonPath("$.totals.missingStudentCount").value(1));
		call(admin, POST, "/api/settlements/2027-03/missing-students", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.totals.total").value(2_200_000))
				.andExpect(jsonPath("$.totals.missingStudentCount").value(0));
		assertNotNull(second);
	}

	@Test
	void studentsWithoutPriceAreErrorsAndBlockPublishing() throws Exception {
		UUID free = create("/api/schedule-options", """
				{"roomGroup":"rooms_2_to_4","name":"Sin precio","hours":"8 a 12","monthlyFee":0}""");
		UUID withoutPrice = addStudent(family, "2023-01-01", free);
		JsonNode march = generate("2027-03");
		assertEquals(1, march.get("errors").size());
		assertEquals(withoutPrice.toString(), march.get("errors").get(0).get("studentId").asString());
		call(admin, POST, "/api/settlements/2027-03/publish", null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("students_without_price"))
				.andExpect(jsonPath("$.errors[0].studentId").value(withoutPrice.toString()));
		call(admin, PUT, "/api/schedule-options/" + free, """
				{"roomGroup":"rooms_2_to_4","name":"Sin precio","hours":"8 a 12","monthlyFee":500000}""")
				.andExpect(status().isNoContent());
		call(admin, POST, "/api/settlements/2027-03/missing-students", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.errors.length()").value(0));
		call(admin, POST, "/api/settlements/2027-03/publish", null).andExpect(status().isOk());
	}

	@Test
	void aPublishedMonthCannotBeChangedNeitherByTheApiNorByTheDatabase() throws Exception {
		JsonNode march = generate("2027-03");
		call(admin, POST, "/api/settlements/2027-03/publish", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("published")).andExpect(jsonPath("$.publishedOn").exists());
		String cuota = lineId(march, "cuota");
		call(admin, PUT, "/api/settlements/2027-03/lines/" + cuota, """
				{"amount":1,"reason":"x"}""").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("settlement_published"));
		call(admin, POST, "/api/settlements/2027-03/publish", null).andExpect(status().isConflict());
		call(admin, POST, "/api/settlements/2027-03/missing-students", null).andExpect(status().isConflict());
		assertThrows(Exception.class, () -> jdbc.sql("update public.lineas_liquidacion set monto = 1 where id = ?::uuid")
				.param(cuota).update());
		assertEquals(1_100_000, read("/api/settlements/2027-03").get("totals").get("total").asLong());
	}

	@Test
	void appliesBonificationsAndTheSiblingsDiscount() throws Exception {
		call(admin, PUT, "/api/settings/siblings-discount", """
				[{"fromChild":2,"mode":"pct","value":10,"base":"cuota"},
				 {"fromChild":3,"mode":"pct","value":20,"base":"cuota"}]""").andExpect(status().isNoContent());
		call(admin, GET, "/api/settings", null).andExpect(jsonPath("$.siblingsDiscount[1].fromChild").value(3))
				.andExpect(jsonPath("$.siblingsDiscount[1].mode").value("pct"));
		call(admin, PUT, "/api/settings/siblings-discount", """
				[{"fromChild":2,"mode":"pct","value":10,"base":"cuota"},{"fromChild":2,"mode":"fijo","value":1,"base":"total"}]""")
				.andExpect(status().isUnprocessableContent());
		call(admin, PUT, "/api/settings/siblings-discount", """
				[{"fromChild":1,"mode":"pct","value":10,"base":"cuota"}]""").andExpect(status().isBadRequest());
		UUID younger = addStudent(family, "2026-02-02", option);
		JsonNode march = generate("2027-03");
		// El mayor paga 1.100.000; el segundo, 1.100.000 - 10% de la cuota.
		assertEquals(1_100_000 + 1_000_000, march.get("totals").get("total").asLong());
		for (JsonNode l : march.get("lines")) {
			if (l.get("kind").asString().equals("bonif")) {
				assertEquals(younger.toString(), l.get("studentId").asString());
				assertEquals(-100_000, l.get("amount").asLong());
				assertEquals("pct", l.get("discount").get("mode").asString());
			}
		}
		call(admin, POST, "/api/settlements/2027-03/students/" + student + "/discounts", """
				{"mode":"fijo","value":50000,"base":"total","reason":"Beca"}""").andExpect(status().isOk())
				.andExpect(jsonPath("$.totals.total").value(2_050_000));
		call(admin, POST, "/api/settlements/2027-03/students/" + student + "/discounts", """
				{"mode":"pct","value":150,"base":"total","reason":"Beca"}""").andExpect(status().isUnprocessableContent());
	}

	@Test
	void previewsAndAppliesTheInflationAdjustment() throws Exception {
		generate("2027-03");
		JsonNode august = generate("2027-08");
		JsonNode published = generate("2027-09");
		call(admin, POST, "/api/settlements/2027-09/publish", null).andExpect(status().isOk());
		String body = "{\"scheduleOptionIds\":[\"" + option + "\"],\"pct\":10}";
		call(admin, POST, "/api/adjustments/preview", body).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].monthlyFee.before").value(1_000_000))
				.andExpect(jsonPath("$[0].monthlyFee.after").value(1_100_000))
				.andExpect(jsonPath("$[0].enrollmentFee.after").value(1_100_000));
		call(admin, POST, "/api/adjustments", "{\"scheduleOptionIds\":[],\"pct\":10}").andExpect(status().isBadRequest());
		call(admin, POST, "/api/adjustments", "{\"scheduleOptionIds\":[\"" + option + "\"],\"pct\":0}")
				.andExpect(status().isBadRequest());
		call(admin, POST, "/api/adjustments", body).andExpect(status().isNoContent());

		// Marzo: cuota 1.100.000 + materiales 100.000.
		assertEquals(1_200_000, read("/api/settlements/2027-03").get("totals").get("total").asLong());
		// Agosto: cuota 1.100.000 + lo que falta de la matrícula nueva (1.100.000 - 250.000 ya publicados en
		// septiembre) repartido entre agosto, octubre y noviembre: 850.000 / 3 = 283.300.
		assertEquals(1_383_300, read("/api/settlements/2027-08").get("totals").get("total").asLong());
		// Lo publicado no cambia.
		assertEquals(published.get("totals").get("total").asLong(),
				read("/api/settlements/2027-09").get("totals").get("total").asLong());
		call(admin, GET, "/api/settings", null).andExpect(jsonPath("$.scheduleOptions[?(@.name=='Completa')].monthlyFee")
				.value(1_100_000));
		assertNotNull(august);
	}

	@Test
	void reportsAndRegistersTheEnrollmentPaidInFull() throws Exception {
		generate("2027-08");
		generate("2027-09");
		call(admin, POST, "/api/settlements/2027-08/publish", null).andExpect(status().isOk());
		call(admin, GET, "/api/students/" + student + "/pending-enrollment?schoolYear=2028", null)
				.andExpect(status().isOk()).andExpect(jsonPath("$.amount").value(750_000));
		call(admin, POST, "/api/students/" + student + "/enrollment-paid", """
				{"schoolYear":2028,"paidOn":"2027-07-01"}""").andExpect(status().isNoContent());
		// El borrador de septiembre pierde su cuota; el publicado de agosto se conserva.
		assertEquals(1_000_000, read("/api/settlements/2027-09").get("totals").get("total").asLong());
		assertEquals(1_250_000, read("/api/settlements/2027-08").get("totals").get("total").asLong());
		call(admin, POST, "/api/students/" + student + "/enrollment-paid", """
				{"schoolYear":2028,"paidOn":"2027-07-02"}""").andExpect(status().isConflict());
		call(admin, GET, "/api/students/" + UUID.randomUUID() + "/pending-enrollment?schoolYear=2028", null)
				.andExpect(status().isNotFound());
	}

	@Test
	void onlyTheAdministrationOfTheSchoolAccessesTheSettlement() throws Exception {
		generate("2027-03");
		UUID familyUser = UUID.randomUUID();
		jdbc.sql("insert into auth.users (id) values (?)").param(familyUser).update();
		jdbc.sql("insert into public.membresias (jardin_id, usuario_id, rol, familia_id) values (?, ?, 'familia', ?)")
				.params(school, familyUser, family).update();
		call(familyUser, GET, "/api/settlements/2027-03", null).andExpect(status().isForbidden());
		call(familyUser, POST, "/api/settlements", "{\"period\":\"2027-04\"}").andExpect(status().isForbidden());

		UUID otherSchool = UUID.randomUUID();
		UUID otherAdmin = UUID.randomUUID();
		jdbc.sql("insert into public.jardines (id, nombre) values (?, 'otro')").param(otherSchool).update();
		jdbc.sql("insert into auth.users (id) values (?)").param(otherAdmin).update();
		jdbc.sql("insert into public.membresias (jardin_id, usuario_id, rol) values (?, ?, 'admin')")
				.params(otherSchool, otherAdmin).update();
		call(otherAdmin, GET, "/api/settlements/2027-03", null).andExpect(status().isNotFound());
		call(otherAdmin, PUT, "/api/settlements/2027-03/lines/" + UUID.randomUUID(), """
				{"amount":1,"reason":"x"}""").andExpect(status().isNotFound());
		assertEquals(0, call(otherAdmin, GET, "/api/settlements?year=2027", null).andReturn().getResponse()
				.getContentAsString().split("\"draft\"", -1).length - 1);
	}

	// --- Correcciones de la revisión de v0.18.0 ---

	private long enrollmentOf(String period) throws Exception {
		long sum = 0;
		for (JsonNode line : read("/api/settlements/" + period).get("lines")) {
			if (line.get("kind").asString().equals("matricula")) {
				sum += line.get("amount").asLong();
			}
		}
		return sum;
	}

	private void saveMonths(String months) throws Exception {
		call(admin, PUT, "/api/enrollments/2028", """
				{"schoolYear":2028,"fees":[{"scheduleOptionId":"%s","amount":1000000},
				 {"scheduleOptionId":"%s","amount":800000}],"months":[%s]}""".formatted(option, otherOption, months))
				.andExpect(status().isNoContent());
	}

	@Test
	void changingTheEnrollmentMonthsKeepsTheTotalAfterOneInstallmentWasPublished() throws Exception {
		for (String month : new String[] { "2027-08", "2027-09", "2027-10", "2027-11" }) {
			generate(month);
		}
		call(admin, POST, "/api/settlements/2027-08/publish", null).andExpect(status().isOk());
		assertEquals(250_000, enrollmentOf("2027-08"));

		saveMonths("\"2027-08-01\",\"2027-09-01\",\"2027-10-01\"");

		assertEquals(375_000, enrollmentOf("2027-09"));
		assertEquals(375_000, enrollmentOf("2027-10"));
		assertEquals(0, enrollmentOf("2027-11"));
		assertEquals(1_000_000, enrollmentOf("2027-08") + enrollmentOf("2027-09") + enrollmentOf("2027-10"));
		assertEquals(250_000, enrollmentOf("2027-08"));
		JsonNode sep = read("/api/settlements/2027-09");
		for (JsonNode line : sep.get("lines")) {
			if (line.get("kind").asString().equals("matricula")) {
				assertEquals("Matrícula 2028 (cuota 2 de 3)", line.get("label").asString());
			}
		}
	}

	@Test
	void aMonthGeneratedAfterTheChangeUsesWhatIsLeft() throws Exception {
		generate("2027-08");
		call(admin, POST, "/api/settlements/2027-08/publish", null).andExpect(status().isOk());
		saveMonths("\"2027-08-01\",\"2027-09-01\",\"2027-10-01\"");
		generate("2027-09");
		generate("2027-10");
		assertEquals(375_000, enrollmentOf("2027-09"));
		assertEquals(375_000, enrollmentOf("2027-10"));
	}

	@Test
	void aPublishedEnrollmentMonthCannotBeRemoved() throws Exception {
		generate("2027-08");
		call(admin, POST, "/api/settlements/2027-08/publish", null).andExpect(status().isOk());
		call(admin, PUT, "/api/enrollments/2028", """
				{"schoolYear":2028,"fees":[{"scheduleOptionId":"%s","amount":1000000}],
				 "months":["2027-09-01","2027-10-01"]}""".formatted(option)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("published_enrollment_month"));
		call(admin, GET, "/api/settings", null)
				.andExpect(jsonPath("$.enrollments[0].months.length()").value(4));
	}

	@Test
	void theEnrollmentPaidInFullShowsInTheFamilyAndLeavesNothingPending() throws Exception {
		call(admin, POST, "/api/students/" + student + "/enrollment-paid", """
				{"schoolYear":2028,"paidOn":"2027-07-01"}""").andExpect(status().isNoContent());
		call(admin, GET, "/api/families/" + family, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.students[0].enrollmentsPaid[0].schoolYear").value(2028))
				.andExpect(jsonPath("$.students[0].enrollmentsPaid[0].paidOn").value("2027-07-01"));
		call(admin, GET, "/api/students/" + student + "/pending-enrollment?schoolYear=2028", null)
				.andExpect(jsonPath("$.amount").value(0));
		call(admin, GET, "/api/students/" + student + "/pending-enrollment?schoolYear=2027", null)
				.andExpect(jsonPath("$.amount").value(0));
	}

	@Test
	void aStudentWhoChangedRoomGroupCanStillHaveTheDraftLinesEditedDeletedAndAdjusted() throws Exception {
		JsonNode march = generate("2027-03");
		UUID maternalRoom = create("/api/rooms", """
				{"name":"Sala maternal","roomGroup":"maternal"}""");
		UUID maternal = create("/api/schedule-options", """
				{"roomGroup":"maternal","name":"Maternal","hours":"8 a 12","monthlyFee":500000}""");
		call(admin, PUT, "/api/students/" + student, """
				{"firstName":"Alumno","lastName":"Inventado","birthDate":"2024-05-10","roomId":"%s",
				 "scheduleOptionId":"%s","shift":"morning","enrolledFrom":"2027-02-01"}"""
				.formatted(maternalRoom, maternal)).andExpect(status().isNoContent());

		call(admin, PUT, "/api/settlements/2027-03/lines/" + lineId(march, "cuota"), """
				{"amount":900000,"reason":"Beca"}""").andExpect(status().isOk());
		call(admin, POST, "/api/adjustments", "{\"scheduleOptionIds\":[\"" + option + "\"],\"pct\":10}")
				.andExpect(status().isNoContent());
		call(admin, DELETE, "/api/settlements/2027-03/lines/" + lineId(march, "materiales"),
				"{\"reason\":\"Ya los trajo\"}").andExpect(status().isOk());
		// Para elegir una jornada nueva en el mes, la del grupo actual.
		call(admin, PUT, "/api/settlements/2027-03/students/" + student + "/schedule", """
				{"scheduleOptionId":"%s","reason":"Cambio de sala"}""".formatted(maternal)).andExpect(status().isOk());
	}

	@Test
	void aPublishedMonthDoesNotReportStudentsAddedAfterPublishing() throws Exception {
		generate("2027-03");
		call(admin, POST, "/api/settlements/2027-03/publish", null).andExpect(status().isOk());
		UUID noPrice = create("/api/schedule-options", """
				{"roomGroup":"rooms_2_to_4","name":"Sin precio","hours":"8 a 12","monthlyFee":0}""");
		addStudent(family, "2023-01-01", noPrice);
		addStudent(family, "2022-01-01", option);
		call(admin, GET, "/api/settlements/2027-03", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.errors.length()").value(0))
				.andExpect(jsonPath("$.totals.missingStudentCount").value(0));
	}

	// --- Cantidad de adicionales y turno opcional ---

	@Test
	void anAddonIsChargedByQuantityTimesPrice() throws Exception {
		UUID addon = create("/api/addons", """
				{"name":"Comedor diario","monthlyPrice":20000,"active":true}""");
		generate("2027-04");
		String path = "/api/settlements/2027-04/students/" + student + "/addons/" + addon;
		call(admin, PUT, path, "{\"enabled\":true,\"quantity\":5}").andExpect(status().isOk())
				.andExpect(jsonPath("$.lines[?(@.kind=='adicional')].quantity").value(5))
				.andExpect(jsonPath("$.lines[?(@.kind=='adicional')].amount").value(100_000))
				.andExpect(jsonPath("$.totals.total").value(1_100_000));
		// Volver a marcarlo con otra cantidad lo recalcula, no lo duplica.
		call(admin, PUT, path, "{\"enabled\":true,\"quantity\":8}").andExpect(status().isOk())
				.andExpect(jsonPath("$.lines[?(@.kind=='adicional')]", org.hamcrest.Matchers.hasSize(1)))
				.andExpect(jsonPath("$.lines[?(@.kind=='adicional')].amount").value(160_000))
				.andExpect(jsonPath("$.totals.total").value(1_160_000));
		// Sin cantidad se marca 1.
		call(admin, PUT, path, "{\"enabled\":false}").andExpect(status().isOk());
		call(admin, PUT, path, "{\"enabled\":true}").andExpect(status().isOk())
				.andExpect(jsonPath("$.lines[?(@.kind=='adicional')].quantity").value(1))
				.andExpect(jsonPath("$.lines[?(@.kind=='adicional')].amount").value(20_000));
		call(admin, PUT, path, "{\"enabled\":true,\"quantity\":0}").andExpect(status().isBadRequest());
		call(admin, PUT, path, "{\"enabled\":true,\"quantity\":-2}").andExpect(status().isBadRequest());
		// La cantidad queda guardada y se lee igual.
		call(admin, PUT, path, "{\"enabled\":true,\"quantity\":3}").andExpect(status().isOk());
		call(admin, GET, "/api/settlements/2027-04", null)
				.andExpect(jsonPath("$.lines[?(@.kind=='adicional')].quantity").value(3));
		assertEquals(3, jdbc.sql("select cantidad from public.lineas_liquidacion where jardin_id = ? and tipo = 'adicional'")
				.param(school).query(Integer.class).single());
	}

	@Test
	void otherLinesDoNotExposeAQuantity() throws Exception {
		call(admin, POST, "/api/settlements", "{\"period\":\"2027-03\"}").andExpect(status().isCreated())
				.andExpect(jsonPath("$.lines[0].quantity").doesNotExist());
	}

	@Test
	void theShiftOfAStudentIsOptionalAndTheScheduleSaysWhetherItHasShift() throws Exception {
		UUID withoutShift = create("/api/schedule-options", """
				{"roomGroup":"rooms_2_to_4","name":"Cualquier nombre","hours":"8 a 18","monthlyFee":900000,
				 "hasShift":false}""");
		call(admin, GET, "/api/settings", null)
				.andExpect(jsonPath("$.scheduleOptions[?(@.id=='" + withoutShift + "')].hasShift").value(false))
				.andExpect(jsonPath("$.scheduleOptions[?(@.id=='" + option + "')].hasShift").value(true));
		UUID noShiftStudent = create("/api/families/" + family + "/students", """
				{"firstName":"Alumno","lastName":"Inventado","birthDate":"2023-01-01","roomId":"%s",
				 "scheduleOptionId":"%s","enrolledFrom":"2027-02-01"}""".formatted(room, withoutShift));
		call(admin, GET, "/api/families/" + family, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.students[?(@.id=='" + noShiftStudent + "')].shift").value(org.hamcrest.Matchers.contains((Object) null)))
				.andExpect(jsonPath("$.students[?(@.id=='" + student + "')].shift").value("morning"));
		// Se puede editar con y sin turno, y renombrar la jornada no cambia el dato.
		call(admin, PUT, "/api/schedule-options/" + withoutShift, """
				{"roomGroup":"rooms_2_to_4","name":"Nombre editado","hours":"8 a 18","monthlyFee":900000,"hasShift":false}""")
				.andExpect(status().isNoContent());
		call(admin, GET, "/api/settings", null)
				.andExpect(jsonPath("$.scheduleOptions[?(@.id=='" + withoutShift + "')].hasShift").value(false));
		call(admin, PUT, "/api/students/" + noShiftStudent, """
				{"firstName":"Alumno","lastName":"Inventado","birthDate":"2023-01-01","roomId":"%s",
				 "scheduleOptionId":"%s","shift":"afternoon","enrolledFrom":"2027-02-01"}""".formatted(room, option))
				.andExpect(status().isNoContent());
		call(admin, PUT, "/api/students/" + noShiftStudent, """
				{"firstName":"Alumno","lastName":"Inventado","birthDate":"2023-01-01","roomId":"%s",
				 "scheduleOptionId":"%s","shift":null,"enrolledFrom":"2027-02-01"}""".formatted(room, withoutShift))
				.andExpect(status().isNoContent());
	}

	@Test
	void ifTheScheduleDoesNotSayAnythingItHasShiftByDefault() throws Exception {
		UUID plain = create("/api/schedule-options", """
				{"roomGroup":"maternal","name":"Sin dato","hours":"8 a 12","monthlyFee":1000}""");
		call(admin, GET, "/api/settings", null)
				.andExpect(jsonPath("$.scheduleOptions[?(@.id=='" + plain + "')].hasShift").value(true));
	}
}
