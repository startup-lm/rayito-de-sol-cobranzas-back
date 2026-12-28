package ar.com.rayitodesol.cobranzas.persistence;

import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Configuración del jardín. Los montos son en pesos. */
@Repository
public class SettingsRepository {

	public enum RoomGroup {
		MATERNAL("maternal"), ROOMS_2_TO_4("salas_2_a_4");

		private final String column;

		RoomGroup(String column) {
			this.column = column;
		}

		@JsonValue
		public String json() {
			return this == MATERNAL ? "maternal" : "rooms_2_to_4";
		}

		static RoomGroup of(String column) {
			return column.equals(MATERNAL.column) ? MATERNAL : ROOMS_2_TO_4;
		}
	}

	public record Room(UUID id, @NotBlank String name, @NotNull RoomGroup roomGroup) {
	}

	/** {@code hasShift} dice si la jornada lleva turno; no se deduce del nombre, que se puede editar. */
	public record ScheduleOption(UUID id, @NotNull RoomGroup roomGroup, @NotBlank String name, @NotBlank String hours,
			@NotNull @PositiveOrZero Long monthlyFee, Boolean hasShift) {

		public ScheduleOption {
			hasShift = hasShift == null || hasShift;
		}
	}

	public record Addon(UUID id, @NotBlank String name, @NotNull @PositiveOrZero Long monthlyPrice,
			@NotNull Boolean active) {
	}

	public record Billing(@NotNull @Min(1) @Max(31) Integer dueDay, @NotNull @PositiveOrZero BigDecimal surchargePct,
			@NotNull @PositiveOrZero Long surchargeFixed, @NotNull @PositiveOrZero Long materialsAmount) {
	}

	public record EnrollmentFee(@NotNull UUID scheduleOptionId, @NotNull @PositiveOrZero Long amount) {
	}

	/** Matrícula de un ciclo lectivo. Cada mes se indica con su primer día. */
	public record Enrollment(int schoolYear, @NotNull List<@Valid EnrollmentFee> fees,
			@NotNull List<@NotNull LocalDate> months) {
	}

	public record MaterialsMonths(UUID scheduleOptionId, List<LocalDate> months) {
	}

	public record Settings(Billing billing, List<Room> rooms, List<ScheduleOption> scheduleOptions, List<Addon> addons,
			List<Enrollment> enrollments, List<MaterialsMonths> materials, List<SiblingStep> siblingsDiscount) {
	}

	private final UserTransaction transaction;
	private final SettlementRepository settlements;

	public SettingsRepository(UserTransaction transaction, SettlementRepository settlements) {
		this.transaction = transaction;
		this.settlements = settlements;
	}

