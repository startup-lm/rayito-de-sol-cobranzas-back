package ar.com.rayitodesol.cobranzas.domain.settlement;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Configuración que usa la generación del mes.
 *
 * @param materialsMonths meses de materiales por id de jornada
 * @param enrollmentSchoolYear ciclo lectivo de la matrícula que se cobra
 * @param enrollmentMonths meses de las cuotas de matrícula, en orden
 */
public record SettlementSettings(List<ScheduleOption> options, long materialsAmount,
		Map<String, Set<YearMonth>> materialsMonths, int enrollmentSchoolYear, List<YearMonth> enrollmentMonths) {

	public SettlementSettings {
		options = List.copyOf(options);
		materialsMonths = Map.copyOf(materialsMonths);
		enrollmentMonths = List.copyOf(enrollmentMonths);
	}

	public ScheduleOption option(String id) {
		return options.stream().filter(o -> o.id().equals(id)).findFirst().orElse(null);
	}
}
