-- Esquema inicial de la etapa 1: jardín, cuentas, configuración, familias, alumnos y auditoría.
-- Los montos son en pesos (bigint). Las claves foráneas compuestas impiden cruzar jardines.

create table public.jardines (
  id uuid primary key default gen_random_uuid(),
  nombre text not null,
  creado_el timestamptz not null default now()
);

create table public.familias (
  id uuid primary key default gen_random_uuid(),
  jardin_id uuid not null references public.jardines (id),
  nombre text not null,
  numero_familia text,
  telefono text,
  creado_el timestamptz not null default now(),
  unique (jardin_id, id),
  unique (jardin_id, numero_familia)
);

create table public.membresias (
  id uuid primary key default gen_random_uuid(),
  jardin_id uuid not null references public.jardines (id),
  usuario_id uuid not null references auth.users (id) on delete cascade,
  rol text not null check (rol in ('admin', 'familia')),
  familia_id uuid,
  creado_el timestamptz not null default now(),
  unique (usuario_id, jardin_id),
  foreign key (jardin_id, familia_id) references public.familias (jardin_id, id),
  check ((rol = 'familia') = (familia_id is not null))
);

create table public.correos_familia (
  id uuid primary key default gen_random_uuid(),
  jardin_id uuid not null references public.jardines (id),
  familia_id uuid not null,
  correo text not null,
  creado_el timestamptz not null default now(),
  foreign key (jardin_id, familia_id) references public.familias (jardin_id, id)
);
create unique index correos_familia_jardin_correo_key
  on public.correos_familia (jardin_id, lower(correo));

create table public.perfiles_facturacion (
  id uuid primary key default gen_random_uuid(),
  jardin_id uuid not null references public.jardines (id),
  familia_id uuid not null,
  tipo_documento text not null check (tipo_documento in ('cuit', 'dni')),
  numero_documento text not null,
  razon_social text not null,
  condicion_iva text not null,
  es_predeterminado boolean not null default false,
  creado_el timestamptz not null default now(),
  foreign key (jardin_id, familia_id) references public.familias (jardin_id, id)
);
create unique index perfiles_facturacion_predeterminado_key
  on public.perfiles_facturacion (familia_id) where es_predeterminado;

create table public.salas (
  id uuid primary key default gen_random_uuid(),
  jardin_id uuid not null references public.jardines (id),
  nombre text not null,
  grupo_sala text not null check (grupo_sala in ('maternal', 'salas_2_a_4')),
  creado_el timestamptz not null default now(),
  unique (jardin_id, nombre),
  unique (jardin_id, id, grupo_sala)
);

create table public.jornadas (
  id uuid primary key default gen_random_uuid(),
  jardin_id uuid not null references public.jardines (id),
  grupo_sala text not null check (grupo_sala in ('maternal', 'salas_2_a_4')),
  nombre text not null,
  horario text not null,
  cuota_mensual bigint not null check (cuota_mensual >= 0),
  creado_el timestamptz not null default now(),
  unique (jardin_id, grupo_sala, nombre),
  unique (jardin_id, id),
  unique (jardin_id, id, grupo_sala)
);

create table public.adicionales (
  id uuid primary key default gen_random_uuid(),
  jardin_id uuid not null references public.jardines (id),
  nombre text not null,
  precio_mensual bigint not null check (precio_mensual >= 0),
  creado_el timestamptz not null default now(),
  unique (jardin_id, nombre),
  unique (jardin_id, id)
);

-- grupo_sala se repite a propósito: las dos claves foráneas obligan a que
-- la sala y la jornada del alumno sean del mismo grupo.
create table public.alumnos (
  id uuid primary key default gen_random_uuid(),
  jardin_id uuid not null references public.jardines (id),
  familia_id uuid not null,
  nombre text not null,
  sala_id uuid not null,
  grupo_sala text not null,
  jornada_id uuid not null,
  turno text not null check (turno in ('manana', 'tarde')),
  fecha_alta date not null,
  fecha_baja date check (fecha_baja >= fecha_alta),
  creado_el timestamptz not null default now(),
  unique (jardin_id, id),
  foreign key (jardin_id, familia_id) references public.familias (jardin_id, id),
  foreign key (jardin_id, sala_id, grupo_sala) references public.salas (jardin_id, id, grupo_sala),
  foreign key (jardin_id, jornada_id, grupo_sala) references public.jornadas (jardin_id, id, grupo_sala)
);
create index alumnos_familia_idx on public.alumnos (jardin_id, familia_id);

create table public.alumnos_adicionales (
  jardin_id uuid not null references public.jardines (id),
  alumno_id uuid not null,
  adicional_id uuid not null,
  creado_el timestamptz not null default now(),
  primary key (alumno_id, adicional_id),
  foreign key (jardin_id, alumno_id) references public.alumnos (jardin_id, id),
  foreign key (jardin_id, adicional_id) references public.adicionales (jardin_id, id)
);

create table public.configuracion_jardin (
  jardin_id uuid primary key references public.jardines (id),
  dia_vencimiento smallint not null check (dia_vencimiento between 1 and 31),
  recargo_porcentaje numeric(5, 2) not null default 0 check (recargo_porcentaje >= 0),
  recargo_fijo bigint not null default 0 check (recargo_fijo >= 0),
  monto_materiales bigint not null check (monto_materiales >= 0),
  creado_el timestamptz not null default now()
);

create table public.matriculas (
  jardin_id uuid not null references public.jardines (id),
  ciclo_lectivo smallint not null,
  jornada_id uuid not null,
  monto bigint not null check (monto >= 0),
  creado_el timestamptz not null default now(),
  primary key (jardin_id, ciclo_lectivo, jornada_id),
  foreign key (jardin_id, jornada_id) references public.jornadas (jardin_id, id)
);

create table public.meses_matricula (
  jardin_id uuid not null references public.jardines (id),
  ciclo_lectivo smallint not null,
  mes date not null check (extract(day from mes) = 1),
  creado_el timestamptz not null default now(),
  primary key (jardin_id, ciclo_lectivo, mes)
);

create table public.meses_materiales (
  jardin_id uuid not null references public.jardines (id),
  jornada_id uuid not null,
  mes date not null check (extract(day from mes) = 1),
  creado_el timestamptz not null default now(),
  primary key (jardin_id, jornada_id, mes),
  foreign key (jardin_id, jornada_id) references public.jornadas (jardin_id, id)
);

create table public.registro_auditoria (
  id uuid primary key default gen_random_uuid(),
  jardin_id uuid not null references public.jardines (id),
  usuario_id uuid references auth.users (id),
  accion text not null,
  entidad text not null,
  entidad_id uuid,
  datos jsonb not null default '{}'::jsonb,
  creado_el timestamptz not null default now()
);
create index registro_auditoria_jardin_idx on public.registro_auditoria (jardin_id, creado_el);
