package ar.com.rayitodesol.cobranzas.persistence;

import ar.com.rayitodesol.cobranzas.domain.fee.ChargeKind;
import ar.com.rayitodesol.cobranzas.domain.fee.DiscountLine;
import ar.com.rayitodesol.cobranzas.domain.fee.Fees;
import ar.com.rayitodesol.cobranzas.domain.settlement.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.YearMonth;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Liquidación mensual. Cada operación carga el borrador desde la base, aplica la regla del dominio y guarda las
 * diferencias, todo en una transacción con el usuario y con la liquidación bloqueada.
 */
@Repository
public class SettlementRepository {

	/** Un mes de la liquidación. {@code publishedOn} es null en el borrador. */
	public record Stored(UUID id, Draft draft, LocalDate publishedOn, int missingStudentCount) {
	}

	public record Summary(YearMonth period, String status, long total) {
	}

	public record PendingEnrollment(int schoolYear, long amount) {
	}

	/** Todas las fechas del negocio son de Argentina, sea cual sea la zona del servidor. */
	static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

	private static final String MATERNAL = "Ciclo maternal";
	private static final String ROOMS = "Salas de 2, 3 y 4 años";

	/** El dominio compara y muestra el grupo de sala con el mismo texto, así que se usa el nombre legible. */
	private static String groupLabel(String column) {
		return column.equals("maternal") ? MATERNAL : ROOMS;
	}

	private final UserTransaction transaction;

	public SettlementRepository(UserTransaction transaction) {
		this.transaction = transaction;
	}

	/** Fecha de un instante en Argentina: a las 22:00 del 31 ya es el 1 en UTC, pero el día del negocio es el 31. */
	static LocalDate argentinaDate(OffsetDateTime instant) {
		return instant == null ? null : instant.atZoneSameInstant(ZONE).toLocalDate();
	}

	private static Supplier<String> ids() {
		return () -> UUID.randomUUID().toString();
	}

	// --- Contexto: configuración y alumnos ---

	private record Student(StudentInput input, LocalDate birthDate, String roomGroup) {
	}

	private record Context(SettlementSettings settings, List<Student> students, List<SiblingDiscountStep> steps,
			Map<String, String> addonNames, Map<String, Long> addonPrices, Set<String> activeAddons) {

		List<StudentInput> inputs() {
			return students.stream().map(Student::input).toList();
		}

		Map<String, StudentInput> byId() {
			return students.stream().collect(Collectors.toMap(s -> s.input().id(), Student::input));
		}

		Student student(String id) {
			return students.stream().filter(s -> s.input().id().equals(id)).findFirst()
					.orElseThrow(NotFoundException::new);
		}
	}

	private Context context(JdbcClient jdbc, UUID school, YearMonth period) {
		return context(jdbc, school, period, enrollmentYear(jdbc, school, period));
	}

