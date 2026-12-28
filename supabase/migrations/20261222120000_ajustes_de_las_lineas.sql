-- El descuento por hermanos se distingue de una bonificación manual para no volver a agregarlo
-- ni revivirlo si la administración lo borró.
alter table public.lineas_liquidacion
  add column descuento_hermanos boolean not null default false,
  add constraint lineas_liquidacion_hermanos_check check (not descuento_hermanos or tipo = 'bonif');

-- Una línea borrada se conserva con su motivo, pero no impide volver a marcar un adicional.
drop index public.lineas_liquidacion_unica_key;
create unique index lineas_liquidacion_unica_key on public.lineas_liquidacion
  (liquidacion_id, alumno_id, tipo, coalesce(adicional_id, '00000000-0000-0000-0000-000000000000'::uuid))
  where tipo <> 'bonif' and not borrada;

-- Quedan en registro_auditoria las ediciones y bajas de las líneas, y el alta de adicionales y
-- bonificaciones. La generación del mes queda registrada por el alta de la liquidación, y su
-- publicación por el cambio de estado.
create trigger lineas_liquidacion_auditoria_cambios after update or delete on public.lineas_liquidacion
  for each row execute function privado.auditar();
create trigger lineas_liquidacion_auditoria_altas after insert on public.lineas_liquidacion
  for each row when (new.tipo in ('adicional', 'bonif')) execute function privado.auditar();
