package ar.com.rayitodesol.cobranzas.domain.settlement;

import java.time.LocalDate;

/** Datos de un alumno para ordenar a los hermanos de una familia. */
public record SiblingInput(StudentInput student, LocalDate birthDate) {
}
