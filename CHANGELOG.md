# Registro de cambios

## 0.19.0

Correcciones pedidas por el front.

- Adicionales con cantidad: `PUT .../addons/{addonId}` recibe `quantity` (opcional, 1 si falta, mínimo 1) y el monto es cantidad por el precio del adicional. Volver a marcarlo con otra cantidad recalcula la misma línea. La línea del adicional devuelve `quantity`; las demás, null.
- Turno opcional: `shift` del alumno deja de ser obligatorio. La jornada gana `hasShift` (por defecto true) para saber si lleva turno sin depender de su nombre, que se puede editar. El back no cruza los dos datos.
- Migración `20261224100000`: `alumnos.turno` admite null, `jornadas.lleva_turno` y `lineas_liquidacion.cantidad`.
- Los índices de los Avisos no se tocan: las tablas de avisos son de la etapa 3.

## 0.18.1

Correcciones de la revisión de la etapa 2.

- Matrícula: si cambian los meses o el valor de un ciclo, lo que falta cobrar (valor menos lo ya publicado) se reparte entre los meses sin publicar, y los borradores sin editar se recalculan (monto, numeración y cuota que ya no corresponde). No se pueden quitar del ciclo meses con cuotas publicadas (409, `published_enrollment_month`). El ajuste por inflación usa el mismo reparto.
- Matrícula en un solo pago: `enrollmentsPaid` de los alumnos se completa y `pending-enrollment` devuelve 0 para un ciclo pagado.
- Cambio de grupo de sala con el mes en borrador: la jornada de una línea se valida al crearla o cuando cambia, no en cada edición (migración `20261223100000`), así se pueden editar, borrar y ajustar las líneas viejas.
- Fechas: `publishedOn` y los `YearMonth.now()` usan `America/Argentina/Buenos_Aires`.
- Un mes publicado ya no informa `errors` ni `missingStudentCount` por alumnos cargados después de publicar.

## 0.18.0

- Endpoints de la liquidación: generar, ver, listar el año, editar y borrar líneas con motivo, cambiar la jornada, marcar adicionales, sumar altas, agregar bonificaciones y publicar. Los totales los calcula el back.
- Ajuste por inflación (`/api/adjustments` y `/preview`), matrícula pendiente y matrícula pagada en un solo pago, y escalones del descuento por hermanos (`PUT /api/settings/siblings-discount`, también en `GET /api/settings`).
- Errores uniformes con `code` (409 mes publicado o alumnos sin precio, 422 reglas, 400 período o porcentaje inválido).
- Migración `20261222120000`: marca del descuento por hermanos en las líneas, unicidad que ignora las líneas borradas y auditoría de ediciones, bajas y altas de adicionales y bonificaciones.
- La generación y la publicación quedan en `registro_auditoria` por el alta de la liquidación y el cambio de estado.
- `active` en los adicionales (alta, edición y lectura); un adicional inactivo no se puede marcar en la liquidación.
- Contrato: la bonificación lleva `reason` (el alumno va en la ruta) en lugar de `label`.
- Seed ampliado (hermano menor, matrícula 2028, materiales y un escalón de hermanos, todo inventado) y prueba de aceptación con totales calculados a mano.
- Supuesto: el ajuste por inflación actualiza también la matrícula de cada ciclo con cuotas en borradores y la del ciclo más reciente.

## 0.17.0

- Bonificaciones por alumno en el borrador (porcentaje o monto fijo, sobre la cuota o el total) con `applyDiscounts`; se recalculan cada vez que cambian los montos del alumno, incluso con el ajuste por inflación. No se editan: se borran con motivo y se agrega otra.
- Descuento por hermanos escalonado: orden por fecha de nacimiento del mayor al menor entre los activos del mes; cada hijo recibe el escalón más alto que le corresponde (el cuarto, el del tercero). Idempotente y no revive descuentos borrados.
- Reglas provisorias, a confirmar con el cliente. Pendiente en el paso 9: una columna para distinguir el descuento por hermanos de una bonificación manual en `lineas_liquidacion`.

## 0.16.0

