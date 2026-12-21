package ar.com.rayitodesol.cobranzas.api;

import ar.com.rayitodesol.cobranzas.persistence.UserTransaction;
import ar.com.rayitodesol.cobranzas.security.Member;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class MeController {

	public record MeResponse(UUID schoolId, Member.Role role, UUID familyId) {
	}

	private final UserTransaction transaction;

	public MeController(UserTransaction transaction) {
		this.transaction = transaction;
	}

	@GetMapping("/api/me")
	public MeResponse me() {
		return transaction.execute((member, jdbc) ->
				new MeResponse(member.schoolId(), member.role(), member.familyId()));
	}
}
