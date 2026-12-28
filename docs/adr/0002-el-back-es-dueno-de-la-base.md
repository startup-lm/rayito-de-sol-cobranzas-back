# ADR 0002: el back es el único dueño de la base

- **Estado:** decidido
- **Fecha:** 22/12/2026

## Contexto
El front nació con su propia configuración de Supabase y un flujo para aplicar migraciones, pero sin ninguna migración. El esquema, el acceso por fila y la auditoría se construyeron en este repo.

## Decisión
- El esquema vive solo en `supabase/migrations/` de este repo. Una migración ya mergeada no se edita: se corrige con otra.
- El front no se conecta a la base: usa únicamente esta API, que fija el rol y los claims del usuario en cada transacción.
- Los totales los calcula siempre el back.

## Consecuencias
- Un solo lugar define las reglas de acceso, y el front no puede saltearlas.
- El proyecto de testing es compartido: una migración rota afecta a todos. Se prueba primero con `supabase db push --dry-run`.
