# HydroBox Mobile

Cliente Android nativo para supervisar y operar HydroBox mediante la **API
central HTTPS `/api/v1`**. Kotlin, Jetpack Compose y Material 3.

Estado de referencia: **10 de noviembre de 2026 · integración #27 abierta**.

## Arquitectura

```text
UI Compose ── ViewModels / repositorios ── API HTTPS Laravel
                       │                         │
             sesión segura y cache         MariaDB central
                                                 │
                                          Edge Jetson / Arduino
```

Mobile no accede a MariaDB, Arduino o MQTT directamente. Los controles registran
intenciones por API; la UI diferencia solicitado, reportado, conectividad y
lecturas ausentes. Una respuesta aceptada no demuestra actuación física.

## Funciones y límites

| Área | Estado |
| --- | --- |
| Sesión | Login, refresh rotatorio, logout y `/me`; tokens cifrados con Android Keystore, sin persistir contraseña. |
| Monitoreo | Resumen, sensores, historial y cultivos sobre catálogos/ciclos/telemetría v1; distingue cero de dato ausente. |
| Operación | Órdenes, solicitudes de dosis, automatizaciones e historial mediante API. |
| Alertas | Listado y ACK humano online; reconocer no equivale a resolver. |
| Consulta offline | Cache GET network-first aislado por usuario/sitio, con estados cache/stale visibles. **Sin control offline.** |
| Cámara | Cliente WebView/WebRTC WHEP con origen, expiración y limpieza de sesión verificados. Relay/publicación y aceptación remota reales pendientes. |
| Paridad #27 | Falta alinear el alcance final de automatizaciones/reglas con Desktop. A19–A21 después de Desktop/offline. |
| IA | No hay inferencia YOLO ni pantalla de resultados IA integrada todavía. |

La recuperación local Desktop y SQLite Edge son diferentes de la cache Android.
Mobile no usa la contraseña de recuperación Jetson. Cerrar app/sesión no debe
apagar el cultivo ni la cámara compartida.

## Toolchain

| Componente | Versión |
| --- | --- |
| JDK / Gradle Wrapper | **17 / 8.13**. |
| Android Gradle Plugin | **8.13.0**. |
| Kotlin / KSP | **2.0.21 / 2.0.21-1.0.25**. |
| SDK | compile/target **36**, mínimo **24** (Android 7.0); CI Build Tools **36.0.0**. |
| Compose BOM | **2024.10.00**, Material 3. |
| Persistencia/estado | Room **2.6.1**, DataStore **1.1.1**, coroutines **1.9.0**. |

Fuentes: `gradle/libs.versions.toml`, `gradle/wrapper/`, `app/build.gradle.kts`.
Usar Wrapper; no actualizar dependencias incidentalmente para incorporar IA.

## Configuración local

1. Leer [AGENTS.md](AGENTS.md) e importar el proyecto en Android Studio con JDK 17.
2. Copiar `local.properties.example` a `local.properties`; configurar `sdk.dir`.
3. Conservar URL inerte para compilar. Para login, indicar API HTTPS accesible
   desde el teléfono.

```properties
hydrobox.apiBaseUrl=https://hydrobox.example.invalid/api/v1
```

La base termina en `/api/v1`. Precedencia: propiedad Gradle
`-Phydrobox.apiBaseUrl=...`, `local.properties`, variable
`HYDROBOX_MOBILE_API_BASE_URL`, finalmente placeholder.

No hace falta API/broker para compilar o ejecutar unit tests. Operación online
requiere cuenta, membresía de sitio y backend. El manifest bloquea cleartext;
no desactivar TLS para conectar desarrollo. Si el servidor usa Tailscale privado,
el teléfono requiere acceso autorizado a esa red. Un `.test` de Herd en la
laptop no configura la conectividad del móvil.

## Verificar, compilar e instalar

PowerShell con toolchain disponible:

```powershell
.\scripts\verify-mobile-baseline.ps1
```

Equivalente Gradle:

```bash
./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug
```

Windows: `gradlew.bat`. El script incluye pruebas Node de cámara. Separadamente:

```bash
node --test tests/js/camera-web-document.test.mjs
```

APK debug: `app/build/outputs/apk/debug/app-debug.apk`. Con un dispositivo de
pruebas autorizado y depuración USB:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Debug no es una
publicación de producción; release requiere su proceso de firma. Nunca
versionar keystores/contraseñas.

`./gradlew assembleDemo` genera `app/build/outputs/apk/demo/app-demo.apk`.
La variante se instala como **HydroBox Demo**, abre directamente el Resumen y
usa las mismas pantallas con datos simulados durante la sesión. Su paquete
`com.hydrobox.app.demo` carece del permiso de Internet. Para actualizar una
instalación previa, la APK debe conservar la firma de esa instalación.

Los tests instrumentados requieren emulador/dispositivo, fuera del baseline host.
CI ejecuta Node, unit tests, lint y assemble; no acredita cámara física, relay o
piloto completo. Los pushes solo documentales no activan CI Mobile: el workflow
ignora `**/*.md`.

## Organización y contratos

| Ruta | Contenido |
| --- | --- |
| `app/src/main/java/com/hydrobox/app/api/` | Cliente de dominio, validación, cache y política de media. |
| `app/src/main/java/com/hydrobox/app/auth/session/` | Sesión humana, HTTP y almacén cifrado. |
| `app/src/main/java/com/hydrobox/app/ui/` | Compose, navegación, presentación y cámara. |
| `docs/api/v1/mobile_v1_operations.json` | Operaciones compartidas con Web; espejo byte a byte. |
| `app/src/test/`, `tests/js/` | Pruebas JVM y documento de cámara. |

[Baseline](docs/MOBILE_BASELINE.md), [sesión](docs/MOBILE_AUTH.md),
[API v1](docs/MB_003_API_V1_DESIGN.md),
[comandos](docs/MB_004_COMMAND_LIFECYCLE_DESIGN.md),
[cache offline](docs/MB_006_OFFLINE_CACHE_DESIGN.md) y
[media](docs/MB_009_CAMERA_MEDIA_HARDENING.md).

## Integración de IA / YOLO

Dataset, entrenamiento y prototipo pueden comenzar en paralelo. Mobile será
consumidor de resultados autorizados; **no existe contrato de inferencia,
modelo embebido ni runtime YOLO instalado**.

Revisar la
[guía compartida de IA](https://github.com/Valenciaadev/HydroponicSystem/blob/feature/db-v2/docs/project/AI_INTEGRATION_HANDOFF.md).
El [acuerdo de coordinación](https://github.com/Valenciaadev/HydroponicSystem/blob/feature/db-v2/docs/project/AI_WORKSTREAM_COORDINATION.md)
define los límites con #27, las ramas IA y las propuestas de integración.
Ubicación de inferencia/dependencias se validarán con el hardware y captura
existentes. Primero acordar contrato y luego presentar observaciones con origen,
fecha, versión del modelo y ausencia/error explícitos. Una detección no equivale
a una orden física ni a un diagnóstico agronómico confirmado.

Repositorios:
[Web/API](https://github.com/Luisgabrielmancillas/HydroBoxWeb/tree/feature-valencia)
y [Desktop / Edge / Core](https://github.com/Valenciaadev/HydroponicSystem/tree/feature/db-v2).
Continuidad/arquitectura compartidas en `Desktop/docs/project/` del workspace.
Las tres aplicaciones aún no tienen paridad final; #27 permanece abierta.
