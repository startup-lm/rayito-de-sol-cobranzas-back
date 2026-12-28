package ar.com.rayitodesol.cobranzas.domain.settlement;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import ar.com.rayitodesol.cobranzas.domain.fee.DiscountLine;
import java.math.BigDecimal;

/** Línea de una liquidación en borrador. */
public record DraftLine(String id, String studentId, String familyId, ChargeKind kind, String label, long amount,
		String scheduleOptionId, String addonId, Integer enrollmentYear, Integer installment, Integer installments,
		boolean edited, String editReason, DiscountLine.Mode discountMode, BigDecimal discountValue,
		DiscountLine.Base discountBase, boolean siblingDiscount, int quantity) {

	/** Línea de cantidad 1 (todas menos los adicionales). */
	public DraftLine(String id, String studentId, String familyId, ChargeKind kind, String label, long amount,
			String scheduleOptionId, String addonId, Integer enrollmentYear, Integer installment,
			Integer installments, boolean edited, String editReason, DiscountLine.Mode discountMode,
			BigDecimal discountValue, DiscountLine.Base discountBase, boolean siblingDiscount) {
		this(id, studentId, familyId, kind, label, amount, scheduleOptionId, addonId, enrollmentYear, installment,
				installments, edited, editReason, discountMode, discountValue, discountBase, siblingDiscount, 1);
	}

	/** Línea que no es una bonificación. */
	public DraftLine(String id, String studentId, String familyId, ChargeKind kind, String label, long amount,
			String scheduleOptionId, String addonId, Integer enrollmentYear, Integer installment,
			Integer installments, boolean edited, String editReason) {
		this(id, studentId, familyId, kind, label, amount, scheduleOptionId, addonId, enrollmentYear, installment,
				installments, edited, editReason, null, null, null, false);
	}

	DraftLine withAmount(long newAmount, String reason) {
		return new DraftLine(id, studentId, familyId, kind, label, newAmount, scheduleOptionId, addonId,
				enrollmentYear, installment, installments, true, reason, discountMode, discountValue, discountBase, siblingDiscount, quantity);
	}

	/** Recalculo automático (ajuste de precios): cambia el monto sin marcar la línea como editada. */
	DraftLine withAmount(long newAmount) {
		return new DraftLine(id, studentId, familyId, kind, label, newAmount, scheduleOptionId, addonId,
				enrollmentYear, installment, installments, edited, editReason, discountMode, discountValue, discountBase, siblingDiscount, quantity);
	}

	/** Recalculo de una cuota de matrícula: monto, descripción y numeración, sin marcarla como editada. */
	DraftLine withInstallment(long newAmount, String newLabel, int newInstallment, int newInstallments) {
		return new DraftLine(id, studentId, familyId, kind, newLabel, newAmount, scheduleOptionId, addonId,
				enrollmentYear, newInstallment, newInstallments, edited, editReason, discountMode, discountValue,
				discountBase, siblingDiscount, quantity);
	}

	/** Cambia la cantidad de un adicional y recalcula el monto; deja de contar como editada a mano. */
	DraftLine withQuantity(int newQuantity, long newAmount) {
		return new DraftLine(id, studentId, familyId, kind, label, newAmount, scheduleOptionId, addonId,
				enrollmentYear, installment, installments, false, null, discountMode, discountValue, discountBase,
				siblingDiscount, newQuantity);
	}

	DraftLine withSchedule(ScheduleOption option, long newAmount, String reason) {
		return new DraftLine(id, studentId, familyId, kind, "Cuota " + option.name(), newAmount, option.id(), addonId,
				enrollmentYear, installment, installments, true, reason, discountMode, discountValue, discountBase, siblingDiscount, quantity);
	}
}