	private Context context(JdbcClient jdbc, UUID school, YearMonth period, int year) {
		List<ScheduleOption> options = options(jdbc, school, year);
		long materials = jdbc.sql("select monto_materiales from public.configuracion_jardin where jardin_id = ?")
				.param(school).query(Long.class).optional().orElse(0L);
		Map<String, Set<YearMonth>> materialsMonths = new HashMap<>();
		jdbc.sql("select jornada_id, mes from public.meses_materiales where jardin_id = ?").param(school)
				.query((rs, i) -> Map.entry(rs.getString(1), YearMonth.from(rs.getObject(2, LocalDate.class))))
				.list().forEach(e -> materialsMonths.computeIfAbsent(e.getKey(), k -> new HashSet<>()).add(e.getValue()));
		List<YearMonth> months = jdbc
				.sql("select mes from public.meses_matricula where jardin_id = ? and ciclo_lectivo = ? order by mes")
				.params(school, year).query((rs, i) -> YearMonth.from(rs.getObject(1, LocalDate.class))).list();
		Map<String, Set<Integer>> paid = new HashMap<>();
		jdbc.sql("select alumno_id, ciclo_lectivo from public.matriculas_pagadas where jardin_id = ?").param(school)
				.query((rs, i) -> Map.entry(rs.getString(1), rs.getInt(2))).list()
				.forEach(e -> paid.computeIfAbsent(e.getKey(), k -> new HashSet<>()).add(e.getValue()));
		// Lo que ya está en meses publicados de la matrícula de este ciclo, por alumno.
		Map<String, Long> billed = new HashMap<>();
		Map<String, Set<YearMonth>> publishedMonths = new HashMap<>();
		jdbc.sql("""
				select x.alumno_id, l.periodo, sum(x.monto) from public.lineas_liquidacion x
				join public.liquidaciones l on l.id = x.liquidacion_id
				where x.jardin_id = ? and x.tipo = 'matricula' and x.ciclo_lectivo = ? and l.estado = 'publicada'
				  and not x.borrada group by x.alumno_id, l.periodo""").params(school, year)
				.query((rs, i) -> {
					billed.merge(rs.getString(1), rs.getLong(3), Long::sum);
					publishedMonths.computeIfAbsent(rs.getString(1), k -> new HashSet<>())
							.add(YearMonth.from(rs.getObject(2, LocalDate.class)));
					return 0;
				}).list();
		List<Student> students = jdbc.sql("""
				select id, familia_id, jornada_id, fecha_alta, fecha_baja, fecha_nacimiento, grupo_sala
				from public.alumnos where jardin_id = ? order by fecha_nacimiento, id""").param(school)
				.query((rs, i) -> new Student(new StudentInput(rs.getString(1), rs.getString(2), rs.getString(3),
						rs.getObject(4, LocalDate.class), rs.getObject(5, LocalDate.class),
						paid.getOrDefault(rs.getString(1), Set.of()), billed.getOrDefault(rs.getString(1), 0L),
						publishedMonths.getOrDefault(rs.getString(1), Set.of())), rs.getObject(6, LocalDate.class),
						groupLabel(rs.getString(7))))
				.list();
		List<SiblingDiscountStep> steps = steps(jdbc, school);
		Map<String, String> addonNames = new HashMap<>();
		Map<String, Long> addonPrices = new HashMap<>();
		Set<String> activeAddons = new HashSet<>();
		jdbc.sql("select id, nombre, precio_mensual, activo from public.adicionales where jardin_id = ?").param(school)
				.query((rs, i) -> {
					addonNames.put(rs.getString(1), rs.getString(2));
					addonPrices.put(rs.getString(1), rs.getLong(3));
					if (rs.getBoolean(4)) {
						activeAddons.add(rs.getString(1));
					}
					return 0;
				}).list();
		return new Context(new SettlementSettings(options, materials, materialsMonths, year, months), students, steps,
				addonNames, addonPrices, activeAddons);
	}

	/** Ciclo lectivo cuyas cuotas de matrícula incluyen el mes; si ninguno, el más reciente configurado. */
	private int enrollmentYear(JdbcClient jdbc, UUID school, YearMonth period) {
		return jdbc.sql("""
				select ciclo_lectivo from public.meses_matricula where jardin_id = ? and mes = ?""")
				.params(school, Date.valueOf(period.atDay(1))).query(Integer.class).optional()
				.orElseGet(() -> jdbc.sql("select max(ciclo_lectivo) from public.meses_matricula where jardin_id = ?")
						.param(school).query(Integer.class).optional().orElse(period.getYear() + 1));
	}

	private List<ScheduleOption> options(JdbcClient jdbc, UUID school, Integer year) {
		return jdbc.sql("""
				select j.id, j.grupo_sala, j.nombre, j.cuota_mensual,
				  coalesce((select m.monto from public.matriculas m
				            where m.jardin_id = j.jardin_id and m.jornada_id = j.id and m.ciclo_lectivo = ?), 0)
				from public.jornadas j where j.jardin_id = ? order by j.grupo_sala, j.cuota_mensual, j.nombre""")
				.params(year, school)
				.query((rs, i) -> new ScheduleOption(rs.getString(1), groupLabel(rs.getString(2)), rs.getString(3),
						rs.getLong(4), rs.getLong(5)))
				.list();
	}

