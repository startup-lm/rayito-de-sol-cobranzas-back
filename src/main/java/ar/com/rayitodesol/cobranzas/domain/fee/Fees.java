package ar.com.rayitodesol.cobranzas.domain.fee;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Reglas de la cuota, portadas de {@code lib/domain/fee.ts} del front. */
public final class Fees {

	private static final BigDecimal HALF = new BigDecimal("0.5");
	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
	private static final Set<FeeStatus> CAN_BE_OVERDUE =
			Set.of(FeeStatus.AVISADA, FeeStatus.ABIERTA, FeeStatus.RECHAZADA, FeeStatus.PARCIAL);

	private Fees() {
	}

	public static List<FeeLine> applyDiscounts(List<FeeLine> lines) {
		long cuotaBase = 0;
		long totalBase = 0;
		for (FeeLine line : lines) {
			if (line instanceof ChargeLine charge) {
				totalBase += charge.amount();
				if (charge.kind() == ChargeKind.CUOTA) {
					cuotaBase += charge.amount();
				}
			}
		}
		long cuota = cuotaBase;
		long total = totalBase;
		return lines.stream().map(line -> switch (line) {
			case ChargeLine charge -> charge;
			case DiscountLine discount -> discounted(discount,
					discount.base() == DiscountLine.Base.TOTAL ? total : cuota);
		}).toList();
	}

	private static FeeLine discounted(DiscountLine line, long base) {
		BigDecimal raw = line.mode() == DiscountLine.Mode.PCT
				? BigDecimal.valueOf(base).multiply(line.value()).movePointLeft(2)
				: line.value();
		return new DiscountLine(line.label(), line.mode(), line.value(), line.base(), -round(raw));
	}

	public static long sumLines(List<FeeLine> lines) {
		return lines.stream().mapToLong(FeeLine::amount).sum();
	}

	/** Aplica un aumento porcentual y redondea a la centena. */
	public static long adjustAmount(long amount, BigDecimal pct) {
		if (pct.signum() == 0) {
			return amount;
		}
		BigDecimal hundreds = BigDecimal.valueOf(amount).multiply(HUNDRED.add(pct)).movePointLeft(4);
		return round(hundreds) * 100;
	}

	public static List<FeeLine> adjustLines(List<FeeLine> lines, BigDecimal pct, boolean cuota, boolean adicional) {
		List<FeeLine> adjusted = lines.stream().map(line -> {
			if (line instanceof ChargeLine c
					&& ((c.kind() == ChargeKind.CUOTA && cuota) || (c.kind() == ChargeKind.ADICIONAL && adicional))) {
				return new ChargeLine(c.kind(), c.label(), adjustAmount(c.amount(), pct));
			}
			return line;
		}).toList();
		return applyDiscounts(adjusted);
	}

	public static long surcharge(SurchargeInput in) {
		long balance = in.subtotal() - in.paid();
		if (!in.published() || !in.noticeSent() || !in.today().isAfter(in.dueDate()) || balance <= 0) {
			return 0;
		}
		return round(BigDecimal.valueOf(balance).multiply(in.pct()).movePointLeft(2)) + in.fixed();
	}

	public static long amountOwed(SurchargeInput in) {
		return Math.max(0, in.subtotal() + surcharge(in) - in.paid());
	}

	public static FeeStatus feeStatus(FeeStatusInput in) {
		List<ReceiptStatus> receipts = in.receipts();
		if (!in.published()) {
			return FeeStatus.BORRADOR;
		}
		if (in.paid() >= in.subtotal()) {
			return FeeStatus.FACTURADA;
		}
		if (receipts.contains(ReceiptStatus.PENDIENTE)) {
			return FeeStatus.VERIFICAR;
		}
		if (in.paid() > 0) {
			return FeeStatus.PARCIAL;
		}
		if (!receipts.isEmpty() && receipts.getLast() == ReceiptStatus.RECHAZADO) {
			return FeeStatus.RECHAZADA;
		}
		if (!in.noticeSent()) {
			return FeeStatus.SIN_AVISO;
		}
		return in.noticeOpened() ? FeeStatus.ABIERTA : FeeStatus.AVISADA;
	}

	public static boolean isOverdue(FeeStatus status, LocalDate today, LocalDate dueDate) {
		return CAN_BE_OVERDUE.contains(status) && today.isAfter(dueDate);
	}

	/** Igual que {@code Math.round} del front: el medio redondea hacia arriba, también en negativos. */
	private static long round(BigDecimal value) {
		return value.add(HALF).setScale(0, RoundingMode.FLOOR).longValueExact();
	}
}
