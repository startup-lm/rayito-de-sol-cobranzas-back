package ar.com.rayitodesol.cobranzas.domain.fee;

import java.math.BigDecimal;
import java.time.LocalDate;

public record SurchargeInput(boolean published, boolean noticeSent, long subtotal, long paid, LocalDate today,
		LocalDate dueDate, BigDecimal pct, long fixed) {
}
