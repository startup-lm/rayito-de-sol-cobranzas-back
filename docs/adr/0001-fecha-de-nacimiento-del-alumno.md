# ADR 0001: fecha de nacimiento del alumno

- **Estado:** propuesto, a confirmar por Manu
- **Fecha:** 22/12/2026

## Contexto
La regla de datos personales decía que del menor solo se guardan nombre y sala, más lo que define su cuota. Para aplicar el descuento por hermanos hay que ordenar a los hijos de una familia del mayor al menor, y para eso hace falta la fecha de nacimiento.

## Decisión
Se guardan **nombre, apellido, fecha de nacimiento y sala** del alumno, más la jornada, el turno y las fechas de alta y baja. No se guardan documento, domicilio ni datos de salud.

- La fecha de nacimiento se usa solo para ordenar a los hermanos y validar la sala.
- No se copia al registro de auditoría: queda solo el nombre del campo que cambió.
- Los seeds y los tests usan fechas inventadas.

## Consecuencias
- La Ley 25.326 pide datos adecuados, pertinentes y no excesivos para la finalidad declarada, y que los responsables estén informados. El anexo de datos personales tiene que declarar esta finalidad; conviene que un abogado lo revise.
- Si el cliente decide no aplicar descuento por hermanos, hay que volver a evaluar si el dato se justifica.