	private List<SiblingDiscountStep> steps(JdbcClient jdbc, UUID school) {
		return jdbc.sql("""
				select desde_hijo, modo, valor, base from public.descuentos_hermanos
				where jardin_id = ? order by desde_hijo""").param(school)
				.query((rs, i) -> new SiblingDiscountStep(rs.getInt(1), mode(rs.getString(2)), rs.getBigDecimal(3),
						base(rs.getString(4))))
				.list();
	}

	private static DiscountLine.Mode mode(String s) {
		return s.equals("pct") ? DiscountLine.Mode.PCT : DiscountLine.Mode.FIJO;
	}

	private static String mode(DiscountLine.Mode m) {
		return m == DiscountLine.Mode.PCT ? "pct" : "fijo";
	}

	private static DiscountLine.Base base(String s) {
		return s.equals("cuota") ? DiscountLine.Base.CUOTA : DiscountLine.Base.TOTAL;
	}

	private static String base(DiscountLine.Base b) {
		return b == DiscountLine.Base.CUOTA ? "cuota" : "total";
	}

	// --- Carga y guardado del borrador ---

	private record Header(UUID id, boolean published, LocalDate publishedOn) {
	}

	private Header header(JdbcClient jdbc, UUID school, YearMonth period) {
		return jdbc.sql("""
				select id, estado, publicada_el from public.liquidaciones
				where jardin_id = ? and periodo = ? for update""")
				.params(school, Date.valueOf(period.atDay(1)))
				.query((rs, i) -> new Header(rs.getObject(1, UUID.class), rs.getString(2).equals("publicada"),
						argentinaDate(rs.getObject(3, OffsetDateTime.class))))
				.optional().orElseThrow(NotFoundException::new);
	}

	private static final String LINE_COLUMNS = """
			id, alumno_id, familia_id, tipo, descripcion, monto, jornada_id, adicional_id, ciclo_lectivo, numero_cuota,
			cantidad_cuotas, editada, motivo_edicion, modo, valor, base, descuento_hermanos, borrada, motivo_borrado,
			cantidad""";

	private record Row(DraftLine line, boolean deleted, String deletedReason) {
	}

	private List<Row> rows(JdbcClient jdbc, UUID liquidation) {
		return jdbc.sql("select " + LINE_COLUMNS + """
				 from public.lineas_liquidacion where liquidacion_id = ?
				order by alumno_id, case tipo when 'cuota' then 1 when 'materiales' then 2 when 'matricula' then 3
				  when 'adicional' then 4 else 5 end, creado_el, id""").param(liquidation)
				.query((rs, i) -> {
					ChargeKind kind = ChargeKind.valueOf(rs.getString(4).toUpperCase(Locale.ROOT));
					boolean bonus = kind == ChargeKind.BONIF;
					DraftLine line = new DraftLine(rs.getString(1), rs.getString(2), rs.getString(3), kind,
							rs.getString(5), rs.getLong(6), rs.getString(7), rs.getString(8),
							(Integer) rs.getObject(9), (Integer) rs.getObject(10), (Integer) rs.getObject(11),
							rs.getBoolean(12), rs.getString(13), bonus ? mode(rs.getString(14)) : null,
							bonus ? rs.getBigDecimal(15) : null, bonus ? base(rs.getString(16)) : null,
							rs.getBoolean(17), rs.getInt(20));
					return new Row(line, rs.getBoolean(18), rs.getString(19));
				}).list();
	}

