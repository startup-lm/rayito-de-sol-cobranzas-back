-- Usuario con el que se conecta la API, con los permisos mínimos.
-- Se crea sin acceso: la contraseña se asigna a mano y nunca se versiona:
--   alter role cobranzas_api with login password '...';
create role cobranzas_api nologin noinherit;

-- Puede pasar a authenticated dentro de una transacción, pero no hereda sus permisos:
-- una consulta que no cambie de rol no llega a los datos de las familias.
grant authenticated to cobranzas_api with inherit false, set true;
grant usage on schema public to cobranzas_api;

-- Procesos de sistema de la API (token de ARCA), que no corren en nombre de un usuario.
grant select on public.jardines to cobranzas_api;
create policy lectura_api on public.jardines for select to cobranzas_api using (true);

grant select, insert, update on public.tokens_arca to cobranzas_api;
create policy acceso_api on public.tokens_arca for all to cobranzas_api using (true) with check (true);
