-- El turno es opcional: una jornada puede no llevarlo (por ejemplo la completa). El nombre de la jornada se
-- puede editar, así que el dato "lleva turno" se guarda aparte y no se deduce del nombre.
alter table public.alumnos alter column turno drop not null;
alter table public.jornadas add column lleva_turno boolean not null default true;

-- Un adicional se cobra por cantidad (por ejemplo, días de comedor): monto = cantidad x precio.
-- Las demás líneas tienen cantidad 1. No hace falta reescribir filas, así que las líneas ya
-- publicadas no se tocan.
alter table public.lineas_liquidacion
  add column cantidad integer not null default 1 check (cantidad >= 1),
  add constraint lineas_liquidacion_cantidad_adicional_check check (tipo = 'adicional' or cantidad = 1);