	private Stored load(JdbcClient jdbc, UUID school, YearMonth period, Context ctx) {
		Header header = header(jdbc, school, period);
		List<Row> rows = rows(jdbc, header.id());
		List<DraftLine> lines = rows.stream().filter(r -> !r.deleted()).map(Row::line).toList();
		List<DeletedLine> deleted = rows.stream().filter(Row::deleted)
				.map(r -> new DeletedLine(r.line(), r.deletedReason())).toList();
		// Los alumnos sin precio no tienen líneas: el error se deriva y desaparece al cargar el precio.
		Set<String> withTrace = rows.stream().map(r -> r.line().studentId()).collect(Collectors.toSet());
		List<StudentInput> untraced = ctx.inputs().stream().filter(s -> !withTrace.contains(s.id())
				&& SettlementGenerator.isActiveIn(s, period)).toList();
		List<SettlementError> errors = SettlementGenerator.generate(period, ctx.settings(), untraced).errors();
		// Un mes publicado es lo que se publicó: los alumnos cargados después no son errores ni faltantes.
		Draft draft = new Draft(period, header.published(), lines, header.published() ? List.of() : errors, deleted);
		int missing = header.published() ? 0 : draft.missingStudents(ctx.inputs()).size();
		return new Stored(header.id(), draft, header.publishedOn(), missing);
	}

	private void insertLine(JdbcClient jdbc, UUID school, UUID liquidation, YearMonth period, DraftLine l) {
		boolean bonus = l.kind() == ChargeKind.BONIF;
		jdbc.sql("""
				insert into public.lineas_liquidacion (id, jardin_id, liquidacion_id, alumno_id, familia_id, tipo,
				  descripcion, monto, jornada_id, adicional_id, mes_consumo, ciclo_lectivo, numero_cuota,
				  cantidad_cuotas, modo, valor, base, editada, motivo_edicion, descuento_hermanos, cantidad)
				values (cast(:id as uuid), :school, :liquidation, cast(:student as uuid), cast(:family as uuid), :type,
				  :label, :amount, cast(:schedule as uuid), cast(:addon as uuid), cast(:consumption as date),
				  cast(:year as smallint), cast(:installment as smallint), cast(:installments as smallint),
				  cast(:mode as text), cast(:value as numeric), cast(:base as text), :edited, :reason, :sibling, :quantity)""")
				.param("id", l.id()).param("school", school).param("liquidation", liquidation)
				.param("student", l.studentId()).param("family", l.familyId())
				.param("type", l.kind().name().toLowerCase(Locale.ROOT)).param("label", l.label())
				.param("amount", l.amount()).param("schedule", l.scheduleOptionId()).param("addon", l.addonId())
				.param("consumption", l.kind() == ChargeKind.ADICIONAL ? Date.valueOf(period.minusMonths(1).atDay(1)) : null)
				.param("year", l.enrollmentYear()).param("installment", l.installment())
				.param("installments", l.installments()).param("mode", bonus ? mode(l.discountMode()) : null)
				.param("value", bonus ? l.discountValue() : null).param("base", bonus ? base(l.discountBase()) : null)
				.param("edited", l.edited()).param("reason", l.editReason()).param("sibling", l.siblingDiscount()).param("quantity", l.quantity())
				.update();
	}

	/** Guarda las diferencias entre el borrador anterior y el nuevo. */
	private void save(JdbcClient jdbc, UUID school, UUID liquidation, Draft before, Draft after) {
		Map<String, DraftLine> old = before.lines().stream().collect(Collectors.toMap(DraftLine::id, Function.identity()));
		Map<String, DeletedLine> deleted = after.deletedLines().stream()
				.collect(Collectors.toMap(d -> d.line().id(), Function.identity()));
		Set<String> keep = new HashSet<>();
		for (DraftLine line : after.lines()) {
			keep.add(line.id());
			DraftLine previous = old.get(line.id());
			if (previous == null) {
				insertLine(jdbc, school, liquidation, after.period(), line);
			}
			else if (!previous.equals(line)) {
				jdbc.sql("""
						update public.lineas_liquidacion set descripcion = ?, monto = ?, jornada_id = cast(? as uuid),
						  editada = ?, motivo_edicion = ?, cantidad = ? where id = cast(? as uuid) and jardin_id = ?""")
						.params(line.label(), line.amount(), line.scheduleOptionId(), line.edited(), line.editReason(),
								line.quantity(), line.id(), school)
						.update();
			}
		}
		for (DraftLine line : before.lines()) {
			if (keep.contains(line.id())) {
				continue;
			}
			DeletedLine mark = deleted.get(line.id());
			if (mark != null) {
				jdbc.sql("""
						update public.lineas_liquidacion set borrada = true, motivo_borrado = ?
						where id = cast(? as uuid) and jardin_id = ?""").params(mark.reason(), line.id(), school)
						.update();
			}
			else {
				jdbc.sql("delete from public.lineas_liquidacion where id = cast(? as uuid) and jardin_id = ?")
						.params(line.id(), school).update();
			}
		}
	}

