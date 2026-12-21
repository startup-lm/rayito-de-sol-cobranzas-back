-- Acceso por fila: el jardín, el rol y la familia salen de public.membresias.

create schema if not exists privado;
revoke all on schema privado from public;
grant usage on schema privado to authenticated, service_role;

create function privado.es_admin(p_jardin uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.membresias
    where jardin_id = p_jardin and usuario_id = (select auth.uid()) and rol = 'admin'
  );
$$;

create function privado.es_miembro(p_jardin uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.membresias
    where jardin_id = p_jardin and usuario_id = (select auth.uid())
  );
$$;

create function privado.es_mi_familia(p_jardin uuid, p_familia uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.membresias
    where jardin_id = p_jardin and usuario_id = (select auth.uid())
      and rol = 'familia' and familia_id = p_familia
  );
$$;

revoke all on all functions in schema privado from public;
grant execute on function
  privado.es_admin(uuid), privado.es_miembro(uuid), privado.es_mi_familia(uuid, uuid)
  to authenticated, service_role;

-- Sin permisos por defecto: cada rol recibe solo lo que se lista acá.
alter table public.jardines enable row level security;
revoke all on public.jardines from anon, authenticated;
grant select on public.jardines to authenticated;
grant select, insert, update, delete on public.jardines to service_role;
alter table public.familias enable row level security;
revoke all on public.familias from anon, authenticated;
grant select on public.familias to authenticated;
grant select, insert, update, delete on public.familias to service_role;
alter table public.membresias enable row level security;
revoke all on public.membresias from anon, authenticated;
grant select on public.membresias to authenticated;
grant select, insert, update, delete on public.membresias to service_role;
alter table public.correos_familia enable row level security;
revoke all on public.correos_familia from anon, authenticated;
grant select on public.correos_familia to authenticated;
grant select, insert, update, delete on public.correos_familia to service_role;
alter table public.perfiles_facturacion enable row level security;
revoke all on public.perfiles_facturacion from anon, authenticated;
grant select on public.perfiles_facturacion to authenticated;
grant select, insert, update, delete on public.perfiles_facturacion to service_role;
alter table public.salas enable row level security;
revoke all on public.salas from anon, authenticated;
grant select on public.salas to authenticated;
grant select, insert, update, delete on public.salas to service_role;
alter table public.jornadas enable row level security;
revoke all on public.jornadas from anon, authenticated;
grant select on public.jornadas to authenticated;
grant select, insert, update, delete on public.jornadas to service_role;
alter table public.adicionales enable row level security;
revoke all on public.adicionales from anon, authenticated;
grant select on public.adicionales to authenticated;
grant select, insert, update, delete on public.adicionales to service_role;
alter table public.alumnos enable row level security;
revoke all on public.alumnos from anon, authenticated;
grant select on public.alumnos to authenticated;
grant select, insert, update, delete on public.alumnos to service_role;
alter table public.alumnos_adicionales enable row level security;
revoke all on public.alumnos_adicionales from anon, authenticated;
grant select on public.alumnos_adicionales to authenticated;
grant select, insert, update, delete on public.alumnos_adicionales to service_role;
alter table public.configuracion_jardin enable row level security;
revoke all on public.configuracion_jardin from anon, authenticated;
grant select on public.configuracion_jardin to authenticated;
grant select, insert, update, delete on public.configuracion_jardin to service_role;
alter table public.matriculas enable row level security;
revoke all on public.matriculas from anon, authenticated;
grant select on public.matriculas to authenticated;
grant select, insert, update, delete on public.matriculas to service_role;
alter table public.meses_matricula enable row level security;
revoke all on public.meses_matricula from anon, authenticated;
grant select on public.meses_matricula to authenticated;
grant select, insert, update, delete on public.meses_matricula to service_role;
alter table public.meses_materiales enable row level security;
revoke all on public.meses_materiales from anon, authenticated;
grant select on public.meses_materiales to authenticated;
grant select, insert, update, delete on public.meses_materiales to service_role;
alter table public.registro_auditoria enable row level security;
revoke all on public.registro_auditoria from anon, authenticated;
grant select on public.registro_auditoria to authenticated;
grant select, insert on public.registro_auditoria to service_role;
revoke update, delete, truncate on public.registro_auditoria from service_role;
grant insert on public.registro_auditoria to authenticated;

-- Jardín y membresías: solo lectura desde la aplicación.
create policy lectura_miembros on public.jardines for select to authenticated
  using (privado.es_miembro(id));
create policy lectura_propia_o_admin on public.membresias for select to authenticated
  using (usuario_id = (select auth.uid()) or privado.es_admin(jardin_id));

-- Configuración: la lee cualquier miembro y la escribe la administración.
grant insert, update, delete on public.salas to authenticated;
create policy lectura_miembros on public.salas for select to authenticated
  using (privado.es_miembro(jardin_id));
create policy alta_admin on public.salas for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.salas for update to authenticated
  using (privado.es_admin(jardin_id))
  with check (privado.es_admin(jardin_id));
create policy baja_admin on public.salas for delete to authenticated
  using (privado.es_admin(jardin_id));
grant insert, update, delete on public.jornadas to authenticated;
create policy lectura_miembros on public.jornadas for select to authenticated
  using (privado.es_miembro(jardin_id));
create policy alta_admin on public.jornadas for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.jornadas for update to authenticated
  using (privado.es_admin(jardin_id))
  with check (privado.es_admin(jardin_id));
