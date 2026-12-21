# Cobranzas – Jardín Rayito de Sol (back)

API de cobranzas. La consume el front `rayitos-del-sol`.

Requiere Java 25. Comandos: `./mvnw verify` (compila y corre los tests) y `./mvnw spring-boot:run`.
Las reglas del proyecto están en [CLAUDE.md](CLAUDE.md).

## Contrato de la API
Está en [docs/openapi.json](docs/openapi.json). Después de cambiar un endpoint se regenera con `./mvnw test -Dopenapi.write=true`.

## Datos de prueba
[supabase/seed.sql](supabase/seed.sql) carga un jardín inventado (`supabase db push --remote --include-seed`). No crea cuentas: después de dar de alta un usuario en Supabase Auth, se lo vincula como administración:

```sql
insert into public.membresias (jardin_id, usuario_id, rol)
values ('00000000-0000-0000-0000-000000000001', '<id del usuario>', 'admin');
```

## Factura de prueba en ARCA (homologación)
Con `.env` completo:

```sh
set -a; source .env; set +a
./mvnw spring-boot:run -Dspring-boot.run.arguments="--arca.test-invoice=true --server.port=0"
```

El certificado y la clave no se copian al repo.

## Usuario de la base
La API se conecta como `cobranzas_api`, que no tiene acceso a los datos sin cambiar de rol. La migración lo crea sin acceso; en cada proyecto se le asigna una contraseña desde el SQL Editor y no se versiona:

```sql
alter role cobranzas_api with login password '<contraseña generada>';
```