	/** Aplica una operación del dominio sobre un mes en borrador y la guarda. */
	private Stored change(YearMonth period, Operation operation) {
		return transaction.executeAsAdmin((member, jdbc) -> {
			Context ctx = context(jdbc, member.schoolId(), period);
			Stored stored = load(jdbc, member.schoolId(), period, ctx);
			Draft next = operation.apply(stored.draft(), ctx);
			save(jdbc, member.schoolId(), stored.id(), stored.draft(), next);
			return load(jdbc, member.schoolId(), period, ctx);
		});
	}

	@FunctionalInterface
	private interface Operation {
		Draft apply(Draft draft, Context ctx);
	}

	// --- Lectura ---

	public List<Summary> list(int year) {
		return transaction.executeAsAdmin((member, jdbc) -> {
			Map<YearMonth, Summary> existing = new HashMap<>();
			jdbc.sql("""
					select l.periodo, l.estado, coalesce(sum(x.monto) filter (where not x.borrada), 0)
					from public.liquidaciones l left join public.lineas_liquidacion x on x.liquidacion_id = l.id
					where l.jardin_id = ? and extract(year from l.periodo) = ? group by l.id""")
					.params(member.schoolId(), year)
					.query((rs, i) -> new Summary(YearMonth.from(rs.getObject(1, LocalDate.class)),
							rs.getString(2).equals("publicada") ? "published" : "draft", rs.getLong(3)))
					.list().forEach(s -> existing.put(s.period(), s));
			List<Summary> result = new ArrayList<>();
			for (int month = 2; month <= 12; month++) {
				YearMonth period = YearMonth.of(year, month);
				result.add(existing.getOrDefault(period, new Summary(period, "not_generated", 0)));
			}
			return result;
		});
	}

	public Stored get(YearMonth period) {
		return transaction.executeAsAdmin((member, jdbc) -> load(jdbc, member.schoolId(), period,
				context(jdbc, member.schoolId(), period)));
	}

	// --- Generar ---

	/** Genera el borrador del mes. Si ya existe, la base responde con una clave duplicada. */
	public Stored generate(YearMonth period) {
		return transaction.executeAsAdmin((member, jdbc) -> {
			UUID school = member.schoolId();
			Context ctx = context(jdbc, school, period);
			UUID id = jdbc.sql("""
					insert into public.liquidaciones (jardin_id, periodo) values (?, ?) returning id""")
					.params(school, Date.valueOf(period.atDay(1))).query(UUID.class).single();
			Draft draft = Draft.of(period, SettlementGenerator.generate(period, ctx.settings(), ctx.inputs()), ids());
			Draft withDiscounts = draft.addSiblingDiscounts(
					ctx.students().stream().map(s -> new SiblingInput(s.input(), s.birthDate())).toList(), ctx.steps(),
					ids());
			save(jdbc, school, id, new Draft(period, false, List.of(), List.of(), List.of()), withDiscounts);
			return load(jdbc, school, period, ctx);
		});
	}

	// --- Editar el borrador ---

	public Stored editLine(YearMonth period, UUID lineId, long amount, String reason) {
		return change(period, (d, ctx) -> d.editLine(lineId.toString(), amount, reason));
	}

