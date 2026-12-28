package ar.com.rayitodesol.cobranzas.persistence;

import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static ar.com.rayitodesol.cobranzas.persistence.SettingsRepository.found;

/** Familias, contactos, alumnos y perfiles de facturación. Las familias y los alumnos no se borran. */
@Repository
public class FamilyRepository {

	public enum Shift {
		MORNING, AFTERNOON;

		@JsonValue
		public String json() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	public enum DocumentType {
		CUIT, DNI;

		@JsonValue
		public String json() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	public record FamilyData(@NotBlank String surname, String familyNumber) {
	}

	public record ContactData(@NotBlank String firstName, @NotBlank String lastName, @NotBlank @Email String email,
			String phone) {
	}

	/** Del menor se guardan nombre, apellido, fecha de nacimiento, sala y lo que define su cuota. */
	public record StudentData(@NotBlank String firstName, @NotBlank String lastName, @NotNull LocalDate birthDate,
			@NotNull UUID roomId, @NotNull UUID scheduleOptionId, Shift shift,
			@NotNull LocalDate enrolledFrom, LocalDate withdrawnFrom) {
	}

	public record BillingProfileData(@NotNull DocumentType documentType, @NotBlank String documentNumber,
			@NotBlank String legalName, @NotBlank String vatCondition, Boolean isDefault) {

		public BillingProfileData {
			isDefault = Boolean.TRUE.equals(isDefault);
		}
	}

	public record Contact(UUID id, String firstName, String lastName, String email, String phone) {
	}

	/** Ciclo lectivo con la matrícula pagada en un solo pago. */
	public record EnrollmentPaid(int schoolYear, LocalDate paidOn) {
	}

	public record Student(UUID id, String firstName, String lastName, LocalDate birthDate, UUID roomId,
			UUID scheduleOptionId, Shift shift, LocalDate enrolledFrom, LocalDate withdrawnFrom,
			List<EnrollmentPaid> enrollmentsPaid) {
	}

	public record BillingProfile(UUID id, DocumentType documentType, String documentNumber, String legalName,
			String vatCondition, boolean isDefault) {
	}

	public record Family(UUID id, String surname, String familyNumber, List<Contact> contacts, List<Student> students,
			List<BillingProfile> billingProfiles) {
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
		record Header(UUID id, String surname, String number) {
		}
		var query = jdbc.sql("select id, apellido, numero_familia from public.familias where jardin_id = :school"
				+ (only == null ? "" : " and id = :id") + " order by apellido, id").param("school", school);
		if (only != null) {
			query = query.param("id", only);
		}
		return query
				.query((rs, i) -> new Header(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
				.list().stream()
				.map(f -> new Family(f.id(), f.surname(), f.number(), contacts(jdbc, f.id()), students(jdbc, f.id()),
						profiles(jdbc, f.id())))
				.toList();
	}

	private List<Contact> contacts(JdbcClient jdbc, UUID family) {
		return jdbc.sql("""
				select id, nombre, apellido, correo, celular from public.contactos_familia
				where familia_id = ? order by lower(correo)""")
				.param(family)
				.query((rs, i) -> new Contact(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
						rs.getString(4), rs.getString(5)))
				.list();
	}

	private List<Student> students(JdbcClient jdbc, UUID family) {
		return jdbc.sql("""
				select id, nombre, apellido, fecha_nacimiento, sala_id, jornada_id, turno, fecha_alta, fecha_baja
				from public.alumnos where familia_id = ? order by fecha_nacimiento, id""")
				.param(family)
				.query((rs, i) -> new Student(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
						rs.getObject(4, LocalDate.class), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class),
						rs.getString(7) == null ? null : rs.getString(7).equals("manana") ? Shift.MORNING : Shift.AFTERNOON,
						rs.getObject(8, LocalDate.class), rs.getObject(9, LocalDate.class), List.of()))
				.list().stream().map(student -> new Student(student.id(), student.firstName(), student.lastName(),
						student.birthDate(), student.roomId(), student.scheduleOptionId(), student.shift(),
						student.enrolledFrom(), student.withdrawnFrom(), enrollmentsPaid(jdbc, student.id())))
				.toList();
	}

	private List<EnrollmentPaid> enrollmentsPaid(JdbcClient jdbc, UUID student) {
		return jdbc.sql("""
				select ciclo_lectivo, pagada_el from public.matriculas_pagadas
				where alumno_id = ? order by ciclo_lectivo""").param(student)
				.query((rs, i) -> new EnrollmentPaid(rs.getInt(1), rs.getObject(2, LocalDate.class))).list();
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
		return transaction.executeAsAdmin((member, jdbc) -> jdbc.sql("""
				insert into public.familias (jardin_id, apellido, numero_familia) values (?, ?, ?) returning id""")
				.params(member.schoolId(), data.surname(), data.familyNumber())
				.query(UUID.class).single());
	}

	public void update(UUID id, FamilyData data) {
		transaction.executeAsAdmin((member, jdbc) -> found(jdbc.sql("""
				update public.familias set apellido = ?, numero_familia = ? where jardin_id = ? and id = ?""")
				.params(data.surname(), data.familyNumber(), member.schoolId(), id).update()));
	}

	public UUID createContact(UUID family, ContactData data) {
		return transaction.executeAsAdmin((member, jdbc) -> jdbc.sql("""
				insert into public.contactos_familia (jardin_id, familia_id, nombre, apellido, correo, celular)
				values (?, ?, ?, ?, ?, ?) returning id""")
				.params(member.schoolId(), family, data.firstName(), data.lastName(), data.email(), data.phone())
				.query(UUID.class).single());
	}

	public void updateContact(UUID family, UUID id, ContactData data) {
		transaction.executeAsAdmin((member, jdbc) -> found(jdbc.sql("""
				update public.contactos_familia set nombre = ?, apellido = ?, correo = ?, celular = ?
				where jardin_id = ? and familia_id = ? and id = ?""")
				.params(data.firstName(), data.lastName(), data.email(), data.phone(), member.schoolId(), family, id)
				.update()));
	}

	/** La base impide dejar a la familia sin contactos. */
	public void deleteContact(UUID family, UUID id) {
		transaction.executeAsAdmin((member, jdbc) -> found(jdbc
				.sql("delete from public.contactos_familia where jardin_id = ? and familia_id = ? and id = ?")
				.params(member.schoolId(), family, id).update()));
	}

	public UUID createStudent(UUID family, StudentData data) {
		return transaction.executeAsAdmin((member, jdbc) -> jdbc.sql("""
				insert into public.alumnos (jardin_id, familia_id, nombre, apellido, fecha_nacimiento, sala_id,
				  grupo_sala, jornada_id, turno, fecha_alta, fecha_baja)
				values (:school, :family, :first, :last, :birth, :room,
				  (select grupo_sala from public.salas where jardin_id = :school and id = :room),
				  :option, :shift, :from, :to)
				returning id""")
				.param("school", member.schoolId()).param("family", family).param("first", data.firstName())
				.param("last", data.lastName()).param("birth", Date.valueOf(data.birthDate()))
				.param("room", data.roomId()).param("option", data.scheduleOptionId())
				.param("shift", column(data.shift())).param("from", Date.valueOf(data.enrolledFrom()))
				.param("to", date(data.withdrawnFrom()))
				.query(UUID.class).single());
	}

	public void updateStudent(UUID id, StudentData data) {
		transaction.executeAsAdmin((member, jdbc) -> found(jdbc.sql("""
				update public.alumnos set nombre = :first, apellido = :last, fecha_nacimiento = :birth,
				  sala_id = :room,
				  grupo_sala = (select grupo_sala from public.salas where jardin_id = :school and id = :room),
				  jornada_id = :option, turno = :shift, fecha_alta = :from, fecha_baja = :to
				where jardin_id = :school and id = :id""")
				.param("school", member.schoolId()).param("id", id).param("first", data.firstName())
				.param("last", data.lastName()).param("birth", Date.valueOf(data.birthDate()))
				.param("room", data.roomId()).param("option", data.scheduleOptionId())
				.param("shift", column(data.shift())).param("from", Date.valueOf(data.enrolledFrom()))
				.param("to", date(data.withdrawnFrom()))
				.update()));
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
		return shift == null ? null : shift == Shift.MORNING ? "manana" : "tarde";
	}

	private static String column(DocumentType type) {
		return type.name().toLowerCase(Locale.ROOT);
	}

	private static Date date(LocalDate date) {
		return date == null ? null : Date.valueOf(date);
	}
}
