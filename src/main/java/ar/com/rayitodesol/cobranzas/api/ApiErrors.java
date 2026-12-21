package ar.com.rayitodesol.cobranzas.api;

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
