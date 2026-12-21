-- Toda alta, edición o baja hecha por la administración queda en registro_auditoria,
-- en la misma transacción. Como el registro no se puede borrar, los datos personales
-- no se copian: solo se anota qué columnas cambiaron.
create function privado.auditar() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  anterior jsonb := case when tg_op <> 'INSERT' then to_jsonb(old) end;
  nuevo jsonb := case when tg_op <> 'DELETE' then to_jsonb(new) end;
  fila jsonb := coalesce(nuevo, anterior);
  personales text[] := case tg_table_name
    when 'familias' then array['nombre', 'numero_familia', 'telefono']
    when 'alumnos' then array['nombre']
    when 'correos_familia' then array['correo']
    when 'perfiles_facturacion' then array['numero_documento', 'razon_social']
    else array[]::text[]
  end;
  campos jsonb;
begin
  -- Los procesos del sistema no tienen usuario y no son acciones de la administración.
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

revoke all on function privado.auditar() from public;

do $$
declare
  tabla text;
begin
  foreach tabla in array array[
    'familias', 'membresias', 'correos_familia', 'perfiles_facturacion', 'salas', 'jornadas',
    'adicionales', 'alumnos', 'alumnos_adicionales', 'configuracion_jardin', 'matriculas',
    'meses_matricula', 'meses_materiales']
  loop
    execute format(
      'create trigger %I after insert or update or delete on public.%I
         for each row execute function privado.auditar()', tabla || '_auditoria', tabla);
  end loop;
end;
$$;

-- El registro lo escribe solo la base: nadie puede inventar entradas desde la aplicación.
drop policy alta_admin on public.registro_auditoria;
revoke insert on public.registro_auditoria from authenticated;
