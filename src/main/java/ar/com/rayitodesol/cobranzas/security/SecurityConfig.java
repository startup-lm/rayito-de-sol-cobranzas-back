package ar.com.rayitodesol.cobranzas.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import java.util.List;

@Configuration
public class SecurityConfig {

	@Bean
	SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
		return http
				// Sin cookies ni sesión: cada request trae su token, no hay CSRF posible.
				.csrf(csrf -> csrf.disable())
				.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(a -> a
						.requestMatchers("/actuator/health").permitAll()
						.anyRequest().authenticated())
				.oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults()))
				.build();
	}

	@Bean
	JwtDecoder jwtDecoder(@Value("${supabase.url}") String supabaseUrl) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder
				.withJwkSetUri(supabaseUrl + "/auth/v1/.well-known/jwks.json")
				.jwsAlgorithm(SignatureAlgorithm.ES256)
				.build();
		decoder.setJwtValidator(tokenValidator(supabaseUrl));
		return decoder;
	}

	/** Exige emisor, vencimiento y audiencia de un usuario con sesión de Supabase. */
	public static OAuth2TokenValidator<Jwt> tokenValidator(String supabaseUrl) {
		return new DelegatingOAuth2TokenValidator<>(
				JwtValidators.createDefaultWithIssuer(supabaseUrl + "/auth/v1"),
				new JwtClaimValidator<List<String>>(JwtClaimNames.AUD, aud -> aud != null && aud.contains("authenticated")),
				new JwtClaimValidator<Object>(JwtClaimNames.EXP, exp -> exp != null),
				new JwtClaimValidator<String>(JwtClaimNames.SUB, sub -> sub != null));
	}
}
