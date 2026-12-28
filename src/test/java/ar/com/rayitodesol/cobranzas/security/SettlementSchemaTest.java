package ar.com.rayitodesol.cobranzas.security;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.rayitodesol.cobranzas.support.TestDatabase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/** Esquema de la liquidación: integridad de las líneas, bloqueo de lo publicado y aislamiento. */
class SettlementSchemaTest {

	private static final String CHECK_VIOLATION = "23514";
	private static final String DENIED = "42501";

	private Connection connection;
	private Statement db;

	private record School(UUID id, UUID admin, UUID family, UUID student, UUID option, UUID settlement) {
	}

	@BeforeEach
	void connect() throws SQLException {
		connection = DriverManager.getConnection(TestDatabase.jdbcUrl(), "postgres", "postgres");
		db = connection.createStatement();
	}

	@AfterEach
	void close() throws SQLException {
		connection.close();
	}

	private UUID id() {
		return UUID.randomUUID();
	}

	private School school() throws SQLException {
		School s = new School(id(), id(), id(), id(), id(), id());
		UUID room = id();
		db.execute("insert into auth.users (id) values ('" + s.admin() + "')");
		db.execute("insert into public.jardines (id, nombre) values ('" + s.id() + "', 'prueba')");
		db.execute("insert into public.membresias (jardin_id, usuario_id, rol) values ('" + s.id() + "', '"
				+ s.admin() + "', 'admin')");
		db.execute("insert into public.salas (id, jardin_id, nombre, grupo_sala) values ('" + room + "', '" + s.id()
				+ "', 'sala', 'maternal')");
		db.execute("insert into public.jornadas (id, jardin_id, grupo_sala, nombre, horario, cuota_mensual) values ('"
				+ s.option() + "', '" + s.id() + "', 'maternal', 'simple', '8 a 12', 1000)");
		db.execute("insert into public.familias (id, jardin_id, apellido) values ('" + s.family() + "', '" + s.id()
				+ "', 'inventada')");
		db.execute("""
				insert into public.alumnos (id, jardin_id, familia_id, nombre, apellido, fecha_nacimiento, sala_id,
				  grupo_sala, jornada_id, turno, fecha_alta)
				values ('%s', '%s', '%s', 'a', 'b', '2024-05-10', '%s', 'maternal', '%s', 'manana', '2027-02-01')"""
				.formatted(s.student(), s.id(), s.family(), room, s.option()));
		db.execute("insert into public.liquidaciones (id, jardin_id, periodo) values ('" + s.settlement() + "', '"
				+ s.id() + "', '2027-03-01')");
		return s;
	}

	private String line(School s, String type, long amount, String extra) {
		return """
				insert into public.lineas_liquidacion (jardin_id, liquidacion_id, alumno_id, familia_id, tipo,
				  descripcion, monto, jornada_id%s)
				values ('%s', '%s', '%s', '%s', '%s', 'x', %d, '%s'%s)"""
				.formatted(extra.isEmpty() ? "" : ", " + extra.split("\\|")[0], s.id(), s.settlement(), s.student(),
						s.family(), type, amount, s.option(), extra.isEmpty() ? "" : ", " + extra.split("\\|")[1]);
	}

	private String stateOf(SQLException e) {
		return e.getSQLState();
	}

	private void assertRejected(String state, String sql) {
		SQLException e = assertThrows(SQLException.class, () -> db.execute(sql), sql);
		assertEquals(state, stateOf(e), e.getMessage());
	}

	@Test
	void validLinesAreAccepted() throws SQLException {
		School s = school();
		db.execute(line(s, "cuota", 1000, ""));
		db.execute(line(s, "materiales", 100, ""));
		db.execute(line(s, "matricula", 250,
				"ciclo_lectivo, numero_cuota, cantidad_cuotas|2027, 1, 4"));
		db.execute(line(s, "bonif", -100, "modo, valor, base|'pct', 10, 'cuota'"));
		db.execute(line(s, "bonif", -50, "modo, valor, base|'fijo', 50, 'total'"));
	}

	@Test
	void amountsAreNegativeOnlyInDiscounts() throws SQLException {
		School s = school();
		assertRejected(CHECK_VIOLATION, line(s, "cuota", -1, ""));
		assertRejected(CHECK_VIOLATION, line(s, "bonif", 1, "modo, valor, base|'pct', 10, 'cuota'"));
	}

	@Test
	void typeSpecificFieldsAreRequired() throws SQLException {
		School s = school();
		assertRejected(CHECK_VIOLATION, line(s, "matricula", 100, ""));
		assertRejected(CHECK_VIOLATION, line(s, "bonif", -1, ""));
		assertRejected(CHECK_VIOLATION, line(s, "adicional", 100, ""));
	}

	@Test
	void oneLinePerStudentAndTypeButManyDiscounts() throws SQLException {
		School s = school();
		db.execute(line(s, "cuota", 1000, ""));
		assertRejected("23505", line(s, "cuota", 1000, ""));
		db.execute(line(s, "bonif", -1, "modo, valor, base|'fijo', 1, 'cuota'"));
		db.execute(line(s, "bonif", -2, "modo, valor, base|'fijo', 2, 'cuota'"));
	}

