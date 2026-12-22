-- Etapa 2, paso 2: la familia lleva el apellido, los contactos son de 1 a n y el alumno
-- suma apellido y fecha de nacimiento. Todavía no hay datos reales: solo los del seed.

-- Familias
alter table public.familias rename column nombre to apellido;
alter table public.familias drop column telefono;

-- Alumnos: se quitan los del seed (por su id) y se frena si hubiera otros.
delete from public.alumnos_adicionales where alumno_id = '00000000-0000-0000-0000-000000000051';
delete from public.alumnos where id = '00000000-0000-0000-0000-000000000051';
do $$
begin
  if exists (select 1 from public.alumnos) then
    raise exception 'Hay alumnos cargados: migrarlos a mano antes de agregar apellido y fecha de nacimiento';
  end if;
end;
$$;
alter table public.alumnos add column apellido text not null;
alter table public.alumnos add column fecha_nacimiento date not null;

-- Contactos de la familia: reemplazan a correos_familia, sin tope.
drop table public.correos_familia;

create table public.contactos_familia (
  id uuid primary key default gen_random_uuid(),
  jardin_id uuid not null references public.jardines (id),
  familia_id uuid not null,
  nombre text not null,
  apellido text not null,
  correo text not null,
  celular text,
  creado_el timestamptz not null default now(),
  foreign key (jardin_id, familia_id) references public.familias (jardin_id, id)
);
create unique index contactos_familia_jardin_correo_key
  on public.contactos_familia (jardin_id, lower(correo));
create index contactos_familia_familia_idx on public.contactos_familia (jardin_id, familia_id);

alter table public.contactos_familia enable row level security;
revoke all on public.contactos_familia from anon, authenticated;
grant select, insert, update, delete on public.contactos_familia to authenticated, service_role;

create policy lectura_admin_o_familia on public.contactos_familia for select to authenticated
  using (privado.es_admin(jardin_id) or privado.es_mi_familia(jardin_id, familia_id));
create policy alta_admin on public.contactos_familia for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.contactos_familia for update to authenticated
  using (privado.es_admin(jardin_id)) with check (privado.es_admin(jardin_id));
create policy baja_admin on public.contactos_familia for delete to authenticated
  using (privado.es_admin(jardin_id));

-- Una familia con contactos conserva al menos uno. El bloqueo de la fila de la
-- familia evita que dos bajas simultáneas la dejen sin ninguno.
create function privado.conservar_un_contacto() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  perform 1 from public.familias where id = old.familia_id for update;
  if not exists (
    select 1 from public.contactos_familia where familia_id = old.familia_id and id <> old.id
  ) then
    raise exception 'la familia debe conservar al menos un contacto' using errcode = 'check_violation';
  end if;
  return old;
end;
$$;
revoke all on function privado.conservar_un_contacto() from public;

create trigger contactos_familia_al_menos_uno before delete on public.contactos_familia
  for each row execute function privado.conservar_un_contacto();

-- Auditoría: nuevas columnas personales y nueva tabla.
create or replace function privado.auditar() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  anterior jsonb := case when tg_op <> 'INSERT' then to_jsonb(old) end;
  nuevo jsonb := case when tg_op <> 'DELETE' then to_jsonb(new) end;
  fila jsonb := coalesce(nuevo, anterior);
  personales text[] := case tg_table_name
    when 'familias' then array['apellido', 'numero_familia']
    when 'alumnos' then array['nombre', 'apellido', 'fecha_nacimiento']
    when 'contactos_familia' then array['nombre', 'apellido', 'correo', 'celular']
    when 'perfiles_facturacion' then array['numero_documento', 'razon_social']
    else array[]::text[]
  end;
  campos jsonb;
begin
  if (select auth.uid()) is null or not privado.es_admin((fila ->> 'jardin_id')::uuid) then
    return null;
  end if;

  if tg_op = 'UPDATE' then
    if anterior = nuevo then
      return null;
    end if;
    select jsonb_agg(n.key order by n.key) into campos
      from jsonb_each(nuevo) n where n.value is distinct from anterior -> n.key;
  end if;

  insert into public.registro_auditoria (jardin_id, usuario_id, accion, entidad, entidad_id, datos)
  values (
    (fila ->> 'jardin_id')::uuid,
    (select auth.uid()),
    case tg_op when 'INSERT' then 'alta' when 'UPDATE' then 'edicion' else 'baja' end,
    tg_table_name,
    coalesce(fila ->> 'id', fila ->> 'alumno_id', fila ->> 'jornada_id', fila ->> 'jardin_id')::uuid,
    jsonb_strip_nulls(jsonb_build_object(
      'antes', anterior - personales,
      'despues', nuevo - personales,
      'campos', campos))
  );
  return null;
end;
$$;

create trigger contactos_familia_auditoria after insert or update or delete on public.contactos_familia
  for each row execute function privado.auditar();
