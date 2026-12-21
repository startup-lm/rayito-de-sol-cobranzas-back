package ar.com.rayitodesol.cobranzas.persistence;

import ar.com.rayitodesol.cobranzas.security.Member;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * Único punto de acceso a la base en nombre de un usuario. Abre una transacción, fija los claims y el
 * rol {@code authenticated} para que se apliquen las reglas de acceso por fila, y resuelve el jardín.
 * Los dos ajustes son locales: terminan con la transacción y no quedan en la conexión del pool.
 */
@Component
public class UserTransaction {

	private final TransactionTemplate transaction;
	private final JdbcClient jdbc;
	private final JsonMapper json;

	public UserTransaction(PlatformTransactionManager manager, JdbcClient jdbc, JsonMapper json) {
		this.transaction = new TransactionTemplate(manager);
		this.jdbc = jdbc;
		this.json = json;
	}

	public <T> T execute(BiFunction<Member, JdbcClient, T> work) {
		if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken auth)) {
			throw new AccessDeniedException("Falta el usuario autenticado");
		}
		UUID userId = UUID.fromString(auth.getToken().getSubject());
		String claims = json.writeValueAsString(Map.of("sub", userId.toString(), "role", "authenticated"));

		return transaction.execute(status -> {
			jdbc.sql("select set_config('request.jwt.claims', ?, true)").param(claims).query().singleRow();
			jdbc.sql("set local role authenticated").update();
			return work.apply(member(userId), jdbc);
		});
	}

	/** Igual que {@link #execute}, pero solo para la administración. */
	public <T> T executeAsAdmin(BiFunction<Member, JdbcClient, T> work) {
		return execute((member, client) -> {
			if (member.role() != Member.Role.ADMIN) {
				throw new AccessDeniedException("Solo la administración puede hacer esta operación");
			}
			return work.apply(member, client);
		});
	}

	private Member member(UUID userId) {
		List<Member> members = jdbc
				.sql("select jardin_id, rol, familia_id from public.membresias where usuario_id = ? limit 2")
				.param(userId)
				.query((rs, row) -> new Member(userId, rs.getObject("jardin_id", UUID.class),
						Member.Role.valueOf(rs.getString("rol").toUpperCase(java.util.Locale.ROOT)),
						rs.getObject("familia_id", UUID.class)))
				.list();
		// Hoy hay un solo jardín. Con más de uno, el request va a tener que indicar cuál.
		if (members.size() != 1) {
			throw new AccessDeniedException("El usuario no tiene un jardín único asignado");
		}
		return members.getFirst();
	}
}
