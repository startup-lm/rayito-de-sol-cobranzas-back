package ar.com.rayitodesol.cobranzas.persistence;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static ar.com.rayitodesol.cobranzas.persistence.SettingsRepository.found;

/** Familias, alumnos y perfiles de facturación. Las familias y los alumnos no se borran. */
@Repository
public class FamilyRepository {

	public enum Shift { MORNING, AFTERNOON }

	public enum DocumentType { CUIT, DNI }

	public record FamilyData(@NotBlank String name, String familyNumber, String phone,
			@NotNull @Size(max = 2) List<@NotBlank @Email String> emails) {
	}

	/** Del menor solo se guardan nombre, sala y lo que define su cuota. */
	public record StudentData(@NotBlank String name, @NotNull UUID roomId, @NotNull UUID scheduleOptionId,
			@NotNull Shift shift, @NotNull LocalDate enrolledFrom, LocalDate withdrawnFrom,
			@NotNull List<@NotNull UUID> addonIds) {
	}

	public record BillingProfileData(@NotNull DocumentType documentType, @NotBlank String documentNumber,
			@NotBlank String legalName, @NotBlank String vatCondition, Boolean isDefault) {

		public BillingProfileData {
			isDefault = Boolean.TRUE.equals(isDefault);
		}
	}

	public record Student(UUID id, String name, UUID roomId, UUID scheduleOptionId, Shift shift,
			LocalDate enrolledFrom, LocalDate withdrawnFrom, List<UUID> addonIds) {
	}

	public record BillingProfile(UUID id, DocumentType documentType, String documentNumber, String legalName,
			String vatCondition, boolean isDefault) {
	}

	public record Family(UUID id, String name, String familyNumber, String phone, List<String> emails,
			List<Student> students, List<BillingProfile> billingProfiles) {
	}

	private final UserTransaction transaction;

	public FamilyRepository(UserTransaction transaction) {
		this.transaction = transaction;
	}

	/** La administración ve todas; una familia, solo la suya. */
	public List<Family> list() {
		return transaction.execute((member, jdbc) -> find(jdbc, member.schoolId(), null));
	}

	public Family get(UUID id) {
		return transaction.execute((member, jdbc) -> find(jdbc, member.schoolId(), id).stream()
				.findFirst().orElseThrow(NotFoundException::new));
	}