	public Settings get() {
		return transaction.execute((member, jdbc) -> {
			UUID school = member.schoolId();
			Billing billing = jdbc.sql("""
					select dia_vencimiento, recargo_porcentaje, recargo_fijo, monto_materiales
					from public.configuracion_jardin where jardin_id = ?""")
					.param(school)
					.query((rs, i) -> new Billing(rs.getInt(1), rs.getBigDecimal(2), rs.getLong(3), rs.getLong(4)))
					.optional().orElse(null);
			List<Room> rooms = jdbc.sql(
					"select id, nombre, grupo_sala from public.salas where jardin_id = ? order by nombre")
					.param(school)
					.query((rs, i) -> new Room(rs.getObject(1, UUID.class), rs.getString(2), RoomGroup.of(rs.getString(3))))
					.list();
			List<ScheduleOption> options = jdbc.sql("""
					select id, grupo_sala, nombre, horario, cuota_mensual, lleva_turno
					from public.jornadas where jardin_id = ? order by grupo_sala, cuota_mensual, nombre""")
					.param(school)
					.query((rs, i) -> new ScheduleOption(rs.getObject(1, UUID.class), RoomGroup.of(rs.getString(2)),
							rs.getString(3), rs.getString(4), rs.getLong(5), rs.getBoolean(6)))
					.list();
			List<Addon> addons = jdbc.sql(
					"select id, nombre, precio_mensual, activo from public.adicionales where jardin_id = ? order by nombre")
					.param(school)
					.query((rs, i) -> new Addon(rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3), rs.getBoolean(4)))
					.list();
			return new Settings(billing, rooms, options, addons, enrollments(jdbc, school),
					options.stream()
							.map(o -> new MaterialsMonths(o.id(), materialsMonths(jdbc, school, o.id())))
							.toList(),
					SettlementRepository.siblingSteps(jdbc, school));
		});
	}

	private List<Enrollment> enrollments(JdbcClient jdbc, UUID school) {
		return jdbc.sql("""
				select ciclo_lectivo from public.matriculas where jardin_id = :school
				union select ciclo_lectivo from public.meses_matricula where jardin_id = :school
				order by 1""")
				.param("school", school).query(Integer.class).list().stream()
				.map(year -> new Enrollment(year,
						jdbc.sql("""
								select jornada_id, monto from public.matriculas
								where jardin_id = ? and ciclo_lectivo = ? order by jornada_id""")
								.params(school, year)
								.query((rs, i) -> new EnrollmentFee(rs.getObject(1, UUID.class), rs.getLong(2)))
								.list(),
						jdbc.sql("""
								select mes from public.meses_matricula
								where jardin_id = ? and ciclo_lectivo = ? order by mes""")
								.params(school, year).query((rs, i) -> rs.getObject(1, LocalDate.class)).list()))
				.toList();
	}

	private List<LocalDate> materialsMonths(JdbcClient jdbc, UUID school, UUID option) {
		return jdbc.sql("select mes from public.meses_materiales where jardin_id = ? and jornada_id = ? order by mes")
				.params(school, option).query((rs, i) -> rs.getObject(1, LocalDate.class)).list();
	}

	public void saveBilling(Billing billing) {
		transaction.executeAsAdmin((member, jdbc) -> jdbc.sql("""
				insert into public.configuracion_jardin
				  (jardin_id, dia_vencimiento, recargo_porcentaje, recargo_fijo, monto_materiales)
				values (?, ?, ?, ?, ?)
				on conflict (jardin_id) do update set dia_vencimiento = excluded.dia_vencimiento,
				  recargo_porcentaje = excluded.recargo_porcentaje, recargo_fijo = excluded.recargo_fijo,
				  monto_materiales = excluded.monto_materiales""")
				.params(member.schoolId(), billing.dueDay(), billing.surchargePct(), billing.surchargeFixed(),
						billing.materialsAmount())
				.update());
	}

	public UUID createRoom(Room room) {
		return transaction.executeAsAdmin((member, jdbc) -> jdbc
				.sql("insert into public.salas (jardin_id, nombre, grupo_sala) values (?, ?, ?) returning id")
				.params(member.schoolId(), room.name(), room.roomGroup().column)
				.query(UUID.class).single());
	}

	public void updateRoom(UUID id, Room room) {
		transaction.executeAsAdmin((member, jdbc) -> found(jdbc
				.sql("update public.salas set nombre = ?, grupo_sala = ? where jardin_id = ? and id = ?")
				.params(room.name(), room.roomGroup().column, member.schoolId(), id)
				.update()));
	}

	public UUID createScheduleOption(ScheduleOption option) {
		return transaction.executeAsAdmin((member, jdbc) -> jdbc.sql("""
				insert into public.jornadas (jardin_id, grupo_sala, nombre, horario, cuota_mensual, lleva_turno)
				values (?, ?, ?, ?, ?, ?) returning id""")
				.params(member.schoolId(), option.roomGroup().column, option.name(), option.hours(), option.monthlyFee(),
						option.hasShift())
				.query(UUID.class).single());
	}

	public void updateScheduleOption(UUID id, ScheduleOption option) {
		transaction.executeAsAdmin((member, jdbc) -> found(jdbc.sql("""
				update public.jornadas set grupo_sala = ?, nombre = ?, horario = ?, cuota_mensual = ?, lleva_turno = ?
				where jardin_id = ? and id = ?""")
				.params(option.roomGroup().column, option.name(), option.hours(), option.monthlyFee(),
						option.hasShift(), member.schoolId(), id)
				.update()));
	}

	public UUID createAddon(Addon addon) {
		return transaction.executeAsAdmin((member, jdbc) -> jdbc
				.sql("insert into public.adicionales (jardin_id, nombre, precio_mensual, activo) values (?, ?, ?, ?) returning id")
				.params(member.schoolId(), addon.name(), addon.monthlyPrice(), addon.active())
				.query(UUID.class).single());
	}

	public void updateAddon(UUID id, Addon addon) {
		transaction.executeAsAdmin((member, jdbc) -> found(jdbc
				.sql("update public.adicionales set nombre = ?, precio_mensual = ?, activo = ? where jardin_id = ? and id = ?")
				.params(addon.name(), addon.monthlyPrice(), addon.active(), member.schoolId(), id)
				.update()));
	}

	/** Borra una sala, jornada o adicional. La base lo rechaza si está en uso. */
	public void delete(Catalog catalog, UUID id) {
		transaction.executeAsAdmin((member, jdbc) -> found(jdbc
				.sql("delete from public." + catalog.table + " where jardin_id = ? and id = ?")
				.params(member.schoolId(), id)
				.update()));
	}

	public enum Catalog {
		ROOM("salas"), SCHEDULE_OPTION("jornadas"), ADDON("adicionales");

		private final String table;

		Catalog(String table) {
			this.table = table;
		}
	}

	/** Reemplaza montos y meses de la matrícula de un ciclo, tocando solo lo que cambia. */
	public void saveEnrollment(int schoolYear, Enrollment enrollment) {
		transaction.executeAsAdmin((member, jdbc) -> {
			UUID school = member.schoolId();
			settlements.assertPublishedInstallmentsStay(jdbc, school, schoolYear, enrollment.months());
			List<UUID> options = enrollment.fees().stream().map(EnrollmentFee::scheduleOptionId).toList();
			jdbc.sql("select jornada_id from public.matriculas where jardin_id = ? and ciclo_lectivo = ?")
					.params(school, schoolYear).query(UUID.class).list().stream()
					.filter(id -> !options.contains(id))
					.forEach(id -> jdbc.sql(
							"delete from public.matriculas where jardin_id = ? and ciclo_lectivo = ? and jornada_id = ?")
							.params(school, schoolYear, id).update());
			for (EnrollmentFee fee : enrollment.fees()) {
				jdbc.sql("""
						insert into public.matriculas (jardin_id, ciclo_lectivo, jornada_id, monto) values (?, ?, ?, ?)
						on conflict (jardin_id, ciclo_lectivo, jornada_id) do update set monto = excluded.monto""")
						.params(school, schoolYear, fee.scheduleOptionId(), fee.amount()).update();
			}
			jdbc.sql("select mes from public.meses_matricula where jardin_id = ? and ciclo_lectivo = ?")
					.params(school, schoolYear).query((rs, i) -> rs.getObject(1, LocalDate.class)).list().stream()
					.filter(month -> !enrollment.months().contains(month))
					.forEach(month -> jdbc.sql(
							"delete from public.meses_matricula where jardin_id = ? and ciclo_lectivo = ? and mes = ?")
							.params(school, schoolYear, Date.valueOf(month)).update());
			for (LocalDate month : enrollment.months()) {
				jdbc.sql("""
						insert into public.meses_matricula (jardin_id, ciclo_lectivo, mes) values (?, ?, ?)
						on conflict do nothing""")
						.params(school, schoolYear, Date.valueOf(month)).update();
			}
			settlements.resyncEnrollment(jdbc, school, schoolYear);
			return null;
		});
	}

	public void saveMaterialsMonths(UUID option, List<LocalDate> months) {
		transaction.executeAsAdmin((member, jdbc) -> {
			UUID school = member.schoolId();
			materialsMonths(jdbc, school, option).stream()
					.filter(month -> !months.contains(month))
					.forEach(month -> jdbc.sql(
							"delete from public.meses_materiales where jardin_id = ? and jornada_id = ? and mes = ?")
							.params(school, option, Date.valueOf(month)).update());
			months.forEach(month -> jdbc.sql("""
					insert into public.meses_materiales (jardin_id, jornada_id, mes) values (?, ?, ?)
					on conflict do nothing""")
					.params(school, option, Date.valueOf(month)).update());
			return null;
		});
	}

	static Void found(int rows) {
		if (rows == 0) {
			throw new NotFoundException();
		}
		return null;
	}
}
