-- Token de acceso a ARCA (WSAA). Es un secreto de sistema: ningún usuario de la
-- aplicación puede leerlo ni escribirlo.
create table public.tokens_arca (
  jardin_id uuid not null references public.jardines (id),
  servicio text not null,
  entorno text not null check (entorno in ('homologacion', 'produccion')),
  token text not null,
  firma text not null,
  vence_el timestamptz not null,
  creado_el timestamptz not null default now(),
  primary key (jardin_id, servicio, entorno)
);

alter table public.tokens_arca enable row level security;
revoke all on public.tokens_arca from anon, authenticated;
grant select, insert, update, delete on public.tokens_arca to service_role;
