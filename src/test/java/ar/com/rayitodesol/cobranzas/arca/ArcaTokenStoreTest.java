package ar.com.rayitodesol.cobranzas.arca;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ar.com.rayitodesol.cobranzas.persistence.ArcaTokenStore;
import ar.com.rayitodesol.cobranzas.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.IntStream;

class ArcaTokenStoreTest extends IntegrationTest {

	@Autowired ArcaTokenStore store;
	@Autowired JdbcClient jdbc;

	private UUID school() {
		UUID id = UUID.randomUUID();
		jdbc.sql("insert into public.jardines (id, nombre) values (?, 'prueba')").param(id).update();
		return id;
	}

	private static Supplier<AccessTicket> login(AtomicInteger calls, long hours) {
		return () -> new AccessTicket("t" + calls.incrementAndGet(), "s",
				Instant.now().plus(hours, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS));
	}

	@Test
	void concurrentCallsLoginOnlyOnce() {
		UUID school = school();
		AtomicInteger calls = new AtomicInteger();
		var futures = IntStream.range(0, 5)
				.mapToObj(i -> CompletableFuture.supplyAsync(
						() -> store.getOrRenew(school, "wsfe", "homologacion", login(calls, 12))))
				.toList();

		futures.forEach(f -> assertEquals("t1", f.join().token()));
		assertEquals(1, calls.get());
	}

	@Test
	void renewsAnExpiredToken() {
		UUID school = school();
		AtomicInteger calls = new AtomicInteger();
		store.getOrRenew(school, "wsfe", "homologacion", login(calls, -1));

		assertEquals("t2", store.getOrRenew(school, "wsfe", "homologacion", login(calls, 12)).token());
	}
}
