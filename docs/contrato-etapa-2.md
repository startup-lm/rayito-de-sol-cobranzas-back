# Contrato de la etapa 2

La especificación es [openapi-etapa-2.yaml](openapi-etapa-2.yaml). Los tipos de TypeScript se pueden generar desde ese archivo. El back lo implementa en los pasos 2 a 10 de la etapa 2 (ver `docs/plan-etapa-2.md`, que manda ante cualquier diferencia); hasta entonces `docs/openapi.json` sigue describiendo lo que hoy existe.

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

## Fuera de la etapa 2
La cobranza (filas por familia con pagos y estados), la deuda arrastrada y las correcciones después de publicar son de la etapa 3. Esa pantalla del front sigue con datos de demostración.

## Pendientes con el cliente
Bonificaciones, cuota proporcional del alta y descuento por hermanos son provisorios y se implementan sin darlos por cerrados.