	private List<Family> find(JdbcClient jdbc, UUID school, UUID only) {
		record Header(UUID id, String name, String number, String phone) {
		}
		String filter = only == null ? "" : " and id = :id";
		var query = jdbc.sql("select id, nombre, numero_familia, telefono from public.familias where jardin_id = :school"
				+ filter + " order by nombre, id").param("school", school);
		if (only != null) {
			query = query.param("id", only);
		}
		return query
				.query((rs, i) -> new Header(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)))
				.list().stream()
				.map(f -> new Family(f.id(), f.name(), f.number(), f.phone(), emails(jdbc, f.id()),
						students(jdbc, f.id()), profiles(jdbc, f.id())))
				.toList();
	}

	private List<String> emails(JdbcClient jdbc, UUID family) {
		return jdbc.sql("select correo from public.correos_familia where familia_id = ? order by lower(correo)")
				.param(family).query(String.class).list();
	}

	private List<Student> students(JdbcClient jdbc, UUID family) {
		return jdbc.sql("""
				select id, nombre, sala_id, jornada_id, turno, fecha_alta, fecha_baja
				from public.alumnos where familia_id = ? order by nombre, id""")
				.param(family)
				.query((rs, i) -> new Student(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
						rs.getObject(4, UUID.class), rs.getString(5).equals("manana") ? Shift.MORNING : Shift.AFTERNOON,
						rs.getObject(6, LocalDate.class), rs.getObject(7, LocalDate.class), List.of()))
				.list().stream()
				.map(s -> new Student(s.id(), s.name(), s.roomId(), s.scheduleOptionId(), s.shift(), s.enrolledFrom(),
						s.withdrawnFrom(), addons(jdbc, s.id())))
				.toList();
	}

	private List<UUID> addons(JdbcClient jdbc, UUID student) {
		return jdbc.sql("select adicional_id from public.alumnos_adicionales where alumno_id = ? order by adicional_id")
				.param(student).query(UUID.class).list();
	}

	private List<BillingProfile> profiles(JdbcClient jdbc, UUID family) {
		return jdbc.sql("""
				select id, tipo_documento, numero_documento, razon_social, condicion_iva, es_predeterminado
				from public.perfiles_facturacion where familia_id = ? order by creado_el, id""")
				.param(family)
				.query((rs, i) -> new BillingProfile(rs.getObject(1, UUID.class),
						DocumentType.valueOf(rs.getString(2).toUpperCase(Locale.ROOT)), rs.getString(3), rs.getString(4),
						rs.getString(5), rs.getBoolean(6)))
				.list();
	}

	public UUID create(FamilyData data) {
		return transaction.executeAsAdmin((member, jdbc) -> {
			UUID id = jdbc.sql("""
					insert into public.familias (jardin_id, nombre, numero_familia, telefono)
					values (?, ?, ?, ?) returning id""")
					.params(member.schoolId(), data.name(), data.familyNumber(), data.phone())
					.query(UUID.class).single();
			saveEmails(jdbc, member.schoolId(), id, data.emails());
			return id;
		});
	}

	public void update(UUID id, FamilyData data) {
		transaction.executeAsAdmin((member, jdbc) -> {
			found(jdbc.sql("""
					update public.familias set nombre = ?, numero_familia = ?, telefono = ?
					where jardin_id = ? and id = ?""")
					.params(data.name(), data.familyNumber(), data.phone(), member.schoolId(), id).update());
			saveEmails(jdbc, member.schoolId(), id, data.emails());
			return null;
		});
	}

	private void saveEmails(JdbcClient jdbc, UUID school, UUID family, List<String> emails) {
		List<String> current = emails(jdbc, family);
		current.stream().filter(e -> !emails.contains(e)).forEach(e -> jdbc
				.sql("delete from public.correos_familia where familia_id = ? and correo = ?")
				.params(family, e).update());
		emails.stream().filter(e -> !current.contains(e)).forEach(e -> jdbc
				.sql("insert into public.correos_familia (jardin_id, familia_id, correo) values (?, ?, ?)")
				.params(school, family, e).update());
	}

	public UUID createStudent(UUID family, StudentData data) {
		return transaction.executeAsAdmin((member, jdbc) -> {
			// grupo_sala sale de la sala; la base rechaza una jornada de otro grupo.
			UUID id = jdbc.sql("""
					insert into public.alumnos (jardin_id, familia_id, nombre, sala_id, grupo_sala, jornada_id,
					  turno, fecha_alta, fecha_baja)
					values (:school, :family, :name, :room,
					  (select grupo_sala from public.salas where jardin_id = :school and id = :room),
					  :option, :shift, :from, :to)
					returning id""")
					.param("school", member.schoolId()).param("family", family).param("name", data.name())
					.param("room", data.roomId()).param("option", data.scheduleOptionId())
					.param("shift", column(data.shift())).param("from", Date.valueOf(data.enrolledFrom()))
					.param("to", date(data.withdrawnFrom()))
					.query(UUID.class).single();
			saveAddons(jdbc, member.schoolId(), id, data.addonIds());
			return id;
		});
	}

	public void updateStudent(UUID id, StudentData data) {
		transaction.executeAsAdmin((member, jdbc) -> {
			found(jdbc.sql("""
					update public.alumnos set nombre = :name, sala_id = :room,
					  grupo_sala = (select grupo_sala from public.salas where jardin_id = :school and id = :room),
					  jornada_id = :option, turno = :shift, fecha_alta = :from, fecha_baja = :to
					where jardin_id = :school and id = :id""")
					.param("school", member.schoolId()).param("id", id).param("name", data.name())
					.param("room", data.roomId()).param("option", data.scheduleOptionId())
					.param("shift", column(data.shift())).param("from", Date.valueOf(data.enrolledFrom()))
					.param("to", date(data.withdrawnFrom()))
					.update());
			saveAddons(jdbc, member.schoolId(), id, data.addonIds());
			return null;
		});
	}

	private void saveAddons(JdbcClient jdbc, UUID school, UUID student, List<UUID> addons) {
		List<UUID> current = addons(jdbc, student);
		current.stream().filter(a -> !addons.contains(a)).forEach(a -> jdbc
				.sql("delete from public.alumnos_adicionales where alumno_id = ? and adicional_id = ?")
				.params(student, a).update());
		addons.stream().distinct().filter(a -> !current.contains(a)).forEach(a -> jdbc
				.sql("insert into public.alumnos_adicionales (jardin_id, alumno_id, adicional_id) values (?, ?, ?)")
				.params(school, student, a).update());
	}

	public UUID createBillingProfile(UUID family, BillingProfileData data) {
		return transaction.executeAsAdmin((member, jdbc) -> {
			clearDefault(jdbc, family, data);
			return jdbc.sql("""
					insert into public.perfiles_facturacion (jardin_id, familia_id, tipo_documento, numero_documento,
					  razon_social, condicion_iva, es_predeterminado)
					values (?, ?, ?, ?, ?, ?, ?) returning id""")
					.params(member.schoolId(), family, column(data.documentType()), data.documentNumber(),
							data.legalName(), data.vatCondition(), data.isDefault())
					.query(UUID.class).single();
		});
	}

	public void updateBillingProfile(UUID family, UUID id, BillingProfileData data) {
		transaction.executeAsAdmin((member, jdbc) -> {
			clearDefault(jdbc, family, data);
			return found(jdbc.sql("""
					update public.perfiles_facturacion set tipo_documento = ?, numero_documento = ?, razon_social = ?,
					  condicion_iva = ?, es_predeterminado = ?
					where jardin_id = ? and familia_id = ? and id = ?""")
					.params(column(data.documentType()), data.documentNumber(), data.legalName(), data.vatCondition(),
							data.isDefault(), member.schoolId(), family, id)
					.update());
		});
	}

	public void deleteBillingProfile(UUID family, UUID id) {
		transaction.executeAsAdmin((member, jdbc) -> found(jdbc
				.sql("delete from public.perfiles_facturacion where jardin_id = ? and familia_id = ? and id = ?")
				.params(member.schoolId(), family, id).update()));
	}

	private void clearDefault(JdbcClient jdbc, UUID family, BillingProfileData data) {
		if (data.isDefault()) {
			jdbc.sql("update public.perfiles_facturacion set es_predeterminado = false "
					+ "where familia_id = ? and es_predeterminado").param(family).update();
		}
	}

	private static String column(Shift shift) {
		return shift == Shift.MORNING ? "manana" : "tarde";
	}

	private static String column(DocumentType type) {
		return type.name().toLowerCase(Locale.ROOT);
	}

	private static Date date(LocalDate date) {
		return date == null ? null : Date.valueOf(date);
	}
}
