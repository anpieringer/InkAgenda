# InkAgenda 3.0 — Programación Mobile, Actividad 3

Angelo Pieringer. Recordatorios para tatuadores. Mismo proyecto y repositorio, independiente de PowerDrive.

https://github.com/anpieringer/InkAgenda

## Ejecutar la app

1. Abrir esta carpeta en Android Studio. Usar JDK 17 para Gradle, SDK Platform 35 y un emulador API 24 o superior.
2. Opcionalmente copiar `local.config.example.properties` a `local.config.properties` para configurar BASE_URL. La URL debe terminar en `/`. No contiene credenciales.
3. En el Mac/host, iniciar el servicio simulado: `python3 server/demo_server.py`. Python 3 y biblioteca estándar son suficientes; no requiere paquetes adicionales.
4. Ejecutar `app` desde Android Studio. El emulador accede al servicio del host mediante `http://10.0.2.2:8765/`.
5. También funciona sin iniciar el servicio: los registros quedan guardados en Room y pendientes de sincronizar.

Desde terminal macOS/Linux:

```sh
JAVA_HOME=/ruta/al/jdk17 ANDROID_HOME=/ruta/al/sdk sh gradlew testDebugUnitTest assembleDebug
JAVA_HOME=/ruta/al/jdk17 ANDROID_HOME=/ruta/al/sdk sh gradlew connectedDebugAndroidTest
python3 server/test_server.py
```

El APK debug está en `app/build/outputs/apk/debug/app-debug.apk`. Si usas `./gradlew`, ejecuta primero `chmod +x gradlew`. No se incluyen cachés, local.properties, configuración local ni datos de prueba privados en el ZIP.

## Evolución

La Actividad 1 conserva el modelo y las validaciones. La Actividad 2 añadió listado, formulario, detalle y ViewModel/UiState/StateFlow. La Actividad 3 incorpora Room, DataStore, edición, eliminación, Retrofit/OkHttp, sincronización y WorkManager. La implementación en memoria se conserva solo para las pruebas de regresión; la aplicación utiliza RepositorioLocalFirst.

No había almacenamiento permanente en la versión 2, por lo que sus registros temporales no pueden recuperarse después de finalizar aquel proceso. La base Room comienza vacía o incorpora los datos válidos del servicio simulado. Desde la versión 3 los registros sí persisten entre sesiones.

## Organización de datos

- `model/Recordatorio.kt`, `model/Preferencias.kt`: modelos propios, fecha y estado de sincronización.
- `data/PreferenciasStore.kt`: única instancia de Preferences DataStore por delegado de Context; claves string/boolean tipadas, modelo propio y Flow.
- `data/BaseLocal.kt`: entidad, DAO, base singleton, consultas Flow, filtro por estado y mapeos dominio/entidad.
- `data/ServicioRemoto.kt`: DTO, interfaz Retrofit suspendida, OkHttp, mapeos y clasificación centralizada de errores.
- `data/RepositorioLocalFirst.kt`: Room como fuente de verdad, coordinación de preferencias, transacciones locales, cola durable, exclusión mutua y reconciliación.
- `data/SyncWorker.kt`: cadena única de trabajo, restricción de red y reintento con backoff exponencial.
- `ui/Presentacion.kt`: eventos, validaciones y estados de listado, creación/edición y detalle.
- `ui/InkAgenda.kt`: pantallas y componentes; recolecta flujos con collectAsStateWithLifecycle. No accede a DAO ni DTO.
- `app/schemas/`: esquema Room exportado, versión 1. Se inicia aquí la persistencia; no se usa migración destructiva.
- `server/`: servicio HTTP simulado persistente, contrato idempotente y pruebas.

```mermaid
flowchart LR
  C[Compose: acción] --> V[ViewModel]
  V --> R[Repositorio local-first]
  R --> DB[(Room: datos y pendientes)]
  DB -->|Flow de dominio| V
  V -->|UiState / StateFlow| C
  R --> P[(DataStore: preferencias)]
  R --> W[WorkManager + Mutex]
  W --> H[Retrofit / OkHttp]
  H --> S[Servicio HTTP simulado]
  S -->|DTO validado y mapeado| R
  R -->|Transacción| DB
```

## Preferencias

Opciones > Configuración permite cambiar:

| Preferencia | Tipo | Predeterminado |
| --- | --- | --- |
| Tema | String: OSCURO / CLARO | OSCURO |
| Mostrar completados | Boolean | true |
| Orden | String: FECHA / TITULO / PRIORIDAD | FECHA |

Los valores se escriben con funciones suspendidas; los ViewModel ejecutan los cambios en viewModelScope. Un enum desconocido usa su valor predeterminado. Un IOException de lectura recuperable devuelve predeterminados; la corrupción de protobuf usa ReplaceFileCorruptionHandler. Los errores de escritura se comunican y no se presentan como guardados. DataStore no contiene recordatorios, listas grandes, tokens ni contraseñas.

