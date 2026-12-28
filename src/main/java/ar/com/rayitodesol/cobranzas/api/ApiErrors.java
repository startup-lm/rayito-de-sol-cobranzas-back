package ar.com.rayitodesol.cobranzas.api;

import ar.com.rayitodesol.cobranzas.domain.settlement.SettlementRuleException;
import ar.com.rayitodesol.cobranzas.persistence.NotFoundException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.sql.SQLException;

/** Traduce los errores a respuestas HTTP sin exponer detalles de la base. */
@RestControllerAdvice
public class ApiErrors {

	@ExceptionHandler(NotFoundException.class)
	ProblemDetail notFound() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "No encontrado");
	}

	@ExceptionHandler(SettlementRuleException.class)
	ProblemDetail rule(SettlementRuleException e) {
		HttpStatus status = switch (e.code()) {
			case "settlement_published", "students_without_price", "published_enrollment_month" -> HttpStatus.CONFLICT;
			case "line_not_found" -> HttpStatus.NOT_FOUND;
			case "invalid_percentage", "no_schedules_chosen", "invalid_period" -> HttpStatus.BAD_REQUEST;
			default -> HttpStatus.UNPROCESSABLE_CONTENT;
		};
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
		problem.setProperty("code", e.code());
		if (!e.errors().isEmpty()) {
			problem.setProperty("errors", e.errors().stream().map(x -> java.util.Map.of("studentId", x.studentId(),
					"familyId", x.familyId(), "message", x.message())).toList());
		}
		return problem;
	}

	@ExceptionHandler(DataAccessException.class)
	ProblemDetail database(DataAccessException e) {
		String state = e.getMostSpecificCause() instanceof SQLException sql ? sql.getSQLState() : null;
		return switch (state == null ? "" : state) {
			case "23505" -> ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Ya existe un registro con esos datos");
			case "23503", "23514", "23502" -> ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT,
					"Los datos no cumplen las reglas: revisar referencias, valores y registros en uso");
			case "42501" -> ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Operación no permitida");
			default -> throw e;
		};
	}
}
