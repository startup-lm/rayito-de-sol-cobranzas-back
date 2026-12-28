package ar.com.rayitodesol.cobranzas.domain.settlement;

import java.util.List;

public record GeneratedSettlement(List<GeneratedLine> lines, List<SettlementError> errors) {
}
