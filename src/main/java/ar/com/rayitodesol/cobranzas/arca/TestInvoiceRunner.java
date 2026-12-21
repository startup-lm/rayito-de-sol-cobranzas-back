package ar.com.rayitodesol.cobranzas.arca;

import ar.com.rayitodesol.cobranzas.persistence.ArcaTokenStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** Emite a mano una factura de prueba en homologación y termina. Ver README. */
@Component
@ConditionalOnBooleanProperty("arca.test-invoice")
class TestInvoiceRunner implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(TestInvoiceRunner.class);
	private static final long TEST_AMOUNT = 1000;

	private final Environment env;
	private final ArcaTokenStore tokens;
	private final JdbcClient jdbc;
	private final ConfigurableApplicationContext context;

	TestInvoiceRunner(Environment env, ArcaTokenStore tokens, JdbcClient jdbc, ConfigurableApplicationContext context) {
		this.env = env;
		this.tokens = tokens;
		this.jdbc = jdbc;
		this.context = context;
	}

	@Override
	public void run(ApplicationArguments args) {
		List<UUID> schools = jdbc.sql("select id from public.jardines limit 2").query(UUID.class).list();
		if (schools.size() != 1) {
			throw new IllegalStateException("Se espera un único jardín en la base");
		}
		Wsaa wsaa = Homologacion.wsaa(CmsSigner.fromPem(Path.of(env.getRequiredProperty("ARCA_CERT_PATH")),
				Path.of(env.getRequiredProperty("ARCA_KEY_PATH"))));
		AccessTicket ticket = tokens.getOrRenew(schools.getFirst(), "wsfe", "homologacion", () -> wsaa.login("wsfe"));

		Invoicing invoicing = new Invoicing(Homologacion.wsfe(), env.getRequiredProperty("ARCA_CUIT", Long.class),
				env.getRequiredProperty("ARCA_PUNTO_VENTA", Integer.class));
		Invoicing.Result result = invoicing.issue(ticket, TEST_AMOUNT,
				LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires")));
		log.info("Factura de prueba {} autorizada. CAE {}, vence {}", result.number(), result.cae(),
				result.caeExpiresOn());
		System.exit(SpringApplication.exit(context));
	}
}
