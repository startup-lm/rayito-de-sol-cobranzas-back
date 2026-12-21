package ar.com.rayitodesol.cobranzas.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import ar.com.rayitodesol.cobranzas.support.TestDatabase;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** Permisos del usuario con el que se conecta la API. */
class ApiDatabaseUserTest {

	private static final String DENIED = "42501";

	private interface Check {
		void run(Statement statement) throws SQLException;
	}

	private void asApiUser(Check check) throws SQLException {
		try (Connection connection = DriverManager.getConnection(TestDatabase.jdbcUrl(), "postgres", "postgres");
				Statement statement = connection.createStatement()) {
			connection.setAutoCommit(false);
			statement.execute("set session authorization cobranzas_api");
			check.run(statement);
			connection.rollback();
		}
	}

	@Test
	void cannotReachFamilyDataWithoutSwitchingRole() throws SQLException {
		for (String table : new String[] { "familias", "alumnos", "membresias", "registro_auditoria" }) {
			asApiUser(statement -> assertEquals(DENIED,
					assertThrows(SQLException.class, () -> statement.execute("select * from public." + table))
							.getSQLState(), table));
		}
	}

	@Test
	void canSwitchToAuthenticated() throws SQLException {
		asApiUser(statement -> {
			statement.execute("set local role authenticated");
			statement.execute("select * from public.familias");
		});
	}

	@Test
	void canRunItsSystemProcesses() throws SQLException {
		asApiUser(statement -> {
			statement.execute("select id from public.jardines");
			statement.execute("select * from public.tokens_arca");
		});
	}
}
