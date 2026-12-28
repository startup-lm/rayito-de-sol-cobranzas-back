-- Etapa 2, paso 3: esquema de la liquidación. Los adicionales pasan a ser líneas de la
-- liquidación, así que se elimina alumnos_adicionales. Todavía no hay datos reales.

alter table public.adicionales add column activo boolean not null default true;
drop table public.alumnos_adicionales;

-- Para que una línea no pueda mezclar un alumno con la familia de otro.
alter table public.alumnos add constraint alumnos_jardin_id_familia_key unique (jardin_id, id, familia_id);

create table public.descuentos_hermanos (
  jardin_id uuid not null references public.jardines (id),
  desde_hijo smallint not null check (desde_hijo >= 2),
  modo text not null check (modo in ('pct', 'fijo')),
  valor numeric(12, 2) not null check (valor >= 0),
  base text not null check (base in ('cuota', 'total')),
  creado_el timestamptz not null default now(),
  primary key (jardin_id, desde_hijo)
);

create table public.liquidaciones (
  id uuid primary key default gen_random_uuid(),
  jardin_id uuid not null references public.jardines (id),
  periodo date not null check (extract(day from periodo) = 1),
  estado text not null default 'borrador' check (estado in ('borrador', 'publicada')),
  publicada_el timestamptz,
  publicada_por uuid references auth.users (id),
  creado_el timestamptz not null default now(),
  unique (jardin_id, periodo),
  unique (jardin_id, id),
  check ((estado = 'publicada') = (publicada_el is not null and publicada_por is not null)),
  check (estado = 'publicada' or (publicada_el is null and publicada_por is null))
);

create table public.lineas_liquidacion (
  id uuid primary key default gen_random_uuid(),
  jardin_id uuid not null references public.jardines (id),
  liquidacion_id uuid not null,
  alumno_id uuid not null,
  familia_id uuid not null,
  tipo text not null check (tipo in ('cuota', 'matricula', 'materiales', 'adicional', 'bonif')),
  descripcion text not null,
  monto bigint not null,
  jornada_id uuid,
  adicional_id uuid,
  mes_consumo date check (extract(day from mes_consumo) = 1),
  ciclo_lectivo smallint,
  numero_cuota smallint,
  cantidad_cuotas smallint,
  modo text check (modo in ('pct', 'fijo')),
  valor numeric(12, 2) check (valor >= 0),
  base text check (base in ('cuota', 'total')),
  editada boolean not null default false,
  motivo_edicion text,
  borrada boolean not null default false,
  motivo_borrado text,
  creado_el timestamptz not null default now(),
  foreign key (jardin_id, liquidacion_id) references public.liquidaciones (jardin_id, id),
  foreign key (jardin_id, alumno_id, familia_id) references public.alumnos (jardin_id, id, familia_id),
  foreign key (jardin_id, jornada_id) references public.jornadas (jardin_id, id),
  foreign key (jardin_id, adicional_id) references public.adicionales (jardin_id, id),
  -- El monto es negativo solo en las bonificaciones.
  check ((tipo = 'bonif' and monto <= 0) or (tipo <> 'bonif' and monto >= 0)),
  check ((tipo = 'adicional') = (adicional_id is not null)),
  check ((tipo = 'adicional') = (mes_consumo is not null)),
  check ((tipo = 'matricula') = (ciclo_lectivo is not null and numero_cuota is not null and cantidad_cuotas is not null)),
  check (numero_cuota is null or (numero_cuota >= 1 and numero_cuota <= cantidad_cuotas)),
  check ((tipo = 'bonif') = (modo is not null and valor is not null and base is not null)),
  check (not editada or length(btrim(coalesce(motivo_edicion, ''))) > 0),
  check (not borrada or length(btrim(coalesce(motivo_borrado, ''))) > 0)
);
-- Una línea por alumno, tipo y adicional dentro de una liquidación (las bonificaciones pueden ser varias).
create unique index lineas_liquidacion_unica_key on public.lineas_liquidacion
  (liquidacion_id, alumno_id, tipo, coalesce(adicional_id, '00000000-0000-0000-0000-000000000000'::uuid))
  where tipo <> 'bonif';
create index lineas_liquidacion_alumno_idx on public.lineas_liquidacion (jardin_id, alumno_id);
create index lineas_liquidacion_liquidacion_idx on public.lineas_liquidacion (jardin_id, liquidacion_id);

create table public.matriculas_pagadas (
  jardin_id uuid not null references public.jardines (id),
  alumno_id uuid not null,
  ciclo_lectivo smallint not null,
  pagada_el date not null,
  registrada_por uuid references auth.users (id),
  creado_el timestamptz not null default now(),
  primary key (alumno_id, ciclo_lectivo),
  foreign key (jardin_id, alumno_id) references public.alumnos (jardin_id, id)
);

-- La jornada de una línea tiene que ser del grupo de sala del alumno.
create function privado.validar_jornada_de_la_linea() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if new.jornada_id is not null and not exists (
    select 1 from public.alumnos a join public.jornadas j on j.jardin_id = a.jardin_id and j.id = new.jornada_id
    where a.jardin_id = new.jardin_id and a.id = new.alumno_id and j.grupo_sala = a.grupo_sala
  ) then
    raise exception 'la jornada de la línea no es del grupo de sala del alumno' using errcode = 'check_violation';
  end if;
  return new;
