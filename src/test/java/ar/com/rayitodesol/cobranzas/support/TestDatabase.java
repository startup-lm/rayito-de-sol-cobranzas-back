package ar.com.rayitodesol.cobranzas.support;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.stream.Stream;

/** Postgres embebido con lo mínimo de Supabase simulado y las migraciones reales aplicadas. */
public final class TestDatabase {

	private static final String SUPABASE_STUB = """
			create role anon nologin;
			create role authenticated nologin;
			create role service_role nologin bypassrls;
			create schema auth;
			create table auth.users (id uuid primary key);
			create function auth.uid() returns uuid language sql stable as $$
			  select (nullif(current_setting('request.jwt.claims', true), '')::json ->> 'sub')::uuid
			$$;
			grant usage on schema auth, public to anon, authenticated, service_role;
			""";

	private static final EmbeddedPostgres POSTGRES = start();

	private TestDatabase() {
	}

	public static String jdbcUrl() {
		return POSTGRES.getJdbcUrl("postgres", "postgres");
	}

	private static EmbeddedPostgres start() {
		try {
			EmbeddedPostgres postgres = EmbeddedPostgres.start();
			try (Connection connection = postgres.getPostgresDatabase().getConnection();
					Statement statement = connection.createStatement();
					Stream<Path> files = Files.list(Path.of("supabase/migrations"))) {
				statement.execute(SUPABASE_STUB);
				List<Path> migrations = files.filter(f -> f.toString().endsWith(".sql")).sorted().toList();
				for (Path migration : migrations) {
					statement.execute(Files.readString(migration));
				}
			}
			return postgres;
		}
		catch (IOException | SQLException e) {
			throw new IllegalStateException("No se pudo preparar la base de pruebas", e);
		}
	}
}