	public Stored deleteLine(YearMonth period, UUID lineId, String reason) {
		return change(period, (d, ctx) -> d.deleteLine(lineId.toString(), reason));
	}

	public Stored changeSchedule(YearMonth period, UUID studentId, UUID scheduleOptionId, String reason) {
		return change(period, (d, ctx) -> {
			Student student = ctx.student(studentId.toString());
			return d.changeSchedule(student.input(), student.roomGroup(), scheduleOptionId.toString(), reason,
					ctx.settings());
		});
	}

	public Stored setAddon(YearMonth period, UUID studentId, UUID addonId, boolean enabled, int quantity) {
		return change(period, (d, ctx) -> {
			Student student = ctx.student(studentId.toString());
			String key = addonId.toString();
			if (!ctx.addonNames().containsKey(key)) {
				throw new NotFoundException();
			}
			if (enabled && !ctx.activeAddons().contains(key)) {
				throw new SettlementRuleException("addon_inactive", "El adicional está inactivo");
			}
			AddonSetting addon = new AddonSetting(key, ctx.addonNames().get(key), ctx.addonPrices().get(key));
			return d.setAddon(student.input().id(), student.input().familyId(), addon, enabled, quantity, ids());
		});
	}

	public Stored addMissingStudents(YearMonth period) {
		return change(period, (d, ctx) -> {
			Draft next = d.addMissingStudents(ctx.settings(), ctx.inputs(), ids());
			return next.addSiblingDiscounts(
					ctx.students().stream().map(s -> new SiblingInput(s.input(), s.birthDate())).toList(), ctx.steps(),
					ids());
		});
	}

	public Stored addDiscount(YearMonth period, UUID studentId, DiscountMode mode, BigDecimal value,
			DiscountBase base, String reason) {
		return change(period, (d, ctx) -> {
			StudentInput student = ctx.student(studentId.toString()).input();
			return d.addDiscount(student.id(), student.familyId(), mode.domain(), value, base.domain(), reason, ids());
		});
	}

	// --- Publicar ---

	public Stored publish(YearMonth period) {
		return transaction.executeAsAdmin((member, jdbc) -> {
			Context ctx = context(jdbc, member.schoolId(), period);
			Stored stored = load(jdbc, member.schoolId(), period, ctx);
			stored.draft().publish();
			jdbc.sql("""
					update public.liquidaciones set estado = 'publicada', publicada_el = now(), publicada_por = ?
					where id = ? and jardin_id = ?""").params(member.userId(), stored.id(), member.schoolId()).update();
			return load(jdbc, member.schoolId(), period, ctx);
		});
	}

	// --- Ajuste por inflación ---

	public List<PriceAdjustmentRow> previewAdjustment(Set<UUID> optionIds, BigDecimal pct) {
		return transaction.executeAsAdmin((member, jdbc) -> {
			UUID school = member.schoolId();
			int year = latestYear(jdbc, school);
			Context ctx = context(jdbc, school, YearMonth.now(ZONE), year);
			return Adjustment.preview(ctx.settings(), strings(optionIds), pct);
		});
	}

