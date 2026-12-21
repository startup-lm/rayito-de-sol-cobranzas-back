-- Máximo dos cuentas y dos correos por familia. El bloqueo de la fila de la
-- familia evita que dos altas simultáneas superen el límite.
create function privado.limitar_dos_por_familia() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  cantidad integer;
begin
  if new.familia_id is null then
    return new;
  end if;

  perform 1 from public.familias where id = new.familia_id for update;

  execute format('select count(*) from public.%I where familia_id = $1 and id <> $2', tg_table_name)
    into cantidad using new.familia_id, new.id;

  if cantidad >= 2 then
    raise exception 'una familia admite como maximo dos registros en %', tg_table_name
      using errcode = 'check_violation';
  end if;
  return new;
end;
$$;

create trigger membresias_maximo_dos before insert or update of familia_id on public.membresias
  for each row execute function privado.limitar_dos_por_familia();
create trigger correos_familia_maximo_dos before insert or update of familia_id on public.correos_familia
  for each row execute function privado.limitar_dos_por_familia();

-- El registro de auditoría no se modifica ni se borra, sea cual sea el rol.
create function privado.rechazar_cambio_auditoria() returns trigger
language plpgsql set search_path = '' as $$
begin
  raise exception 'registro_auditoria solo admite altas';
end;
$$;

create trigger registro_auditoria_sin_cambios before update or delete on public.registro_auditoria
  for each row execute function privado.rechazar_cambio_auditoria();
create trigger registro_auditoria_sin_vaciado before truncate on public.registro_auditoria
  for each statement execute function privado.rechazar_cambio_auditoria();

revoke all on function privado.limitar_dos_por_familia(), privado.rechazar_cambio_auditoria() from public;
