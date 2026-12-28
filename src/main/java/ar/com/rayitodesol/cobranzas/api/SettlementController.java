package ar.com.rayitodesol.cobranzas.api;

import ar.com.rayitodesol.cobranzas.domain.settlement.PriceAdjustmentRow;
import ar.com.rayitodesol.cobranzas.domain.settlement.SettlementRuleException;
import ar.com.rayitodesol.cobranzas.persistence.DiscountBase;
import ar.com.rayitodesol.cobranzas.persistence.DiscountMode;
import ar.com.rayitodesol.cobranzas.persistence.SettlementRepository;
import ar.com.rayitodesol.cobranzas.persistence.SettlementRepository.PendingEnrollment;
import ar.com.rayitodesol.cobranzas.persistence.SettlementRepository.Summary;
import ar.com.rayitodesol.cobranzas.persistence.SiblingStep;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** Liquidación mensual, ajuste por inflación, matrícula y descuento por hermanos. Solo para la administración. */
@RestController
@RequestMapping("/api")
public class SettlementController {

	public record Generate(@NotBlank String period) {
	}

	public record LineEdit(@NotNull @PositiveOrZero Long amount, @NotBlank String reason) {
	}

	public record Reason(@NotBlank String reason) {
	}

	public record ScheduleChange(@NotNull UUID scheduleOptionId, @NotBlank String reason) {
	}

	/** {@code quantity} es opcional: sin él se marca 1. Se ignora al desmarcar. */
	public record AddonMark(@NotNull Boolean enabled, @jakarta.validation.constraints.Min(1) Integer quantity) {
	}

	public record DiscountInput(@NotNull DiscountMode mode, @NotNull @PositiveOrZero BigDecimal value,
			@NotNull DiscountBase base, @NotBlank String reason) {
	}

	public record AdjustmentRequest(@NotEmpty List<@NotNull UUID> scheduleOptionIds, @NotNull BigDecimal pct) {
	}

	public record BeforeAfter(long before, long after) {
	}

	public record AdjustmentRow(String scheduleOptionId, String roomGroup, String name, BeforeAfter monthlyFee,
			BeforeAfter enrollmentFee) {
	}

	public record EnrollmentPaid(@NotNull Integer schoolYear, @NotNull LocalDate paidOn) {
	}

	private final SettlementRepository settlements;

	public SettlementController(SettlementRepository settlements) {
		this.settlements = settlements;
	}

	/** Mes de la forma {@code 2027-03}. Solo se liquida de febrero a diciembre. */
	private static YearMonth period(String text) {
		YearMonth period;
		try {
			period = YearMonth.parse(text);
		}
		catch (DateTimeParseException e) {
			throw new SettlementRuleException("invalid_period", "El período debe tener la forma 2027-03");
		}
		if (period.getMonthValue() < 2) {
			throw new SettlementRuleException("invalid_period", "Se liquida de febrero a diciembre");
		}
		return period;
	}

	@GetMapping("/settlements")
	public List<SummaryResponse> list(@RequestParam int year) {
		return settlements.list(year).stream().map(SummaryResponse::of).toList();
	}

	public record SummaryResponse(String period, String status, long total) {
		static SummaryResponse of(Summary s) {
			return new SummaryResponse(s.period().toString(), s.status(), s.total());
		}
	}

	@PostMapping("/settlements")
	@ResponseStatus(HttpStatus.CREATED)
	public SettlementResponse generate(@Valid @RequestBody Generate body) {
		return SettlementResponse.of(settlements.generate(period(body.period())));
	}

	@GetMapping("/settlements/{period}")
	public SettlementResponse get(@PathVariable String period) {
		return SettlementResponse.of(settlements.get(period(period)));
	}

	@PutMapping("/settlements/{period}/lines/{lineId}")
	public SettlementResponse editLine(@PathVariable String period, @PathVariable UUID lineId,
			@Valid @RequestBody LineEdit body) {
		return SettlementResponse.of(settlements.editLine(period(period), lineId, body.amount(), body.reason()));
	}

	@DeleteMapping("/settlements/{period}/lines/{lineId}")
	public SettlementResponse deleteLine(@PathVariable String period, @PathVariable UUID lineId,
			@Valid @RequestBody Reason body) {
		return SettlementResponse.of(settlements.deleteLine(period(period), lineId, body.reason()));
	}

	@PutMapping("/settlements/{period}/students/{studentId}/schedule")
	public SettlementResponse changeSchedule(@PathVariable String period, @PathVariable UUID studentId,
			@Valid @RequestBody ScheduleChange body) {
		return SettlementResponse
				.of(settlements.changeSchedule(period(period), studentId, body.scheduleOptionId(), body.reason()));
	}

	@PutMapping("/settlements/{period}/students/{studentId}/addons/{addonId}")
	public SettlementResponse setAddon(@PathVariable String period, @PathVariable UUID studentId,
			@PathVariable UUID addonId, @Valid @RequestBody AddonMark body) {
		return SettlementResponse.of(settlements.setAddon(period(period), studentId, addonId, body.enabled(),
				body.quantity() == null ? 1 : body.quantity()));
	}

	@PostMapping("/settlements/{period}/missing-students")
	public SettlementResponse addMissingStudents(@PathVariable String period) {
		return SettlementResponse.of(settlements.addMissingStudents(period(period)));
	}

	@PostMapping("/settlements/{period}/students/{studentId}/discounts")
	public SettlementResponse addDiscount(@PathVariable String period, @PathVariable UUID studentId,
			@Valid @RequestBody DiscountInput body) {
		return SettlementResponse.of(
				settlements.addDiscount(period(period), studentId, body.mode(), body.value(), body.base(), body.reason()));
	}

	@PostMapping("/settlements/{period}/publish")
	public SettlementResponse publish(@PathVariable String period) {
		return SettlementResponse.of(settlements.publish(period(period)));
	}

	@PostMapping("/adjustments/preview")
	public List<AdjustmentRow> preview(@Valid @RequestBody AdjustmentRequest body) {
		return settlements.previewAdjustment(new HashSet<>(body.scheduleOptionIds()), body.pct()).stream()
				.map(SettlementController::row).toList();
	}

	@PostMapping("/adjustments")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void apply(@Valid @RequestBody AdjustmentRequest body) {
		settlements.applyAdjustment(new HashSet<>(body.scheduleOptionIds()), body.pct());
	}

	private static AdjustmentRow row(PriceAdjustmentRow r) {
		return new AdjustmentRow(r.optionId(), r.roomGroup(), r.scheduleName(),
				new BeforeAfter(r.monthlyBefore(), r.monthlyAfter()),
				new BeforeAfter(r.enrollmentBefore(), r.enrollmentAfter()));
	}

	@GetMapping("/students/{id}/pending-enrollment")
	public PendingEnrollment pendingEnrollment(@PathVariable UUID id, @RequestParam int schoolYear) {
		return settlements.pendingEnrollment(id, schoolYear);
	}

	@PostMapping("/students/{id}/enrollment-paid")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void enrollmentPaid(@PathVariable UUID id, @Valid @RequestBody EnrollmentPaid body) {
		settlements.registerEnrollmentPaid(id, body.schoolYear(), body.paidOn());
	}

	@PutMapping("/settings/siblings-discount")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void saveSiblingsDiscount(@RequestBody List<@Valid SiblingStep> steps) {
		if (steps.stream().map(SiblingStep::fromChild).distinct().count() != steps.size()) {
			throw new SettlementRuleException("invalid_sibling_step", "Hay dos escalones para el mismo hijo");
		}
		settlements.saveSiblingSteps(steps);
	}
}