- Dominio del ajuste por inflación (`Adjustment`): vista previa y aplicación por jornada, con porcentaje mayor que 0 y hasta 100 y hasta 2 decimales.
- Solo se recalculan las líneas de borrador sin editar (cuota y cuotas de matrícula pendientes); no se tocan meses publicados, líneas editadas, materiales, adicionales ni matrícula pagada en un solo pago.
- La cuota del mes de alta mantiene la proporción al ajustarse.
- Tests portados de `adjustment.test.ts` del front.

## 0.15.0

- Dominio de publicar: no se publica con alumnos sin precio y una publicada no se vuelve a publicar ni a cambiar.
- Matrícula pendiente de un alumno (valor menos lo ya publicado) y baja de las cuotas de matrícula de los borradores cuando se paga en un solo pago.
- Tests portados de `publishSettlement`, `pendingEnrollmentAmount` y matrícula en un solo pago del front.

## 0.14.0

- Dominio de la edición del borrador (`Draft`): editar y borrar líneas con motivo obligatorio, cambio de jornada dentro del grupo de sala, adicionales a mes vencido y "sumar altas nuevas" sin revivir líneas borradas.
- Una liquidación publicada rechaza cualquier cambio con `SettlementRuleException` y un código estable (el front ignora el cambio; el back lo rechaza).
- Tests portados de `settlement.test.ts` del front.

## 0.13.0

- Dominio de la generación del mes (`domain/settlement`): cuota, materiales y cuotas de matrícula, con matrícula pagada en un solo pago, bajas y alumnos sin precio como error.
- Cuota proporcional del alta a mitad de mes (provisoria, a confirmar con el cliente). Un alumno con alta posterior al mes no genera líneas (supuesto).
- Tests portados de `settlement.test.ts` del front.

## 0.12.0

- Esquema de la liquidación: `liquidaciones`, `lineas_liquidacion`, `matriculas_pagadas` y `descuentos_hermanos`, con reglas de acceso por fila (solo administración).
- Un trigger bloquea cambios en las líneas de una liquidación publicada, incluso con `service_role`; la liquidación publicada no se modifica ni se borra, y no se puede vaciar la tabla.
- `adicionales.activo`; se elimina `alumnos_adicionales`.
- Desvío del plan: la unicidad "una línea por alumno, tipo y adicional" no aplica a las bonificaciones, para admitir varias por alumno.
- Tests de integración del esquema: restricciones, bloqueo y aislamiento entre jardines.

## 0.11.0

- Familias con apellido, contactos de 1 a n y alumnos con apellido y fecha de nacimiento (migración, endpoints, seed y tests).
- ADR de la fecha de nacimiento y de que el back es dueño de la base.
- Enums de la API en minúscula.

## 0.10.0

- Contrato propuesto de la etapa 2 en `docs/openapi-etapa-2.yaml`, con un test que comprueba su estructura.

## 0.9.0

- Usuario `cobranzas_api` con permisos mínimos para la conexión de la API.

## 0.8.0

- ARCA homologación: autenticación con firma CMS, token guardado y reutilizado, y factura C de prueba.

## 0.7.0

- Registro de auditoría automático de las acciones de la administración.

## 0.6.0

- Contrato OpenAPI en `docs/openapi.json`.
- Datos inventados de prueba en `supabase/seed.sql`.

## 0.5.0

- Endpoints de configuración (salas, jornadas, adicionales, parámetros, matrícula y materiales).
- Endpoints de familias, perfiles de facturación y alumnos.
- Validación del dígito verificador del CUIT.

## 0.4.0

- Validación del token de Supabase y resolución del jardín y el rol.
- Acceso a la base en transacciones con el rol y los claims del usuario.
- `GET /api/me`.
- Pruebas de aislamiento entre jardines sobre un Postgres embebido.

## 0.3.0

- Reglas de la cuota portadas del front, con los mismos casos de prueba.

## 0.2.0

- Esquema inicial de la base (etapa 1) con acceso por fila, aplicado en el proyecto de testing.
- Configuración de Supabase copiada del front.
- Nombres de tablas y columnas en español.

## 0.1.0

- Esqueleto del repo: Spring Boot 4.1.3, Java 25, wrapper de Maven, Dockerfile, integración continua y test de arranque.
