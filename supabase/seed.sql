-- Datos INVENTADOS para pruebas. No son precios ni personas reales.
-- Se puede correr más de una vez.

insert into public.jardines (id, nombre)
values ('00000000-0000-0000-0000-000000000001', 'Jardín de Prueba')
on conflict do nothing;

insert into public.configuracion_jardin (jardin_id, dia_vencimiento, recargo_porcentaje, recargo_fijo, monto_materiales)
values ('00000000-0000-0000-0000-000000000001', 10, 5, 0, 1000)
on conflict do nothing;

insert into public.salas (id, jardin_id, nombre, grupo_sala) values
  ('00000000-0000-0000-0000-000000000011', '00000000-0000-0000-0000-000000000001', 'Sala maternal de prueba', 'maternal'),
  ('00000000-0000-0000-0000-000000000012', '00000000-0000-0000-0000-000000000001', 'Sala de 3 de prueba', 'salas_2_a_4')
on conflict do nothing;

insert into public.jornadas (id, jardin_id, grupo_sala, nombre, horario, cuota_mensual, lleva_turno) values
  ('00000000-0000-0000-0000-000000000021', '00000000-0000-0000-0000-000000000001', 'maternal', 'Simple', '8 a 12', 10000, true),
  ('00000000-0000-0000-0000-000000000022', '00000000-0000-0000-0000-000000000001', 'salas_2_a_4', 'Completa', '8 a 17', 20000, false)
on conflict do nothing;

insert into public.adicionales (id, jardin_id, nombre, precio_mensual)
values ('00000000-0000-0000-0000-000000000031', '00000000-0000-0000-0000-000000000001', 'Comedor de prueba', 500)
on conflict do nothing;

insert into public.familias (id, jardin_id, apellido, numero_familia)
values ('00000000-0000-0000-0000-000000000041', '00000000-0000-0000-0000-000000000001', 'Inventada', '1')
on conflict do nothing;

insert into public.contactos_familia (jardin_id, familia_id, nombre, apellido, correo)
values ('00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000041',
  'Contacto', 'Inventado', 'familia@example.com')
on conflict do nothing;

insert into public.alumnos (id, jardin_id, familia_id, nombre, apellido, fecha_nacimiento, sala_id, grupo_sala,
  jornada_id, turno, fecha_alta)
values ('00000000-0000-0000-0000-000000000051', '00000000-0000-0000-0000-000000000001',
  '00000000-0000-0000-0000-000000000041', 'Alumno', 'Inventado', '2024-05-10',
  '00000000-0000-0000-0000-000000000012', 'salas_2_a_4', '00000000-0000-0000-0000-000000000022', null,
  '2027-02-01')
on conflict do nothing;

-- Un hermano menor, para probar el descuento por hermanos.
insert into public.alumnos (id, jardin_id, familia_id, nombre, apellido, fecha_nacimiento, sala_id, grupo_sala,
  jornada_id, turno, fecha_alta)
values ('00000000-0000-0000-0000-000000000052', '00000000-0000-0000-0000-000000000001',
  '00000000-0000-0000-0000-000000000041', 'Hermano', 'Inventado', '2025-08-20',
  '00000000-0000-0000-0000-000000000011', 'maternal', '00000000-0000-0000-0000-000000000021', 'tarde',
  '2027-02-01')
on conflict do nothing;

-- Matrícula 2028 en 4 cuotas (agosto a noviembre de 2027) y materiales de marzo para la jornada completa.
insert into public.matriculas (jardin_id, ciclo_lectivo, jornada_id, monto) values
  ('00000000-0000-0000-0000-000000000001', 2028, '00000000-0000-0000-0000-000000000021', 20000),
  ('00000000-0000-0000-0000-000000000001', 2028, '00000000-0000-0000-0000-000000000022', 40000)
on conflict do nothing;

insert into public.meses_matricula (jardin_id, ciclo_lectivo, mes) values
  ('00000000-0000-0000-0000-000000000001', 2028, '2027-08-01'),
  ('00000000-0000-0000-0000-000000000001', 2028, '2027-09-01'),
  ('00000000-0000-0000-0000-000000000001', 2028, '2027-10-01'),
  ('00000000-0000-0000-0000-000000000001', 2028, '2027-11-01')
on conflict do nothing;

insert into public.meses_materiales (jardin_id, jornada_id, mes)
values ('00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000022', '2027-03-01')
on conflict do nothing;

-- Escalón inventado del descuento por hermanos: el segundo hijo recibe 10 % de la cuota.
insert into public.descuentos_hermanos (jardin_id, desde_hijo, modo, valor, base)
values ('00000000-0000-0000-0000-000000000001', 2, 'pct', 10, 'cuota')
on conflict do nothing;
