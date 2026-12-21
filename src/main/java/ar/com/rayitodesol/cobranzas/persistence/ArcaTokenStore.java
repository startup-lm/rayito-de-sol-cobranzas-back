package ar.com.rayitodesol.cobranzas.persistence;

import ar.com.rayitodesol.cobranzas.arca.AccessTicket;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Proceso de sistema: no corre en nombre de un usuario, así que filtra siempre por jardín.
 * Un bloqueo en la base evita que dos procesos pidan un token a la vez.
 */
@Repository
public class ArcaTokenStore {

	private static final Duration MARGIN = Duration.ofMinutes(5);

	private final TransactionTemplate transaction;
	private final JdbcClient jdbc;

	public ArcaTokenStore(PlatformTransactionManager manager, JdbcClient jdbc) {
		this.transaction = new TransactionTemplate(manager);
		this.jdbc = jdbc;
	}

	public AccessTicket getOrRenew(UUID schoolId, String service, String environment, Supplier<AccessTicket> login) {
		return transaction.execute(status -> {
			jdbc.sql("select pg_advisory_xact_lock(hashtextextended(?, 0))")
					.param("arca:" + schoolId + ":" + service + ":" + environment)
					.query().singleRow();
			return jdbc.sql("""
					select token, firma, vence_el from public.tokens_arca
					where jardin_id = ? and servicio = ? and entorno = ?""")
					.params(schoolId, service, environment)
					.query((rs, i) -> new AccessTicket(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()))
					.optional()
					.filter(ticket -> ticket.expiresAt().isAfter(Instant.now().plus(MARGIN)))
					.orElseGet(() -> save(schoolId, service, environment, login.get()));
		});
	}

	private AccessTicket save(UUID schoolId, String service, String environment, AccessTicket ticket) {
		jdbc.sql("""
				insert into public.tokens_arca (jardin_id, servicio, entorno, token, firma, vence_el)
				values (?, ?, ?, ?, ?, ?)
				on conflict (jardin_id, servicio, entorno) do update
				set token = excluded.token, firma = excluded.firma, vence_el = excluded.vence_el, creado_el = now()""")
				.params(schoolId, service, environment, ticket.token(), ticket.sign(), Timestamp.from(ticket.expiresAt()))
				.update();
		return ticket;
	}
}
