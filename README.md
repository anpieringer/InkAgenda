# InkAgenda - Programación Mobile, Actividad 1

Estudiante: Angelo Pieringer. App Android de recordatorios para un estudio de tatuajes.

## Alcance
Pantalla Jetpack Compose + Material 3, datos simulados, filtros por estado y prioridad, categorías únicas y colores por categoría. No implementa todavía formularios, navegación, base de datos, nube, notificaciones ni geolocalización. Los campos opcionales de ubicación y aviso solo modelan futuras funciones. Los filtros se conservan ante recreación de actividad mediante rememberSaveable.

## Abrir y ejecutar
1. Extraer el ZIP y abrir la carpeta InkAgenda desde Android Studio > Open.
2. En Settings > Build, Execution, Deployment > Build Tools > Gradle, seleccionar JDK 17. Hay un OpenJDK 17 instalado en este Mac. No usar el JBR 25 de Android Studio con Gradle 8.9.
3. Instalar o comprobar Android SDK Platform 35 y aceptar la sincronización Gradle.
4. Seleccionar un emulador API 24 o superior (hay Pixel_API34 configurado en este equipo) y ejecutar app.
5. Verificar la lista inicial, filtrar Pendientes y activar Solo prioridad alta: debe aparecer solo Pulir el dragón oriental. Listos + Solo prioridad alta debe mostrar el estado vacío.
6. Ejecutar sh gradlew testDebugUnitTest assembleDebug con JAVA_HOME apuntando al JDK 17.

La ruta del SDK se configura localmente; local.properties no se incluye en la entrega.

## Versiones
AGP 8.7.3; Gradle 8.9; Kotlin y plugin Compose 2.0.21; Compose UI 1.7.5; Material 3 1.3.1; Activity Compose 1.9.3. compileSdk/targetSdk 35; minSdk 24; bytecode Java/Kotlin 17.

## Estructura
- app/src/main/java/cl/inkagenda/MainActivity.kt: punto de entrada Android.
- model/Recordatorio.kt: data classes inmutables, prioridades, estados y validaciones.
- data/DatosSimulados.kt: List de cinco tareas, Set de cuatro categorías y Map de etiquetas/colores.
- ui/InkAgenda.kt: pantalla, filtros y tarjetas Material 3.
- app/src/test/java/cl/inkagenda/RecordatorioTest.kt: diez pruebas unitarias.

## Verificación real — 3 de diciembre de 2026

`./gradlew testDebugUnitTest assembleDebug` terminó con BUILD SUCCESSFUL usando JDK 17. Las 10 pruebas JUnit pasaron, sin errores ni omisiones. Se generó app-debug.apk, se instaló mediante ADB en Pixel_API34 y MainActivity inició con Status: ok. Se capturó la pantalla inicial real.

Durante el arranque inicial del emulador apareció un aviso de System UI sin respuesta. Se seleccionó Esperar y se verificó nuevamente la pantalla, que se mostró correctamente. Logcat no registró errores AndroidRuntime en esa comprobación.

## Repositorio

https://github.com/anpieringer/InkAgenda

## Evidencias pendientes

- Captura de la estructura en Android Studio: su control gráfico agotó el tiempo de espera.
- Incorporar la captura de Android Studio al PDF de avance ya preparado.

## Verificación del repositorio publicado

Se clonó https://github.com/anpieringer/InkAgenda y se ejecutó `sh gradlew testDebugUnitTest assembleDebug` con JDK 17 y el SDK local. Resultado: BUILD SUCCESSFUL; 10 pruebas correctas. El código coincide con el original salvo saltos de línea finales en dos XML. Se comprobaron en el emulador los filtros Pendientes + prioridad alta (un elemento) y Listos + prioridad alta (estado vacío).

En macOS/Linux se puede usar `sh gradlew`, o dar permiso de ejecución con `chmod +x gradlew`.
