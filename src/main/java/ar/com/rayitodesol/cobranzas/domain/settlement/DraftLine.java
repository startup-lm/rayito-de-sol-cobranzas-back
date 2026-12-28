package ar.com.rayitodesol.cobranzas.domain.settlement;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;

/** Línea de una liquidación en borrador. */
public record DraftLine(String id, String studentId, String familyId, ChargeKind kind, String label, long amount,
		String scheduleOptionId, String addonId, Integer enrollmentYear, Integer installment, Integer installments,
		boolean edited, String editReason) {

	DraftLine withAmount(long newAmount, String reason) {
		return new DraftLine(id, studentId, familyId, kind, label, newAmount, scheduleOptionId, addonId,
				enrollmentYear, installment, installments, true, reason);
	}

	/** Recalculo automático (ajuste de precios): cambia el monto sin marcar la línea como editada. */
	DraftLine withAmount(long newAmount) {
		return new DraftLine(id, studentId, familyId, kind, label, newAmount, scheduleOptionId, addonId,
				enrollmentYear, installment, installments, edited, editReason);
	}

	DraftLine withSchedule(ScheduleOption option, long newAmount, String reason) {
		return new DraftLine(id, studentId, familyId, kind, "Cuota " + option.name(), newAmount, option.id(), addonId,
				enrollmentYear, installment, installments, true, reason);
	}
}
