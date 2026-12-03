# InkAgenda — Programación Mobile, Actividad 2

Estudiante: Angelo Pieringer. App Android de recordatorios para un estudio de tatuajes. Proyecto independiente de PowerDrive.

Repositorio: https://github.com/anpieringer/InkAgenda

La Actividad 1 se conserva en el historial, por ejemplo en el commit `d8b3075`. Esta segunda versión mantiene su modelo y validaciones, y agrega listado, creación validada, detalle por identificador, repositorio en memoria y arquitectura de presentación.

## Ejecutar

1. Abrir esta carpeta en Android Studio.
2. Seleccionar JDK 17 para Gradle y disponer de SDK Platform 35.
3. Seleccionar un emulador/dispositivo API 24 o superior y ejecutar `app`.
4. Para compilar y probar desde macOS/Linux: `sh gradlew testDebugUnitTest assembleDebug` con JAVA_HOME apuntando al JDK 17 y ANDROID_HOME al SDK local. Alternativamente ejecutar `chmod +x gradlew` antes de usar `./gradlew`.

No se versionan local.properties, cachés, archivos del IDE ni claves de firma. El APK debug es una versión instalable de desarrollo.

## Organización

- `MainActivity.kt`: entrada Android.
- `InkAgendaApplication.kt`: una instancia del repositorio por proceso, inyectada por interfaz.
- `model/Recordatorio.kt`: modelo original inmutable y validaciones.
- `data/DatosSimulados.kt`: List, Set y Map de la Actividad 1.
- `data/RecordatorioRepository.kt`: interfaz suspend obtenerTodos/obtenerPorId/guardar e implementación en memoria con Mutex, copias defensivas y latencia simulada sin bloqueo.
- `ui/Presentacion.kt`: ListadoViewModel, CreacionViewModel y DetalleViewModel, UiState tipados, eventos, validación y factoría.
- `ui/InkAgenda.kt`: NavHost, tres pantallas y componentes controlados reutilizables con modifier y lambdas.
- `app/src/test/.../RecordatorioTest.kt`: 10 pruebas originales.
- `app/src/test/.../Actividad2Test.kt`: 11 pruebas nuevas para validación, estados, repositorio, guardado, cancelación y detalle.

Cada ViewModel recibe RecordatorioRepository, conserva MutableStateFlow privado y expone StateFlow de solo lectura. Actualiza mediante update y usa viewModelScope para operaciones suspend. Las pantallas observan con collectAsStateWithLifecycle. Los estados excluyentes usan sealed interface y when exhaustivo. El estado visual local de apertura de diálogos permanece en Compose.

## Rutas

| Ruta | Argumento | Función |
| --- | --- | --- |
| listado | ninguno | destino inicial |
| crear | ninguno | formulario |
| detalle/{id} | id: String | consulta al repositorio por identificador |

Solo se transporta el id, codificado con Uri.encode. Guardar, cancelar y volver usan popBackStack. Tras guardar se recarga el listado sin navegar a otra copia. Los componentes reutilizables reciben acciones, nunca NavController.

## Formulario

Título recortado de 4 a 80 caracteres, descripción de hasta 200, categoría dentro de las opciones y prioridad obligatoria. Los errores se comunican por texto, isError y semántica de error; no solo por color. Guardar permanece deshabilitado si es inválido, durante el envío y después del éxito. Los campos se bloquean durante el envío; cancelar sigue disponible y al eliminar el ViewModel se cancela la operación pendiente. Se conserva el borrador ante un error y durante cambios de configuración; no se promete restauración tras muerte del proceso.

## Cómo comprobar los estados

- Listado > Pruebas > Con datos / Carga sostenida / Vacío / Error.
- Carga sostenida permanece hasta elegir otro escenario; la barra y el botón Crear siguen respondiendo.
- Vacío ofrece crear el primer recordatorio. La simulación no borra el repositorio.
- Error ofrece Reintentar, que vuelve a consultar el repositorio real.
- En creación > Pruebas, activar Simular error al guardar y completar el formulario. Se conserva lo escrito tras el fallo. Desactivar el interruptor y guardar para comprobar el éxito.
- Los recordatorios solo viven en memoria durante el proceso. Todavía no hay base de datos, nube, avisos activos ni geolocalización.

## Versiones

versionCode 2, versionName 2.0; AGP 8.7.3; Gradle 8.9; Kotlin/Compose plugin 2.0.21; Compose UI 1.7.5; Material 3 1.3.1; Activity Compose 1.9.3; Navigation Compose 2.8.4; Lifecycle 2.8.7; Coroutines 1.9.0. compileSdk/targetSdk 35, minSdk 24, Java/Kotlin 17.

## Verificación y evidencia

Compilación testDebugUnitTest + assembleDebug correcta. 21 pruebas: cero fallos y errores. Instalación y ejecución verificadas en Pixel_API34 (Android 14/API 34). Evidencias reales de listado, formulario, detalle, vacío, error con reintento y guardado con fallo/reintento.

Pendiente: captura de la estructura general en Android Studio. El control gráfico de esa ventana agota el tiempo de espera. El informe se mantiene como avance hasta incorporar esa captura auténtica.

## Referencias técnicas

- https://developer.android.com/topic/libraries/architecture/coroutines
- https://developer.android.com/develop/ui/compose/state-hoisting
- https://developer.android.com/develop/ui/compose/navigation