	/** Actualiza los precios y las líneas de los borradores. Devuelve la cantidad de borradores recalculados. */
	public int applyAdjustment(Set<UUID> optionIds, BigDecimal pct) {
		return transaction.executeAsAdmin((member, jdbc) -> {
			UUID school = member.schoolId();
			Set<String> ids = strings(optionIds);
			Adjustment.validatePct(pct);
			List<YearMonth> drafts = jdbc.sql("""
					select periodo from public.liquidaciones where jardin_id = ? and estado = 'borrador' order by periodo""")
					.param(school).query((rs, i) -> YearMonth.from(rs.getObject(1, LocalDate.class))).list();
			Set<Integer> years = new TreeSet<>();
			years.add(latestYear(jdbc, school));
			int recalculated = 0;
			for (YearMonth period : drafts) {
				Context ctx = context(jdbc, school, period);
				Adjustment.preview(ctx.settings(), ids, pct); // valida que haya jornadas elegidas
				years.add(ctx.settings().enrollmentSchoolYear());
				SettlementSettings adjusted = Adjustment.apply(ctx.settings(), ids, pct);
				Stored stored = load(jdbc, school, period, ctx);
				Draft next = Adjustment.adjustDraft(stored.draft(), adjusted, ids, ctx.byId());
				save(jdbc, school, stored.id(), stored.draft(), next);
				recalculated++;
			}
			Context prices = context(jdbc, school, YearMonth.now(ZONE), latestYear(jdbc, school));
			Adjustment.preview(prices.settings(), ids, pct);
			for (UUID option : optionIds) {
				ScheduleOption current = prices.settings().option(option.toString());
				if (current != null) {
					jdbc.sql("update public.jornadas set cuota_mensual = ? where jardin_id = ? and id = ?")
							.params(Fees.adjustAmount(current.monthlyFee(), pct), school, option).update();
				}
				for (int year : years) {
					jdbc.sql("""
							update public.matriculas set monto = ?
							where jardin_id = ? and jornada_id = ? and ciclo_lectivo = ?""")
							.params(Fees.adjustAmount(matriculaFee(jdbc, school, option, year), pct), school, option, year)
							.update();
				}
			}
			return recalculated;
		});
	}

	private long matriculaFee(JdbcClient jdbc, UUID school, UUID option, int year) {
		return jdbc.sql("""
				select monto from public.matriculas where jardin_id = ? and jornada_id = ? and ciclo_lectivo = ?""")
				.params(school, option, year).query(Long.class).optional().orElse(0L);
	}

	private int latestYear(JdbcClient jdbc, UUID school) {
		return jdbc.sql("""
				select max(ciclo_lectivo) from (select ciclo_lectivo from public.matriculas where jardin_id = :s
				  union select ciclo_lectivo from public.meses_matricula where jardin_id = :s) c""")
				.param("s", school).query(Integer.class).optional().orElse(YearMonth.now(ZONE).getYear() + 1);
	}

	private static Set<String> strings(Set<UUID> ids) {
		return ids.stream().map(UUID::toString).collect(Collectors.toSet());
	}

	// --- Matrícula ---

	public PendingEnrollment pendingEnrollment(UUID studentId, int schoolYear) {
		return transaction.executeAsAdmin((member, jdbc) -> {
			UUID school = member.schoolId();
			UUID option = jdbc.sql("select jornada_id from public.alumnos where jardin_id = ? and id = ?")
					.params(school, studentId).query(UUID.class).optional().orElseThrow(NotFoundException::new);
			boolean paidInFull = jdbc.sql("""
					select exists (select 1 from public.matriculas_pagadas
					  where jardin_id = ? and alumno_id = ? and ciclo_lectivo = ?)""")
					.params(school, studentId, schoolYear).query(Boolean.class).single();
			if (paidInFull) {
				return new PendingEnrollment(schoolYear, 0);
			}
			long fee = matriculaFee(jdbc, school, option, schoolYear);
			long billed = jdbc.sql("""
					select coalesce(sum(x.monto), 0) from public.lineas_liquidacion x
					join public.liquidaciones l on l.id = x.liquidacion_id
					where x.jardin_id = ? and x.alumno_id = ? and x.tipo = 'matricula' and x.ciclo_lectivo = ?
					  and l.estado = 'publicada' and not x.borrada""")
					.params(school, studentId, schoolYear).query(Long.class).single();
			return new PendingEnrollment(schoolYear, Math.max(0, fee - billed));
		});
	}

