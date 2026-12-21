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

insert into public.jornadas (id, jardin_id, grupo_sala, nombre, horario, cuota_mensual) values
  ('00000000-0000-0000-0000-000000000021', '00000000-0000-0000-0000-000000000001', 'maternal', 'Simple', '8 a 12', 10000),
  ('00000000-0000-0000-0000-000000000022', '00000000-0000-0000-0000-000000000001', 'salas_2_a_4', 'Completa', '8 a 17', 20000)
on conflict do nothing;

insert into public.adicionales (id, jardin_id, nombre, precio_mensual)
values ('00000000-0000-0000-0000-000000000031', '00000000-0000-0000-0000-000000000001', 'Comedor de prueba', 500)
on conflict do nothing;

insert into public.familias (id, jardin_id, nombre, numero_familia)
values ('00000000-0000-0000-0000-000000000041', '00000000-0000-0000-0000-000000000001', 'Familia Inventada', '1')
on conflict do nothing;

insert into public.correos_familia (jardin_id, familia_id, correo)
values ('00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000041', 'familia@example.com')
on conflict do nothing;

insert into public.alumnos (id, jardin_id, familia_id, nombre, sala_id, grupo_sala, jornada_id, turno, fecha_alta)
values ('00000000-0000-0000-0000-000000000051', '00000000-0000-0000-0000-000000000001',
  '00000000-0000-0000-0000-000000000041', 'Alumno Inventado', '00000000-0000-0000-0000-000000000012',
  'salas_2_a_4', '00000000-0000-0000-0000-000000000022', 'manana', '2027-02-01')
on conflict do nothing;

insert into public.alumnos_adicionales (jardin_id, alumno_id, adicional_id)
values ('00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000051',
  '00000000-0000-0000-0000-000000000031')
on conflict do nothing;
