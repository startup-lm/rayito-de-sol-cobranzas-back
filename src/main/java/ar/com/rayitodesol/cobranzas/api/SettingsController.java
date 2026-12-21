package ar.com.rayitodesol.cobranzas.api;

import ar.com.rayitodesol.cobranzas.persistence.SettingsRepository;
import ar.com.rayitodesol.cobranzas.persistence.SettingsRepository.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class SettingsController {

	public record Months(@NotNull List<@NotNull LocalDate> months) {
	}

	private final SettingsRepository settings;

	public SettingsController(SettingsRepository settings) {
		this.settings = settings;
	}

	@GetMapping("/settings")
	public Settings get() {
		return settings.get();
	}

	@PutMapping("/settings/billing")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void saveBilling(@Valid @RequestBody Billing billing) {
		settings.saveBilling(billing);
	}

	@PostMapping("/rooms")
	@ResponseStatus(HttpStatus.CREATED)
	public Created createRoom(@Valid @RequestBody Room room) {
		return new Created(settings.createRoom(room));
	}

	@PutMapping("/rooms/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void updateRoom(@PathVariable UUID id, @Valid @RequestBody Room room) {
		settings.updateRoom(id, room);
	}

	@DeleteMapping("/rooms/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteRoom(@PathVariable UUID id) {
		settings.delete(SettingsRepository.Catalog.ROOM, id);
	}

	@PostMapping("/schedule-options")
	@ResponseStatus(HttpStatus.CREATED)
	public Created createScheduleOption(@Valid @RequestBody ScheduleOption option) {
		return new Created(settings.createScheduleOption(option));
	}

	@PutMapping("/schedule-options/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void updateScheduleOption(@PathVariable UUID id, @Valid @RequestBody ScheduleOption option) {
		settings.updateScheduleOption(id, option);
	}

	@DeleteMapping("/schedule-options/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteScheduleOption(@PathVariable UUID id) {
		settings.delete(SettingsRepository.Catalog.SCHEDULE_OPTION, id);
	}

	@PutMapping("/schedule-options/{id}/materials-months")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void saveMaterialsMonths(@PathVariable UUID id, @Valid @RequestBody Months body) {
		settings.saveMaterialsMonths(id, body.months());
	}

	@PostMapping("/addons")
	@ResponseStatus(HttpStatus.CREATED)
	public Created createAddon(@Valid @RequestBody Addon addon) {
		return new Created(settings.createAddon(addon));
	}

	@PutMapping("/addons/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void updateAddon(@PathVariable UUID id, @Valid @RequestBody Addon addon) {
		settings.updateAddon(id, addon);
	}

	@DeleteMapping("/addons/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteAddon(@PathVariable UUID id) {
		settings.delete(SettingsRepository.Catalog.ADDON, id);
	}

	@PutMapping("/enrollments/{schoolYear}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void saveEnrollment(@PathVariable int schoolYear, @Valid @RequestBody Enrollment enrollment) {
		settings.saveEnrollment(schoolYear, enrollment);
	}
}