	/** Registra la matrícula pagada en un solo pago y quita sus cuotas de los borradores. */
	public void registerEnrollmentPaid(UUID studentId, int schoolYear, LocalDate paidOn) {
		transaction.executeAsAdmin((member, jdbc) -> {
			UUID school = member.schoolId();
			jdbc.sql("select id from public.alumnos where jardin_id = ? and id = ?").params(school, studentId)
					.query(UUID.class).optional().orElseThrow(NotFoundException::new);
			jdbc.sql("""
					insert into public.matriculas_pagadas (jardin_id, alumno_id, ciclo_lectivo, pagada_el, registrada_por)
					values (?, ?, ?, ?, ?)""").params(school, studentId, schoolYear, paidOn, member.userId()).update();
			List<YearMonth> drafts = jdbc.sql("""
					select periodo from public.liquidaciones where jardin_id = ? and estado = 'borrador'""")
					.param(school).query((rs, i) -> YearMonth.from(rs.getObject(1, LocalDate.class))).list();
			for (YearMonth period : drafts) {
				Context ctx = context(jdbc, school, period);
				Stored stored = load(jdbc, school, period, ctx);
				save(jdbc, school, stored.id(), stored.draft(),
						stored.draft().withoutEnrollment(studentId.toString(), schoolYear));
			}
			return null;
		});
	}

	// --- Cambios en la matrícula de un ciclo ---

	/**
	 * Rechaza quitar un mes del ciclo que ya tiene una cuota publicada: ese monto ya se cobró.
	 */
	void assertPublishedInstallmentsStay(JdbcClient jdbc, UUID school, int year, List<LocalDate> months) {
		List<LocalDate> published = jdbc.sql("""
				select distinct l.periodo from public.lineas_liquidacion x
				join public.liquidaciones l on l.id = x.liquidacion_id
				where x.jardin_id = ? and x.tipo = 'matricula' and x.ciclo_lectivo = ? and l.estado = 'publicada'
				  and not x.borrada""").params(school, year)
				.query((rs, i) -> rs.getObject(1, LocalDate.class)).list();
		if (published.stream().anyMatch(month -> !months.contains(month))) {
			throw new SettlementRuleException("published_enrollment_month",
					"No se puede quitar un mes de matrícula que ya está publicado");
		}
	}

	/** Recalcula las cuotas de matrícula de todos los borradores después de cambiar los meses o el valor. */
	void resyncEnrollment(JdbcClient jdbc, UUID school, int year) {
		List<YearMonth> drafts = jdbc.sql("""
				select periodo from public.liquidaciones where jardin_id = ? and estado = 'borrador' order by periodo""")
				.param(school).query((rs, i) -> YearMonth.from(rs.getObject(1, LocalDate.class))).list();
		for (YearMonth period : drafts) {
			Context ctx = context(jdbc, school, period, year);
			Stored stored = load(jdbc, school, period, ctx);
			save(jdbc, school, stored.id(), stored.draft(),
					stored.draft().syncEnrollment(ctx.settings(), ctx.inputs(), ids()));
		}
	}

	// --- Descuento por hermanos ---

	public List<SiblingStep> siblingSteps() {
		return transaction.executeAsAdmin((member, jdbc) -> siblingSteps(jdbc, member.schoolId()));
	}

	static List<SiblingStep> siblingSteps(JdbcClient jdbc, UUID school) {
		return jdbc.sql("""
				select desde_hijo, modo, valor, base from public.descuentos_hermanos
				where jardin_id = ? order by desde_hijo""").param(school)
				.query((rs, i) -> new SiblingStep(rs.getInt(1), rs.getString(2).equals("pct") ? DiscountMode.PCT
						: DiscountMode.FIJO, rs.getBigDecimal(3),
						rs.getString(4).equals("cuota") ? DiscountBase.CUOTA : DiscountBase.TOTAL))
				.list();
	}

	public void saveSiblingSteps(List<SiblingStep> steps) {
		transaction.executeAsAdmin((member, jdbc) -> {
			jdbc.sql("delete from public.descuentos_hermanos where jardin_id = ?").param(member.schoolId()).update();
			for (SiblingStep step : steps) {
				jdbc.sql("""
						insert into public.descuentos_hermanos (jardin_id, desde_hijo, modo, valor, base)
						values (?, ?, ?, ?, ?)""")
						.params(member.schoolId(), step.fromChild(), step.mode().json(), step.value(),
								step.base().json())
						.update();
			}
			return null;
		});
	}
}
