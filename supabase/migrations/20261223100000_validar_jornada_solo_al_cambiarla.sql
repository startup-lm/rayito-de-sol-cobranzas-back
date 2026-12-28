-- Si un alumno cambia de grupo de sala, sus líneas viejas conservan la jornada del grupo anterior.
-- La jornada de una línea se valida al crearla o cuando cambia, no en cada edición: así se pueden
-- editar, borrar y ajustar esas líneas mientras el mes está en borrador.
drop trigger lineas_liquidacion_jornada on public.lineas_liquidacion;
create trigger lineas_liquidacion_jornada_alta before insert on public.lineas_liquidacion
  for each row execute function privado.validar_jornada_de_la_linea();
create trigger lineas_liquidacion_jornada_cambio before update on public.lineas_liquidacion
  for each row when (old.jornada_id is distinct from new.jornada_id)
  execute function privado.validar_jornada_de_la_linea();
