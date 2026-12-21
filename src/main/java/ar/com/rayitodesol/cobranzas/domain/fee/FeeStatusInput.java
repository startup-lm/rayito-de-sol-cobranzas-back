package ar.com.rayitodesol.cobranzas.domain.fee;

import java.util.List;

/** {@code receipts} va en orden cronológico. */
public record FeeStatusInput(boolean published, long subtotal, long paid, List<ReceiptStatus> receipts,
		boolean noticeSent, boolean noticeOpened) {
}