	@Test
	void editionAndDeletionNeedAReason() throws SQLException {
		School s = school();
		assertRejected(CHECK_VIOLATION, line(s, "cuota", 900, "editada|true"));
		assertRejected(CHECK_VIOLATION, line(s, "cuota", 900, "borrada, motivo_borrado|true, '  '"));
		db.execute(line(s, "cuota", 900, "editada, motivo_edicion|true, 'beca'"));
	}

	@Test
	void scheduleMustBelongToTheStudentsRoomGroup() throws SQLException {
		School s = school();
		UUID other = id();
		db.execute("insert into public.jornadas (id, jardin_id, grupo_sala, nombre, horario, cuota_mensual) values ('"
				+ other + "', '" + s.id() + "', 'salas_2_a_4', 'otra', '8 a 17', 2000)");
		assertRejected(CHECK_VIOLATION, line(s, "cuota", 2000, "").replace(s.option().toString(), other.toString()));
	}

	@Test
	void lineCannotMixStudentAndAnotherFamily() throws SQLException {
		School s = school();
		UUID otherFamily = id();
		db.execute("insert into public.familias (id, jardin_id, apellido) values ('" + otherFamily + "', '" + s.id()
				+ "', 'otra')");
		assertRejected("23503", line(s, "cuota", 1000, "").replace("'" + s.family() + "'", "'" + otherFamily + "'"));
	}

	@Test
	void aPublishedSettlementCannotBeChangedByAnyRole() throws SQLException {
		School s = school();
		db.execute(line(s, "cuota", 1000, ""));
		db.execute("update public.liquidaciones set estado = 'publicada', publicada_el = now(), publicada_por = '"
				+ s.admin() + "' where id = '" + s.settlement() + "'");

		for (String role : new String[] { "postgres", "service_role", "authenticated" }) {
			db.execute("set role " + role);
			try {
				db.execute("select set_config('request.jwt.claims', '{\"sub\":\"" + s.admin() + "\"}', false)");
				assertRejected(CHECK_VIOLATION, "update public.lineas_liquidacion set monto = 1 where liquidacion_id = '"
						+ s.settlement() + "'");
				assertRejected(CHECK_VIOLATION, "delete from public.lineas_liquidacion where liquidacion_id = '"
						+ s.settlement() + "'");
				assertRejected(CHECK_VIOLATION, line(s, "materiales", 100, ""));
				String onSettlement = role.equals("authenticated") ? DENIED : CHECK_VIOLATION;
				assertRejected(CHECK_VIOLATION, "update public.liquidaciones set periodo = '2027-04-01' where id = '"
						+ s.settlement() + "'");
				assertRejected(onSettlement, "delete from public.liquidaciones where id = '" + s.settlement() + "'");
			}
			finally {
				db.execute("reset role");
			}
		}
		assertRejected("P0001", "truncate public.lineas_liquidacion");
	}

	@Test
	void aDraftCanBeEditedAndPublishingNeedsDateAndUser() throws SQLException {
		School s = school();
		db.execute(line(s, "cuota", 1000, ""));
		db.execute("update public.lineas_liquidacion set monto = 900, editada = true, motivo_edicion = 'beca' where liquidacion_id = '"
				+ s.settlement() + "'");
		assertRejected(CHECK_VIOLATION,
				"update public.liquidaciones set estado = 'publicada' where id = '" + s.settlement() + "'");
		db.execute("delete from public.lineas_liquidacion where liquidacion_id = '" + s.settlement() + "'");
	}

	@Test
	void anAdminOfAnotherSchoolSeesAndWritesNothing() throws SQLException {
		School a = school();
		School b = school();
		db.execute(line(a, "cuota", 1000, ""));

		db.execute("set role authenticated");
		try {
			db.execute("select set_config('request.jwt.claims', '{\"sub\":\"" + b.admin() + "\"}', false)");
			for (String table : new String[] { "liquidaciones", "lineas_liquidacion", "matriculas_pagadas",
					"descuentos_hermanos" }) {
				try (ResultSet rs = db.executeQuery("select count(*) from public." + table + " where jardin_id = '"
						+ a.id() + "'")) {
					rs.next();
					assertEquals(0, rs.getInt(1), table);
				}
			}
			assertRejected(DENIED, "insert into public.liquidaciones (jardin_id, periodo) "
					+ "values ('" + a.id() + "', '2027-04-01')");
			assertRejected(DENIED, "insert into public.descuentos_hermanos (jardin_id, desde_hijo, modo, valor, base) "
					+ "values ('" + a.id() + "', 2, 'pct', 10, 'cuota')");
		}
		finally {
			db.execute("reset role");
		}
	}

	@Test
	void aFamilyUserCannotReadTheSettlement() throws SQLException {
		School s = school();
		UUID user = id();
		db.execute("insert into auth.users (id) values ('" + user + "')");
		db.execute("insert into public.membresias (jardin_id, usuario_id, rol, familia_id) values ('" + s.id() + "', '"
				+ user + "', 'familia', '" + s.family() + "')");
		db.execute(line(s, "cuota", 1000, ""));

		db.execute("set role authenticated");
		try {
			db.execute("select set_config('request.jwt.claims', '{\"sub\":\"" + user + "\"}', false)");
			for (String table : new String[] { "liquidaciones", "lineas_liquidacion", "matriculas_pagadas" }) {
				try (ResultSet rs = db.executeQuery("select count(*) from public." + table)) {
					rs.next();
					assertEquals(0, rs.getInt(1), table);
				}
			}
		}
		finally {
			db.execute("reset role");
		}
	}
}
