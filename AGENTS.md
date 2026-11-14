# HydroBox Mobile — Continuidad para agentes

## Coordinación IA — 14 de noviembre de 2026

Antes de trabajo IA compartido, leer ../Desktop/docs/project/AI_WORKSTREAM_COORDINATION.md
o su versión en la rama de integración de HydroponicSystem. IA usa rama propia y
docs/ai/; no toma #27/paridad ni modifica contratos/runtime sin reparto acordado.
Las autorizaciones históricas de push/servidor de este archivo no se transfieren
a otra cuenta/sesión. No compartir local.properties, keystores o tokens.

## README actualizado para colaboración IA — 2026-11-10

Solicitud del dueño: README de las tres apps y publicación de lo ya probado,
con excepción de cuota solo para esta tarea. README auditado contra Gradle,
configuración API, cache de lectura y cliente WHEP; no inferencia/contrato YOLO
actuales. Enlaza handoff IA canónico en Desktop. Solo documentación, sin cambios
de código/locks/contratos. CI Mobile ignora **/*.md; no atribuir ejecución por
este push. SHA/CI/checkpoints globales en CURRENT_STATE de Desktop. Al terminar
vuelve la pausa/regla habitual; no activar hardware ni adelantar A19–A21.

## Autonomía vigente — autorización2026-11-04

El usuario autorizó trabajo continuo y push ordinario sin confirmar cada
checkpoint: Desktop origin/feature/db-v2; Web/Mobile origin/feature-valencia,
solo dentro de la tarea vigente y con pruebas/revisión/contexto por publicación.
Consultar cuota real5h/semanal y parar si alguna queda en10% o menos. La orden
«para» exige checkpoint seguro y pausa hasta nueva instrucción de continuar.
No detenerse solo por terminar subfase/CI o tener un push ordinario listo.
Detalles y excepciones: Desktop/docs/project/CODEX_AUTONOMOUS_POLICY.md desde
la raíz del workspace (en Desktop: docs/project/CODEX_AUTONOMOUS_POLICY.md).
Esta autorización satisface las menciones genéricas de «push con autorización»
de este archivo; no autoriza force push, merge/deploy, secretos, hardware o
cambios incompatibles fuera de su gate. No crear agentes/threads adicionales
por esta política ni prometer ejecución tras apagar/suspender la laptop.

Este repositorio es la aplicación Android de HydroBox. En el workspace completo, la documentación canónica vive en `../Desktop/docs/project/`; comenzar por `CURRENT_STATE.md`, `DECISIONS.md`, `ROADMAP.md` y `ARCHITECTURE.md`, y consultar `PROJECT_CONTEXT.md` cuando haga falta contexto amplio.

## Inicio de sesión

1. Ejecutar `git status --short`, `git branch --show-current` y `git log -5 --oneline --decorate`.
2. Preservar cambios locales y verificar que la documentación coincide con el código real.
3. Confirmar contratos Web/API/MQTT antes de cambiar integración.
4. Actualizar el estado canónico del Desktop al cerrar una etapa compartida.

## Stack real auditado

- Android nativo, Kotlin 2.0.21, AGP 8.13, Java 17, compile/target SDK 36, min SDK 24.
- Jetpack Compose/Material 3, Navigation, Room, DataStore, coroutines y Coil.
- Auth humana usa `/api/v1/auth/*` y `/api/v1/me`; MB-003 implementa además
  catálogos, ciclos y telemetría `/api/v1/sites/{site_key}/*` con Bearer,
  Problem Details, UUID/UTC y keys canónicas. Está publicado y verificado en CI.
- MB-004 está publicado y verificado en `2f8907f`–`92c9862`: commands y
  dosing pasan por API v1, la UI separa intención/lifecycle/estado reportado y
  se retiraron cliente, configuración y dependencia MQTT directos. La CI
  `35081160677` pasa tests, lint y assemble; Mobile #5 está cerrada.
- MB-005 está publicado y verificado en `64d5566`–`1a1c594`: elimina
  duraciones/unidades inventadas, usa tiempo local/freshness explícita y
  conserva cero frente a missing. La CI `35131675188` pasa tests, lint y
  assemble; Mobile #6 está cerrada.
- MB-006 está publicado y verificado en `b6e5be7`–`6700725`: cache GET
  network-first aislado por usuario/sitio, restore offline read-only, backoff,
  invalidación y estados live/cache/stale visibles. Suma 55 tests en source;
  CI `35138093458` pasa tests, lint y assemble; Mobile #7 está cerrada.
- MB-007 Slice A está publicado y verificado en `95f4e1a`–`16fbf50`: cliente
  Automation estricto, paginado, idempotente y versionado con `If-Match`, 204
  real y tres pruebas nuevas. CI `35811253177` pasa tests, lint y assemble.
- El corte base MB-007 está publicado hasta `4bf12e6`: edición `If-Match`,
  historial real desde commands/ejecuciones y retirada de demos. HD-016 añade
  en `378818d` la lista durable de alertas, lectura desde cache y ACK humano
  únicamente online. CI `36112739068` pasa los 73 tests del source, lint y
  assemble; Mobile #8 está cerrada. No confundir ese ACK con evidencia física.
- Fase 23 congela 26 operaciones Mobile API v1 mediante
  `docs/api/v1/mobile_v1_operations.json`. `71d8043` añade su validador,
  `c70707d` lo hace compatible con el JVM Android y CI `35839253688` pasa
  test/lint/assemble. `1c54867` permite ejecutar el baseline desde PowerShell
  tanto en Windows como Linux para el harness cross-repo.
- Room v4 elimina irreversiblemente `passwordPlain`; access/refresh tokens solo
  se guardan cifrados con una clave Android Keystore y quedan fuera de backups.
- MB-001 validó CI reproducible con JDK 17/SDK 36. MB-002 quedó publicado y
  verificado en CI `35036523635`. MB-003 está publicado hasta `0b7f10c`; sus
  40 pruebas, `lintDebug` y `assembleDebug` pasan en CI `35060435836`. El host
  actual no tiene JDK/SDK, por lo que la matriz completa se valida en CI.

## Reglas específicas

- Mobile objetivo consume la API central; nunca MariaDB directa.
- DataStore no es autoridad de sesión ni almacén de tokens; solo conserva la
  preferencia `remember_me` y el último email cuando el usuario lo solicita.
- No ampliar el acoplamiento a endpoints, hosts, topics o IDs físicos hardcodeados.
- Mobile no publica MQTT directamente; los intents físicos se registran por API v1.
- No persistir nuevos secretos ni copiar contraseñas/tokens a logs, documentación o fixtures.
- No considerar publish MQTT como ACK físico. Respetar lifecycle futuro de comandos.
- Cambios de API requieren contrato versionado y coordinación con Web/Backend.
- No presentar Smart Rules como ML; ML queda casi al final, después de datos reales confiables.
- No modificar firmware/Edge desde este repo.

## Flujo y verificación

```text
AUDIT → DESIGN → IMPLEMENT → TEST → VERIFY → COMMIT → CHECKPOINT → AUTHORIZED PUSH → CI → CONTINUE
```

Cuando dependencias/SDK estén disponibles y el alcance lo autorice, usar Gradle Wrapper para tests/lint/build relevantes. Revisar `git diff --check`, diff completo y staging explícito. No hacer commit/push sin autorización.

## Flujo autónomo y de recuperación de Codex

HydroBox utiliza dos archivos de instrucciones operativas a nivel del
workspace:

- `CODEX_AUTONOMOUS_MODE.md`
- `CODEX_RECOVERY_PROMPT.md`

Estos archivos se encuentran en la raíz del workspace de HydroBox,
fuera de los repositorios individuales.

### Modo autónomo

Para el trabajo normal de desarrollo, Codex debe seguir:

`CODEX_AUTONOMOUS_MODE.md`

Utilízalo cuando corresponda:

- continuar una fase ya definida del roadmap;
- implementar subfases normales;
- ejecutar pruebas;
- corregir bugs relacionados;
- crear commits locales;
- actualizar documentación de continuidad;
- avanzar automáticamente a la siguiente subfase definida.

El flujo esperado de ejecución es:

AUDIT
→ DESIGN
→ IMPLEMENT
→ TEST
→ VERIFY
→ REVIEW DIFF
→ COMMIT LOCAL
→ UPDATE CURRENT_STATE
→ CONTINUE

No detenerse entre subfases normales salvo que se alcance un HARD GATE.

### Modo de recuperación

Si la ejecución anterior pudo haber sido interrumpida por cualquiera de
las siguientes causas:

- límite de uso/tokens;
- cierre de la aplicación Codex;
- suspensión o apagado de la laptop;
- interrupción manual;
- timeout;
- comando bloqueado;
- pérdida de salida de terminal;
- ejecución incompleta de una herramienta;
- estado de ejecución incierto;

NO continuar basándose en memoria.

Primero leer:

`CODEX_RECOVERY_PROMPT.md`

y seguir completamente su procedimiento de recuperación.

El flujo esperado de recuperación es:

RECOVER
→ VERIFY REAL GIT/PROCESS STATE
→ CLASSIFY INTERRUPTED WORK
→ COMPLETE OR CLOSE THE SAFE UNIT
→ RUN NEEDED TESTS
→ UPDATE CURRENT_STATE
→ CONTINUE AUTONOMOUSLY

Git, el código, el estado de la base de datos y los archivos actuales
son la fuente de verdad.

No asumir que la última operación tuvo éxito o falló únicamente porque
la conversación anterior fue interrumpida.

### Regla de inicio de sesión

Al comenzar una sesión normal:

1. Leer este `AGENTS.md`.
2. Leer la documentación canónica de continuidad de HydroBox.
3. Revisar el estado Git.
4. Si existe evidencia de que la sesión anterior terminó normalmente,
   continuar utilizando `CODEX_AUTONOMOUS_MODE.md`.
5. Si existe evidencia o indicación del usuario de que la sesión
   anterior fue interrumpida, utilizar primero
   `CODEX_RECOVERY_PROMPT.md`.

### Atajos de lenguaje del usuario

Si el usuario dice algo equivalente a:

- "continúa HydroBox";
- "sigue con el proyecto";
- "continúa desde CURRENT_STATE";

utilizar el flujo autónomo normal.

Si el usuario dice algo equivalente a:

- "se acabaron los tokens";
- "se cortó Codex";
- "se apagó/suspendió la laptop";
- "reanuda donde quedó";
- "recupera la sesión anterior";

interpretarlo como una instrucción para utilizar:

`CODEX_RECOVERY_PROMPT.md`

antes de realizar cambios.

### Los HARD GATES siguen vigentes

Ni el modo autónomo ni el modo de recuperación sustituyen los
HARD GATES.

Codex debe detenerse para:

- publicación fuera del alcance/ramas de push ordinario ya autorizados;
- merge hacia ramas protegidas;
- deployment real;
- operaciones destructivas;
- secretos o credenciales reales;
- acciones sobre hardware físico;
- flasheo de Arduino;
- cambios arquitectónicos importantes;
- cambios incompatibles en contratos compartidos;
- decisiones de producto importantes que sigan sin resolverse.

La implementación local, pruebas, compilación, bases de datos
temporales aisladas, contenedores temporales de pruebas, documentación
y commits locales normalmente NO requieren aprobación del usuario,
salvo que otra restricción de seguridad lo exija.

### Preservación de contexto

No pedir al usuario que vuelva a explicar el contexto de HydroBox.

Recuperar el contexto del proyecto desde:

- `AGENTS.md`
- `docs/project/CURRENT_STATE.md`
- `docs/project/DECISIONS.md`
- `docs/project/ROADMAP.md`
- `docs/project/ARCHITECTURE.md`
- `docs/project/PROJECT_CONTEXT.md`
- `HYDROBOX_CODEX_MASTER_CONTEXT.md`

Actualizar `CURRENT_STATE.md` después de cada etapa significativa
completada y, cuando sea posible, antes de detener intencionalmente una
sesión larga de trabajo.
