package ar.com.rayitodesol.cobranzas.support;

import ar.com.rayitodesol.cobranzas.security.SecurityConfig;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/** Base de las pruebas de integración: base embebida y tokens firmados con una clave local. */
@SpringBootTest
@Import(IntegrationTest.LocalKeys.class)
public abstract class IntegrationTest {

	protected static final String SUPABASE_URL = "http://supabase.test";

	private static final ECKey KEY = generateKey();

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", TestDatabase::jdbcUrl);
		registry.add("spring.datasource.username", () -> "postgres");
		registry.add("spring.datasource.password", () -> "postgres");
		registry.add("supabase.url", () -> SUPABASE_URL);
	}

	@TestConfiguration
	static class LocalKeys {
		@Bean
		@Primary
		JwtDecoder localJwtDecoder() {
			NimbusJwtDecoder decoder = NimbusJwtDecoder
					.withJwkSource(new ImmutableJWKSet<>(new JWKSet(KEY.toPublicJWK())))
					.jwsAlgorithm(SignatureAlgorithm.ES256)
					.build();
			decoder.setJwtValidator(SecurityConfig.tokenValidator(SUPABASE_URL));
			return decoder;
		}
	}

	protected static String token(UUID userId) {
		return token(userId, SUPABASE_URL + "/auth/v1", Instant.now().plusSeconds(600));
	}

	protected static String token(UUID userId, String issuer, Instant expiresAt) {
		JWTClaimsSet claims = new JWTClaimsSet.Builder()
				.subject(userId.toString())
				.issuer(issuer)
				.audience("authenticated")
				.expirationTime(Date.from(expiresAt))
				.build();
		SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.ES256), claims);
		try {
			jwt.sign(new ECDSASigner(KEY));
		}
		catch (JOSEException e) {
			throw new IllegalStateException(e);
		}
		return jwt.serialize();
	}

	private static ECKey generateKey() {
		try {
			return new ECKeyGenerator(Curve.P_256).generate();
		}
		catch (JOSEException e) {
			throw new IllegalStateException(e);
		}
	}
}
