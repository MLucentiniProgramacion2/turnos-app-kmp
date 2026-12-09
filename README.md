# turnos-app-kmp

App Android para reservar turnos con profesionales. Está hecha con Kotlin Multiplatform y Compose Multiplatform,
pero el único target es Android: todo el código está en `commonMain`, salvo `MainActivity`, `TurnosApplication` y una
función `actual` de red en `androidMain`.

La app no tiene base de datos propia: usa dos servicios REST, **turnos** (cuenta, disponibilidad y reservas) y
**catálogo** (búsqueda de profesionales), con el mismo JWT.

## Arquitectura

MVVM con un ViewModel por pantalla (un `StateFlow` de estado y una función por evento), navegación con Voyager, red con
Ktor (motor CIO) y kotlinx.serialization. Las dependencias se arman a mano en `AppContainer`. `App` observa
`SessionStore` y es el único lugar que navega según la sesión: sin sesión muestra el login y con sesión, la pantalla
principal.

El detalle (casos de uso, contratos que consume y decisiones DPA-01 a DPA-16) está en
[`docs/use-cases/README.md`](docs/use-cases/README.md).

La documentación del sistema completo (la app, turnos y catálogo) está en el repositorio DOCUMENTACION:
[arquitectura](https://github.com/MLucentiniProgramacion2/DOCUMENTACION/blob/main/ARQUITECTURA.md), [seguridad](https://github.com/MLucentiniProgramacion2/DOCUMENTACION/blob/main/SEGURIDAD.md),
[cómo levantar todo](https://github.com/MLucentiniProgramacion2/DOCUMENTACION/blob/main/EJECUCION.md), [evidencias del §11](https://github.com/MLucentiniProgramacion2/DOCUMENTACION/blob/main/EVIDENCIAS.md) y
[contratos entre servicios](https://github.com/MLucentiniProgramacion2/DOCUMENTACION/blob/main/CONTRATOS_ENTRE_SERVICIOS.md).

| Componente | Versión |
| --- | --- |
| Kotlin | 2.2.20 |
| Compose Multiplatform | 1.9.0 |
| Ktor | 3.3.0 |
| Voyager | 1.1.0-beta03 |
| Android Gradle Plugin | 8.13.0 |
| Gradle (wrapper) | 8.14.3 |
| `compileSdk` y `targetSdk` | 36 |
| `minSdk` | 24 |

## Estado

- Implementado:
  - registrarse (CU-01), iniciar sesión (CU-02) y ver la cuenta y cerrar sesión (CU-03);
  - buscar profesionales (CU-04) en el servicio de catálogo, con los filtros por categoría, nombre, estado y día y
    franja en que atiende, y "Cargar más";
  - consultar los turnos disponibles de un profesional habilitado (CU-05), por semanas desde hoy hasta hoy + 60, con
    "hoy" en la zona de atención (`America/Argentina/Mendoza`) aunque el teléfono esté en otra;
  - reservar un turno (CU-06) desde su resumen;
  - seguir el proceso de reserva (CU-07): la pantalla del proceso consulta su estado cada 2 s mientras se ve, muestra
    la cuenta regresiva hasta el vencimiento y el resultado, y corta el seguimiento al minuto de vencido;
  - informar el teléfono (CU-08) cuando se pide o después de un rechazo, con la misma validación que el servicio de
    turnos;
  - consultar mis reservas (CU-09): solo las propias, por grupos (en curso, confirmadas y terminadas), con "Cargar
    más" y un aviso si el servicio de turnos no pudo actualizarlas con la cátedra. La lista se recarga cada vez que la
    pestaña vuelve a verse, y tocar una reserva abre su proceso;
  - cancelar una reserva confirmada (CU-10) desde su proceso, con un motivo opcional. Distingue "no se canceló" de
    "puede que se haya cancelado" y, en el segundo caso, permite reintentar (es seguro) o releer el proceso;
  - ver el estado del catálogo (CU-11) en la pestaña Cuenta: la versión local frente a la publicada, si hay una
    sincronización en curso, la última correcta y el último error, vigente o ya resuelto.
- La pantalla principal tiene tres pestañas: Buscar, Mis reservas y Cuenta.

## Requisitos

- **JDK 21 para Gradle.** Gradle 8.14.3 no corre la compilación con un JDK 25, que es el que trae Android Studio en
  versiones recientes (su JBR). Para usar un JDK 21:
  - desde la terminal, en `~/.gradle/gradle.properties` (no en el `gradle.properties` del repo):

    ```properties
    org.gradle.java.home=/ruta/a/un/jdk-21
    ```

  - en Android Studio: *Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK*, con un JDK 21.

  `./gradlew --version` muestra en `Daemon JVM` qué JDK usa la compilación.
- **Android SDK** con la plataforma 36. La ubicación del SDK sale de `local.properties` (`sdk.dir`, lo crea Android
  Studio y no se versiona) o de la variable `ANDROID_HOME`.
- **Un emulador con API 24 o superior**, o un teléfono Android conectado por USB.
- **Los dos servicios levantados** en la misma computadora: turnos en el puerto `8080` y catálogo en el `8081`. Cómo
  levantarlos está en el README de cada servicio
  ([turnos-service](https://github.com/MLucentiniProgramacion2/turnos-service) y
  [catalogo-service](https://github.com/MLucentiniProgramacion2/catalogo-service)), y todo junto, en
  [`EJECUCION.md`](https://github.com/MLucentiniProgramacion2/DOCUMENTACION/blob/main/EJECUCION.md).

## Comprobar los servicios

Antes de abrir la app, los dos tienen que responder `200`:

```sh
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8080/management/health
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8081/management/health
```

## A dónde apunta la app

Las URL base de los servicios se fijan al compilar, con tres propiedades de Gradle:

| Propiedad | Valores | Por defecto |
| --- | --- | --- |
| `turnosapp.target` | `emulator`: host `10.0.2.2`, la computadora vista desde el emulador. `usb`: host `localhost`, para un teléfono con `adb reverse` | `emulator` |
| `turnosapp.turnosPort` | Puerto de turnos | `8080` |
| `turnosapp.catalogoPort` | Puerto del catálogo | `8081` |

Se pasan en cada comando con `-P`:

```sh
./gradlew :composeApp:installDebug -Pturnosapp.target=usb
./gradlew :composeApp:assembleDebug -Pturnosapp.turnosPort=9080 -Pturnosapp.catalogoPort=9081
```

o se dejan fijas en `~/.gradle/gradle.properties`:

```properties
turnosapp.target=usb
```

Otro valor de `turnosapp.target` hace fallar la compilación.

La app solo acepta URL base `http` hacia `10.0.2.2` o `localhost` (las `https` se aceptan hacia cualquier host).
`network_security_config.xml` permite HTTP solo hacia esos dos hosts, pero el motor CIO de Ktor no lo aplica: por eso
`ApiConfig` valida las URL al arrancar y la app no inicia con otra. No hay HTTPS: es una limitación del sistema, con
lo que haría falta para pasar a TLS, en [`SEGURIDAD.md`](https://github.com/MLucentiniProgramacion2/DOCUMENTACION/blob/main/SEGURIDAD.md) y en DPA-11.

## Teléfono por USB

Con el teléfono conectado y la depuración USB activada, se redirigen los dos puertos del teléfono a la computadora y
se instala la app apuntando a `localhost`:

```sh
adb reverse tcp:8080 tcp:8080
adb reverse tcp:8081 tcp:8081
./gradlew :composeApp:installDebug -Pturnosapp.target=usb
```

`adb` está en `platform-tools` del Android SDK. Para quitar las redirecciones: `adb reverse --remove-all`.

## Comandos

```sh
# Compilar el APK de debug (queda en composeApp/build/outputs/apk/debug/)
./gradlew :composeApp:assembleDebug

# Correr los tests (los de commonTest corren en la JVM)
./gradlew :composeApp:testDebugUnitTest

# Instalar en el emulador o el teléfono conectado
./gradlew :composeApp:installDebug
```

Los reportes de los tests quedan en `composeApp/build/reports/tests/testDebugUnitTest/index.html`.

## CI

[`.github/workflows/ci.yml`](.github/workflows/ci.yml) corre en cada pull request hacia `develop` y `main`, y en cada
push a `develop`. Con JDK 21 (Temurin), ejecuta:

```sh
./gradlew --no-daemon :composeApp:assembleDebug :composeApp:testDebugUnitTest
```

Si falla, sube los reportes de los tests como artefacto.
