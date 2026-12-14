# CLAUDE.md

API de cobranzas del Jardín Rayito de Sol (back). La consume el front `rayitos-del-sol`, que es un repo privado aparte: no se modifica desde acá y no se copia su documentación de negocio a este repo.

**Este repo es público.** Nunca se suben secretos (`.env*`, certificados, claves, `service_role`) ni datos reales de alumnos o familias. Si un secreto llega a subirse, se rota; borrar el commit no alcanza.

## Stack
- Java 25 (LTS), Spring Boot 4, Maven con wrapper (`./mvnw`).
- Postgres en Supabase (login con Supabase Auth, base con reglas de acceso por fila).
- JUnit 5 para tests. springdoc para generar la especificación OpenAPI.
- Antes de fijar versiones en el `pom.xml`, confirmar la última estable de Spring Boot 4.x en start.spring.io.

## Comandos
| Comando | Qué hace |
|---|---|
| `./mvnw verify` | Compila y corre todos los tests; es lo que corre la integración continua |
| `./mvnw test` | Solo tests |
| `./mvnw spring-boot:run` | Levanta el servicio contra el proyecto de testing |
| `supabase db push` | Aplica migraciones; solo contra testing |

## Estructura (el paquete base se define en el paso 1 y se anota acá)
- `domain/`: reglas de negocio puras. Sin Spring, sin I/O, sin acceso a la base. Todo cambio lleva tests.
- `api/`: controladores y DTOs.
- `persistence/`: acceso a datos.
- `security/`: validación del token de Supabase y contexto del jardín y del rol.
- `arca/`: factura electrónica.
- `supabase/migrations/`: SQL versionado. Una migración ya mergeada no se edita; se corrige con otra.

## Reglas de arquitectura
- **Multi-tenant:** toda tabla de negocio lleva `school_id` y reglas de acceso por fila.
- **Acceso a datos:** cada request corre en una transacción que fija el rol y los claims del JWT del usuario, para que las reglas de acceso por fila se apliquen de verdad. Esto se resuelve en un solo lugar del código y nunca en los controladores. Verificar el mecanismo exacto en el paso 4 contra la documentación de Supabase.
- **`service_role`:** solo en procesos del sistema, siempre filtrando por `school_id` de forma explícita.
- **Montos:** nunca `double` ni `float`. Se usa `long` en pesos o `BigDecimal`. El redondeo debe dar los mismos resultados que los casos de prueba de las reglas de la cuota.
- **Integridad:** una liquidación publicada, un pago o una factura no se borran ni se modifican; las correcciones son movimientos nuevos. Toda acción de la administración queda en `audit_log`, que solo admite altas.
- **Datos personales:** del menor solo se guardan nombre y sala.

## Idioma
- Código, nombres de tablas y columnas, y commits en inglés.
- Documentación en español.

## Tests
- Todo cambio lleva tests; los de `domain/` son unitarios y no tocan la base.
- Las reglas de la cuota se portan desde el front (`lib/domain/fee.ts` y `fee-rows.ts`). Sus casos de `fee.test.ts` son la especificación: mismos valores de entrada y de salida.
- Tiene que haber una prueba automática de aislamiento: un usuario de un jardín no lee ni escribe datos de otro.
- Para pruebas de integración contra una base, decidir en el paso 4 el enfoque. Testcontainers requiere Docker, que el equipo evitó en el front, y el proyecto de testing es compartido.

## Git
- `main` es el entorno de testing. Se trabaja en `task/<slug>` y se mergea a `main` por pull request.
- Commits en inglés con Conventional Commits.
- Cada PR sube la versión del `pom.xml` (mientras sea 0.x, `feat` sube el minor y `fix` el patch) y agrega una entrada en `CHANGELOG.md`.
- Al mergear, se crea el tag `vX.Y.Z` sobre el merge commit.

## Cómo trabajar
- Un paso del plan por vez. Empezar proponiendo cómo se resuelve, esperar confirmación y recién después implementar.
- No pasar al paso siguiente sin que se pida.
- No inventar reglas de negocio. Si algo está marcado como a confirmar, preguntar.
- No modificar el repo del front.

## Plan de la etapa 1
1. Esqueleto del repo: `pom.xml`, wrapper de Maven, `Dockerfile`, `.gitignore` que excluya `.env*`, certificados y claves, `.env.example` sin valores, este archivo y la integración continua. Terminado cuando un PR vacío pasa en verde.
2. Traer las migraciones: copiar `supabase/migrations/` y `config.toml` del front sin cambiar nombres ni fechas y enlazar el proyecto de testing, que se crea nuevo porque todavía no existe. Las migraciones nunca se aplicaron en ningún lado, así que pueden tener errores. Terminado cuando `supabase db push --dry-run` muestra todas las migraciones por aplicar y `supabase db push` las aplica sin errores en la base vacía.
3. Portar las reglas de la cuota a Java con sus tests en JUnit. Terminado cuando todos los casos de `fee.test.ts` pasan.
4. Autenticación y jardín: validar el token de Supabase con Spring Security, resolver `school_id` y rol, y fijarlos en cada transacción. Terminado cuando una petición sin token recibe 401 y la prueba de aislamiento entre jardines pasa.
5. Datos y endpoints de configuración (precios y parámetros) y de familias con alumnos, con tests. La base rechaza una jornada que el grupo de sala no ofrece.
6. Contrato OpenAPI con springdoc y un seed con datos inventados.
7. Registro de cambios en `audit_log`.
8. ARCA de prueba, en paralelo: firma CMS con BouncyCastle, token guardado en Postgres y reutilizado durante 12 horas bajo lock, y cliente SOAP generado desde el WSDL. Terminado cuando una factura de prueba vuelve con CAE.
