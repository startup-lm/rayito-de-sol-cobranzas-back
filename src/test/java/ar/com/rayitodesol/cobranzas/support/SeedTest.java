package ar.com.rayitodesol.cobranzas.support;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

class SeedTest {

	@Test
	void seedRunsTwiceOnTheMigratedSchema() throws Exception {
		String seed = Files.readString(Path.of("supabase/seed.sql"));
		try (Connection connection = DriverManager.getConnection(TestDatabase.jdbcUrl(), "postgres", "postgres");
				Statement statement = connection.createStatement()) {
			connection.setAutoCommit(false);
			statement.execute(seed);
			statement.execute(seed);
			connection.rollback();
		}
	}
}