## Operaciones sin conexión

Crear y editar aplican primero el cambio en Room con identificador estable, revisión y token de operación UUID. El listado y el detalle se actualizan por Flow. La eliminación crea una lápida persistente: se oculta en las consultas de UI, pero permanece en la cola hasta confirmarse en el servidor. Las lápidas confirmadas se conservan para que una descarga antigua no resucite registros borrados.

El formulario de edición conserva fecha, id y campos opcionales del registro original. Las reglas son título recortado de 4 a 80 caracteres, descripción de hasta 200, categoría definida y prioridad obligatoria. Se puede cambiar también el estado. La prioridad, el estado y las categorías no dependen de DTO.

## Sincronización y duplicados

- WorkManager conserva el trabajo pendiente y espera conectividad. Se programa al iniciar la app y tras cada mutación local.
- Una cadena única APPEND_OR_REPLACE serializa trabajos. El Mutex del repositorio también serializa disparos manuales y del Worker.
- PUT utiliza `/recordatorios/{id}` y `Idempotency-Key`, con token persistente por mutación. Un reintento reutiliza el token; el servicio tiene claves únicas para registros y operaciones.
- El servicio confirma operación y respuesta en una transacción SQLite. Si la respuesta se pierde tras aceptar el cambio, el reintento devuelve el resultado anterior y no crea otra operación.
- La confirmación local compara el token enviado con el actual. Una respuesta antigua no limpia una edición nueva. Se vuelve a consultar la cola para incluir cambios hechos durante el envío.
- Los DTO de descarga se validan y mapean antes de una transacción Room. Los cambios locales pendientes y las lápidas no se sobrescriben.
- Si falla la planificación después de guardar en Room, el guardado sigue siendo exitoso: se comunica que hace falta sincronizar manualmente. Así se evita recrear un registro por un error del planificador.

El contrato es de un servicio de laboratorio con última escritura aceptada por id; no implementa resolución multiusuario por vectores de versión ni autenticación.

## Errores controlados

| Situación | Tratamiento |
| --- | --- |
| 2xx con DTO válido | Mapear y confirmar en Room; Flow actualiza la UI |
| 400/otros 4xx | Solicitud rechazada; pendiente conservado; revisar datos/configuración |
| 408, 429, 5xx | Fallo recuperable; backoff y reintento |
| Timeout | Pendiente y misma clave de operación al reintentar |
| Sin conexión / servicio inaccesible | Room sigue disponible; cola conservada |
| DTO o JSON inválido | No incorporar respuesta; conservar local |
| SQLite / escritura local fallida | No informar éxito; error recuperable sin borrar datos |
| DataStore corrupto / enum desconocido | Predeterminados; Room permanece separado |

Opciones > Sincronizar ahora permite un intento manual. Cada tarjeta y el detalle muestran Pendiente, Reintentar o Sincronizado; la barra comunica el resultado general. Opciones también conserva los escenarios visuales de la Actividad 2 sin borrar Room.

## Servicio simulado

Escucha solo en localhost. Guarda registros y claves de idempotencia en `.localdata/inkagenda.sqlite3`, conservados al reiniciar el servidor.

```sh
python3 server/demo_server.py --port 8765 --db .localdata/inkagenda.sqlite3 --control .localdata/control.json
```

Archivo de control opcional: `{"mode":"normal"}`, `{"mode":"http500"}`, `{"mode":"http400"}` o `{"mode":"timeout"}`. En modo timeout, la mutación se confirma antes de demorar la respuesta, para comprobar el reintento idempotente. Los archivos locales no se versionan.

La configuración debug permite HTTP solo para 10.0.2.2, localhost y 127.0.0.1. Para otros destinos utiliza HTTPS. En un dispositivo físico puedes usar `adb reverse tcp:8765 tcp:8765` y BASE_URL `http://127.0.0.1:8765/`, recompilando. No se incluyen credenciales reales.

## Verificación

Se conservan las 21 pruebas de las actividades anteriores. La suite instrumentada comprueba Room/Flow, base en disco al reabrir, filtros y preferencias, recuperación de corrupción, errores HTTP/DTO, respuesta perdida, sincronizaciones concurrentes, edición durante envío y eliminación sin resurrección. Las cuatro pruebas HTTP del servidor verifican idempotencia, claves conflictivas, actualización/eliminación y solicitudes inválidas. El informe adjunto registra los resultados finales y las capturas reales.

## Referencias

- https://developer.android.com/topic/architecture/data-layer/offline-first
- https://developer.android.com/training/data-storage/room
- https://developer.android.com/codelabs/android-preferences-datastore
- https://square.github.io/retrofit/
