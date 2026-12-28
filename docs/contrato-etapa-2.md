# Contrato de la etapa 2

La especificación es [openapi-etapa-2.yaml](openapi-etapa-2.yaml). Los tipos de TypeScript se pueden generar desde ese archivo. Está implementado en el back (versión 0.19.0) y `docs/openapi.json` lo describe tal como responde la API. Los dos archivos coinciden.

## Convenciones
- JSON en inglés y camelCase. Enums en minúscula (`maternal`, `rooms_2_to_4`, `morning`, `cuota`, `draft`).
- Montos en pesos enteros, períodos `"YYYY-MM"`, fechas `"YYYY-MM-DD"`.
- Los totales los calcula el back; el front no suma líneas.
- Solo la administración escribe. Una familia solo lee lo suyo.
- Los errores son `application/problem+json` con `status`, `detail` y, si es una regla de negocio, un `code` fijo y la lista `errors` con el detalle (por ejemplo `students_without_price` al publicar).

## Qué cambia respecto de la etapa 1
| Antes | Ahora |
|---|---|
| Enums en mayúscula (`MATERNAL`, `MORNING`) | Minúscula, igual que el front |
| Familia con `name`, `phone` y `emails` | Familia con `surname` y `familyNumber`; los datos de contacto van en `contacts` |
| Alumno con `name` | `firstName`, `lastName` y `birthDate` |
| Adicionales por alumno (`addonIds`) | Se eliminan: son líneas de la liquidación, con `consumptionMonth` |
| Adicional sin estado | Gana `active`; uno con líneas no se borra |
| Matrícula pagada: no existía | `GET /students/{id}/pending-enrollment` y `POST /students/{id}/enrollment-paid` (con `schoolYear` y `paidOn`, sin monto) |
| Contactos y correos: máximo 2 | Contactos de 1 a n por familia, con al menos uno |

## Nuevo
- Liquidación: generar el mes, ver, editar o borrar líneas con motivo, cambiar la jornada, marcar adicionales, agregar bonificaciones, sumar altas y publicar.
- Ajuste por inflación con vista previa.
- Descuento por hermanos escalonado: `PUT /settings/siblings-discount`, con `fromChild`, `mode`, `value` y `base`. Su forma es provisoria hasta tener los valores del cliente.
- Borrar una línea es `DELETE` con el motivo en el cuerpo, como indica el plan.

## Cómo responde la liquidación
- `POST /api/settlements` con `{"period":"2027-03"}` genera el borrador (201). Si el mes ya existe responde 409. Se liquida de febrero a diciembre; otro período es 400 (`invalid_period`).
- Todas las acciones de edición devuelven la liquidación completa con sus totales, así que el front puede reemplazar el estado sin volver a pedirla.
- Un mes publicado rechaza cualquier cambio con 409 y `code` `settlement_published` (el demo lo ignoraba en silencio).
- `students_without_price` (409) trae en `errors` los alumnos que faltan resolver. El error de un alumno sin precio desaparece solo al cargar el precio; después "sumar altas" lo genera.
- Códigos de las reglas, todos 422 salvo que se diga otra cosa: `reason_required`, `invalid_amount`, `schedule_outside_room_group`, `no_cuota_in_period`, `no_addons_in_february`, `addon_inactive`, `invalid_discount`, `student_not_in_settlement`, `discount_not_editable`, `invalid_sibling_step`; `line_not_found` es 404; `invalid_percentage` y `no_schedules_chosen` son 400.
- Una bonificación o el descuento por hermanos es una línea `bonif` con monto negativo. Su monto se recalcula solo si cambian los montos del alumno. No se edita: se borra con motivo y se agrega otra.
- El descuento por hermanos se agrega al generar el mes y al sumar altas, no en cada lectura.
- Los adicionales de un mes son los del mes anterior (`consumptionMonth`); uno inactivo (`active: false`) no se puede marcar, pero sí desmarcar.

## Matrícula
- `PUT /api/enrollments/{schoolYear}` recalcula los borradores: lo que falta cobrar se reparte entre los meses sin publicar. Quitar un mes con cuota publicada es 409 (`published_enrollment_month`).
- `GET /api/students/{id}/pending-enrollment` devuelve 0 si el ciclo está pagado en un solo pago, y los alumnos traen `enrollmentsPaid` con `schoolYear` y `paidOn`.
- Un mes publicado devuelve siempre `errors` vacío y `missingStudentCount` en 0.

## Cantidad de adicionales y turno
- `PUT /api/settlements/{period}/students/{studentId}/addons/{addonId}` recibe `{enabled, quantity}`. `quantity` es opcional (1 si falta) y mínimo 1; el monto es `quantity` por el precio del adicional. Marcarlo de nuevo con otra cantidad actualiza la línea. En las líneas, `quantity` solo viene en los adicionales.
- `shift` del alumno es opcional (`null` si no tiene). La jornada trae `hasShift` (true por defecto) para que el front sepa si pedir turno; el nombre de la jornada se puede editar y no sirve para eso. El back no rechaza un turno en una jornada sin turno.

## Cambios respecto de la primera propuesta del contrato
- La bonificación (`POST .../students/{studentId}/discounts`) lleva `mode`, `value`, `base` y `reason`. El alumno va en la ruta; ya no hay `studentId` ni `label` en el cuerpo.
- `GET /api/settings` incluye `siblingsDiscount`.

## Fuera de la etapa 2
La cobranza (filas por familia con pagos y estados), la deuda arrastrada y las correcciones después de publicar son de la etapa 3. Esa pantalla del front sigue con datos de demostración.

## Pendientes con el cliente
Bonificaciones, cuota proporcional del alta y descuento por hermanos son provisorios y se implementan sin darlos por cerrados.
