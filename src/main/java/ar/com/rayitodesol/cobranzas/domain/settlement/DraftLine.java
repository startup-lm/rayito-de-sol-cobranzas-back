package ar.com.rayitodesol.cobranzas.domain.settlement;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import ar.com.rayitodesol.cobranzas.domain.fee.DiscountLine;
import java.math.BigDecimal;

/** Línea de una liquidación en borrador. */
public record DraftLine(String id, String studentId, String familyId, ChargeKind kind, String label, long amount,
		String scheduleOptionId, String addonId, Integer enrollmentYear, Integer installment, Integer installments,
		boolean edited, String editReason, DiscountLine.Mode discountMode, BigDecimal discountValue,
		DiscountLine.Base discountBase, boolean siblingDiscount) {

	/** Línea que no es una bonificación. */
	public DraftLine(String id, String studentId, String familyId, ChargeKind kind, String label, long amount,
			String scheduleOptionId, String addonId, Integer enrollmentYear, Integer installment,
			Integer installments, boolean edited, String editReason) {
		this(id, studentId, familyId, kind, label, amount, scheduleOptionId, addonId, enrollmentYear, installment,
				installments, edited, editReason, null, null, null, false);
	}

	DraftLine withAmount(long newAmount, String reason) {
		return new DraftLine(id, studentId, familyId, kind, label, newAmount, scheduleOptionId, addonId,
				enrollmentYear, installment, installments, true, reason, discountMode, discountValue, discountBase, siblingDiscount);
	}

	/** Recalculo automático (ajuste de precios): cambia el monto sin marcar la línea como editada. */
	DraftLine withAmount(long newAmount) {
		return new DraftLine(id, studentId, familyId, kind, label, newAmount, scheduleOptionId, addonId,
				enrollmentYear, installment, installments, edited, editReason, discountMode, discountValue, discountBase, siblingDiscount);
	}

	/** Recalculo de una cuota de matrícula: monto, descripción y numeración, sin marcarla como editada. */
	DraftLine withInstallment(long newAmount, String newLabel, int newInstallment, int newInstallments) {
		return new DraftLine(id, studentId, familyId, kind, newLabel, newAmount, scheduleOptionId, addonId,
				enrollmentYear, newInstallment, newInstallments, edited, editReason, discountMode, discountValue,
				discountBase, siblingDiscount);
	}

	DraftLine withSchedule(ScheduleOption option, long newAmount, String reason) {
		return new DraftLine(id, studentId, familyId, kind, "Cuota " + option.name(), newAmount, option.id(), addonId,
				enrollmentYear, installment, installments, true, reason, discountMode, discountValue, discountBase, siblingDiscount);
	}
}