end;
$$;
create trigger lineas_liquidacion_jornada before insert or update on public.lineas_liquidacion
  for each row execute function privado.validar_jornada_de_la_linea();

-- Lo publicado no se modifica, tampoco con service_role. El bloqueo de la fila de la
-- liquidación evita que una línea entre mientras otro proceso la publica.
create function privado.bloquear_lineas_publicadas() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  ids uuid[] := case tg_op
    when 'INSERT' then array[new.liquidacion_id]
    when 'DELETE' then array[old.liquidacion_id]
    else array[old.liquidacion_id, new.liquidacion_id] end;
begin
  if exists (
    select 1 from public.liquidaciones where id = any (ids) and estado = 'publicada' for share
  ) then
    raise exception 'la liquidación está publicada: sus líneas no se modifican' using errcode = 'check_violation';
  end if;
  return case tg_op when 'DELETE' then old else new end;
end;
$$;
create trigger lineas_liquidacion_publicadas before insert or update or delete on public.lineas_liquidacion
  for each row execute function privado.bloquear_lineas_publicadas();

create function privado.proteger_liquidacion() returns trigger
language plpgsql set search_path = '' as $$
begin
  if tg_op = 'DELETE' then
    if old.estado = 'publicada' then
      raise exception 'una liquidación publicada no se borra' using errcode = 'check_violation';
    end if;
    return old;
  end if;
  if old.estado = 'publicada' then
    raise exception 'una liquidación publicada no se modifica' using errcode = 'check_violation';
  end if;
  if new.periodo <> old.periodo or new.jardin_id <> old.jardin_id then
    raise exception 'la liquidación no cambia de período ni de jardín' using errcode = 'check_violation';
  end if;
  return new;
end;
$$;
create trigger liquidaciones_proteger before update or delete on public.liquidaciones
  for each row execute function privado.proteger_liquidacion();

create function privado.rechazar_vaciado() returns trigger
language plpgsql set search_path = '' as $$
begin
  raise exception '% no se vacía', tg_table_name;
end;
$$;
create trigger lineas_liquidacion_sin_vaciado before truncate on public.lineas_liquidacion
  for each statement execute function privado.rechazar_vaciado();
create trigger liquidaciones_sin_vaciado before truncate on public.liquidaciones
  for each statement execute function privado.rechazar_vaciado();

revoke all on function privado.validar_jornada_de_la_linea(), privado.bloquear_lineas_publicadas(),
  privado.proteger_liquidacion(), privado.rechazar_vaciado() from public;

-- Acceso por fila: solo la administración. La familia no accede a la liquidación en esta etapa.
alter table public.descuentos_hermanos enable row level security;
alter table public.liquidaciones enable row level security;
alter table public.lineas_liquidacion enable row level security;
alter table public.matriculas_pagadas enable row level security;
revoke all on public.descuentos_hermanos, public.liquidaciones, public.lineas_liquidacion, public.matriculas_pagadas
  from anon, authenticated;
grant select, insert, update, delete on public.descuentos_hermanos, public.liquidaciones,
  public.lineas_liquidacion, public.matriculas_pagadas to service_role;
revoke truncate on public.lineas_liquidacion, public.liquidaciones from service_role;

grant select, insert, update, delete on public.descuentos_hermanos to authenticated;
create policy lectura_admin on public.descuentos_hermanos for select to authenticated using (privado.es_admin(jardin_id));
create policy alta_admin on public.descuentos_hermanos for insert to authenticated with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.descuentos_hermanos for update to authenticated
  using (privado.es_admin(jardin_id)) with check (privado.es_admin(jardin_id));
create policy baja_admin on public.descuentos_hermanos for delete to authenticated using (privado.es_admin(jardin_id));

grant select, insert, update on public.liquidaciones to authenticated;
create policy lectura_admin on public.liquidaciones for select to authenticated using (privado.es_admin(jardin_id));
create policy alta_admin on public.liquidaciones for insert to authenticated with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.liquidaciones for update to authenticated
  using (privado.es_admin(jardin_id)) with check (privado.es_admin(jardin_id));

grant select, insert, update, delete on public.lineas_liquidacion to authenticated;
create policy lectura_admin on public.lineas_liquidacion for select to authenticated using (privado.es_admin(jardin_id));
create policy alta_admin on public.lineas_liquidacion for insert to authenticated with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.lineas_liquidacion for update to authenticated
  using (privado.es_admin(jardin_id)) with check (privado.es_admin(jardin_id));
create policy baja_admin on public.lineas_liquidacion for delete to authenticated using (privado.es_admin(jardin_id));

grant select, insert on public.matriculas_pagadas to authenticated;
create policy lectura_admin on public.matriculas_pagadas for select to authenticated using (privado.es_admin(jardin_id));
create policy alta_admin on public.matriculas_pagadas for insert to authenticated with check (privado.es_admin(jardin_id));

-- Auditoría de la configuración y de las publicaciones. Las líneas se auditan por eventos (paso 10).
create trigger descuentos_hermanos_auditoria after insert or update or delete on public.descuentos_hermanos
  for each row execute function privado.auditar();
create trigger liquidaciones_auditoria after insert or update or delete on public.liquidaciones
  for each row execute function privado.auditar();
create trigger matriculas_pagadas_auditoria after insert or update or delete on public.matriculas_pagadas
  for each row execute function privado.auditar();
