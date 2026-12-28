package ar.com.rayitodesol.cobranzas.api;

import ar.com.rayitodesol.cobranzas.domain.tax.Cuit;
import ar.com.rayitodesol.cobranzas.persistence.FamilyRepository;
import ar.com.rayitodesol.cobranzas.persistence.FamilyRepository.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class FamilyController {

	private final FamilyRepository families;

	public FamilyController(FamilyRepository families) {
		this.families = families;
	}

	@GetMapping("/families")
	public List<Family> list() {
		return families.list();
	}

	@GetMapping("/families/{id}")
	public Family get(@PathVariable UUID id) {
		return families.get(id);
	}

	@PostMapping("/families")
	@ResponseStatus(HttpStatus.CREATED)
	public Created create(@Valid @RequestBody FamilyData data) {
		return new Created(families.create(data));
	}

	@PutMapping("/families/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void update(@PathVariable UUID id, @Valid @RequestBody FamilyData data) {
		families.update(id, data);
	}

	@PostMapping("/families/{familyId}/contacts")
	@ResponseStatus(HttpStatus.CREATED)
	public Created createContact(@PathVariable UUID familyId, @Valid @RequestBody ContactData data) {
		return new Created(families.createContact(familyId, data));
	}

	@PutMapping("/families/{familyId}/contacts/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void updateContact(@PathVariable UUID familyId, @PathVariable UUID id,
			@Valid @RequestBody ContactData data) {
		families.updateContact(familyId, id, data);
	}

	@DeleteMapping("/families/{familyId}/contacts/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteContact(@PathVariable UUID familyId, @PathVariable UUID id) {
		families.deleteContact(familyId, id);
	}

	@PostMapping("/families/{familyId}/students")
	@ResponseStatus(HttpStatus.CREATED)
	public Created createStudent(@PathVariable UUID familyId, @Valid @RequestBody StudentData data) {
		return new Created(families.createStudent(familyId, data));
	}

	@PutMapping("/students/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void updateStudent(@PathVariable UUID id, @Valid @RequestBody StudentData data) {
		families.updateStudent(id, data);
	}

	@PostMapping("/families/{familyId}/billing-profiles")
	@ResponseStatus(HttpStatus.CREATED)
	public Created createProfile(@PathVariable UUID familyId, @Valid @RequestBody BillingProfileData data) {
		checkDocument(data);
		return new Created(families.createBillingProfile(familyId, data));
	}

	@PutMapping("/families/{familyId}/billing-profiles/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void updateProfile(@PathVariable UUID familyId, @PathVariable UUID id,
			@Valid @RequestBody BillingProfileData data) {
		checkDocument(data);
		families.updateBillingProfile(familyId, id, data);
	}

	@DeleteMapping("/families/{familyId}/billing-profiles/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteProfile(@PathVariable UUID familyId, @PathVariable UUID id) {
		families.deleteBillingProfile(familyId, id);
	}

	private static void checkDocument(BillingProfileData data) {
		if (data.documentType() == DocumentType.CUIT && !Cuit.isValid(data.documentNumber())) {
			throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "CUIT inválido");
		}
	}
}