create policy baja_admin on public.jornadas for delete to authenticated
  using (privado.es_admin(jardin_id));
grant insert, update, delete on public.adicionales to authenticated;
create policy lectura_miembros on public.adicionales for select to authenticated
  using (privado.es_miembro(jardin_id));
create policy alta_admin on public.adicionales for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.adicionales for update to authenticated
  using (privado.es_admin(jardin_id))
  with check (privado.es_admin(jardin_id));
create policy baja_admin on public.adicionales for delete to authenticated
  using (privado.es_admin(jardin_id));
grant insert, update, delete on public.configuracion_jardin to authenticated;
create policy lectura_miembros on public.configuracion_jardin for select to authenticated
  using (privado.es_miembro(jardin_id));
create policy alta_admin on public.configuracion_jardin for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.configuracion_jardin for update to authenticated
  using (privado.es_admin(jardin_id))
  with check (privado.es_admin(jardin_id));
create policy baja_admin on public.configuracion_jardin for delete to authenticated
  using (privado.es_admin(jardin_id));
grant insert, update, delete on public.matriculas to authenticated;
create policy lectura_miembros on public.matriculas for select to authenticated
  using (privado.es_miembro(jardin_id));
create policy alta_admin on public.matriculas for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.matriculas for update to authenticated
  using (privado.es_admin(jardin_id))
  with check (privado.es_admin(jardin_id));
create policy baja_admin on public.matriculas for delete to authenticated
  using (privado.es_admin(jardin_id));
grant insert, update, delete on public.meses_matricula to authenticated;
create policy lectura_miembros on public.meses_matricula for select to authenticated
  using (privado.es_miembro(jardin_id));
create policy alta_admin on public.meses_matricula for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.meses_matricula for update to authenticated
  using (privado.es_admin(jardin_id))
  with check (privado.es_admin(jardin_id));
create policy baja_admin on public.meses_matricula for delete to authenticated
  using (privado.es_admin(jardin_id));
grant insert, update, delete on public.meses_materiales to authenticated;
create policy lectura_miembros on public.meses_materiales for select to authenticated
  using (privado.es_miembro(jardin_id));
create policy alta_admin on public.meses_materiales for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.meses_materiales for update to authenticated
  using (privado.es_admin(jardin_id))
  with check (privado.es_admin(jardin_id));
create policy baja_admin on public.meses_materiales for delete to authenticated
  using (privado.es_admin(jardin_id));

-- Familias y alumnos: la administración escribe; cada familia lee solo lo suyo.
-- Familias y alumnos no se borran.
grant insert, update on public.familias to authenticated;
create policy lectura_admin_o_familia on public.familias for select to authenticated
  using (privado.es_admin(jardin_id) or privado.es_mi_familia(jardin_id, id));
create policy alta_admin on public.familias for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.familias for update to authenticated
  using (privado.es_admin(jardin_id))
  with check (privado.es_admin(jardin_id));
grant insert, update on public.alumnos to authenticated;
create policy lectura_admin_o_familia on public.alumnos for select to authenticated
  using (privado.es_admin(jardin_id) or privado.es_mi_familia(jardin_id, familia_id));
create policy alta_admin on public.alumnos for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.alumnos for update to authenticated
  using (privado.es_admin(jardin_id))
  with check (privado.es_admin(jardin_id));
grant insert, update, delete on public.correos_familia to authenticated;
create policy lectura_admin_o_familia on public.correos_familia for select to authenticated
  using (privado.es_admin(jardin_id) or privado.es_mi_familia(jardin_id, familia_id));
create policy alta_admin on public.correos_familia for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.correos_familia for update to authenticated
  using (privado.es_admin(jardin_id))
  with check (privado.es_admin(jardin_id));
create policy baja_admin on public.correos_familia for delete to authenticated
  using (privado.es_admin(jardin_id));
grant insert, update, delete on public.perfiles_facturacion to authenticated;
create policy lectura_admin_o_familia on public.perfiles_facturacion for select to authenticated
  using (privado.es_admin(jardin_id) or privado.es_mi_familia(jardin_id, familia_id));
create policy alta_admin on public.perfiles_facturacion for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.perfiles_facturacion for update to authenticated
  using (privado.es_admin(jardin_id))
  with check (privado.es_admin(jardin_id));
create policy baja_admin on public.perfiles_facturacion for delete to authenticated
  using (privado.es_admin(jardin_id));
grant insert, update, delete on public.alumnos_adicionales to authenticated;
create policy lectura_admin_o_familia on public.alumnos_adicionales for select to authenticated
  using (privado.es_admin(jardin_id) or exists (
    select 1 from public.alumnos a
    where a.id = alumnos_adicionales.alumno_id
      and privado.es_mi_familia(a.jardin_id, a.familia_id)));
create policy alta_admin on public.alumnos_adicionales for insert to authenticated
  with check (privado.es_admin(jardin_id));
create policy edicion_admin on public.alumnos_adicionales for update to authenticated
  using (privado.es_admin(jardin_id))
  with check (privado.es_admin(jardin_id));
create policy baja_admin on public.alumnos_adicionales for delete to authenticated
  using (privado.es_admin(jardin_id));

-- Auditoría: solo altas.
create policy lectura_admin on public.registro_auditoria for select to authenticated
  using (privado.es_admin(jardin_id));
create policy alta_admin on public.registro_auditoria for insert to authenticated
  with check (privado.es_admin(jardin_id) and usuario_id = (select auth.uid()));
