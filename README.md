# InkAgenda · Actividad 4

Aplicación Android para organizar recordatorios de un estudio de tatuajes. Versión candidata **4.0-rc1**, `versionCode=4`, variante `release`, paquete `cl.inkagenda`. Evoluciona el mismo proyecto de las actividades 1–3.

## Arquitectura

Compose → ViewModel/StateFlow → RecordatorioRepository → Room por cuenta → cola de sincronización → Firebase Authentication + Cloud Firestore. Compose observa exclusivamente flujos derivados de Room. Las operaciones Firebase están en la capa `data`; no se llama al SDK desde Composables.

`SesionFirebase` representa la identidad, carga y errores de acceso. Cada sesión tiene su propio ViewModelStore y NavHost; al cerrar sesión se descartan. El repositorio anterior comprueba su vigencia y el UID antes de escribir o sincronizar. Una base Room distinta por SHA-256 del UID impide reutilizar filas de otra cuenta. La base antigua `inkagenda.db` de Actividad 3 no se atribuye automáticamente a ninguna persona.

La caché local de cada cuenta permanece en el almacenamiento privado de Android para recuperar sus cambios pendientes al volver a entrar. No está cifrada a nivel de aplicación: la protección local es el sandbox del sistema y `allowBackup=false`. No se promete protección frente a un dispositivo rooteado. DataStore sólo conserva tema, orden y filtro de completados. La contraseña vive únicamente en memoria del formulario, se borra al enviar, y nunca se guarda con rememberSaveable. El SDK administra su propia sesión; no se copian tokens a preferencias propias. Una sesión inválida se cierra al comprobarla al volver a primer plano; una falla de red permite continuar offline.

## Firebase real

Proyecto `inkagenda-113f8`, plan Spark, Firestore Standard `(default)` en `southamerica-west1` (Santiago). Proveedor correo/contraseña habilitado. Sin Analytics, Gemini ni servicios de pago habilitados por esta entrega.

La configuración pública del cliente está en `app/src/main/res/values/firebase.xml`, equivalente a los recursos que genera el plugin Google Services. Los identificadores se obtuvieron de la consola del proyecto. No incluye claves de servicio ni privilegios administrativos. El cliente web «InkAgenda validación» se usa para pruebas independientes de las reglas.

Ruta de datos: `users/{uid}/reminders/{id}`. UUID estable, operación local UUID y confirmación compare-and-set. Room confirma sólo después del ACK de Firestore. Alta y edición hacen `set` sobre el mismo documento. Las bajas replican `eliminado=true`; las lápidas permiten retirar el registro en otro dispositivo sin perder una baja pendiente.

WorkManager usa conectividad, reintento exponencial y una cadena por UID. Al entrar se recupera la cola y al guardar se programa otra sincronización. El botón Sincronizar permite refrescar datos de otro dispositivo. La política ante ediciones concurrentes entre dispositivos es **última escritura aceptada por Firestore**; no se implementa fusión de campos. Una modificación local pendiente tiene prioridad al descargar. La caché del SDK Firestore es sólo de memoria: la cola durable y la UI dependen de Room.

`firestore.rules` permite leer/escribir exclusivamente bajo el UID autenticado, valida los campos básicos y deniega cualquier otra ruta. Las bajas físicas del cliente se rechazan. Las mismas reglas se publicaron en la consola. Para desplegarlas nuevamente con la CLI oficial autenticada: `firebase deploy --only firestore:rules --project inkagenda-113f8`.

El servidor HTTP y las clases Retrofit de Actividad 3 se conservan para sus pruebas de regresión; la aplicación de Actividad 4 sincroniza con Firestore. Debug permite HTTP sólo en los hosts locales declarados en su manifest para MockWebServer. Release usa la política HTTPS predeterminada y no contiene esa excepción. No hacen falta flavors: hay un único backend cloud y pruebas separadas por variante/runner.

## Compilación y firma

Requisitos: JDK 17, SDK Android 35, acceso a repositorios Maven. Configurar `sdk.dir` en `local.properties` (archivo local excluido). Ejecutar `sh gradlew testDebugUnitTest assembleDebug` o `sh gradlew connectedDebugAndroidTest` con un emulador.

Para release, definir `INKAGENDA_SIGNING_PROPERTIES` con la ruta absoluta de un archivo **privado y externo al repositorio**, con `storeFile`, `storePassword`, `keyAlias` y `keyPassword`. Luego:

```sh
sh gradlew assembleRelease bundleRelease
```

Sin esa variable, Gradle genera release sin firma; no es el artefacto entregado. La entrega se compiló con firma RSA 3072. El almacén y sus credenciales no forman parte del ZIP ni del repositorio. Respaldarlos de forma segura para conservar la capacidad de actualizar la app.

Salidas: `app/build/outputs/apk/release/app-release.apk` y `app/build/outputs/bundle/release/app-release.aab`. El APK debe instalarse con su firma de release. Una instalación debug anterior usa otra firma y debe retirarse antes; esto elimina su caché local. No hace falta hacerlo al actualizar otra release firmada con la misma clave.

## Pruebas reproducibles

Las pruebas unitarias cubren modelos y ViewModels. `PersistenciaSyncTest` mantiene la regresión Room/DataStore/cola/errores de Actividad 3 (15 casos). `FirebaseCloudTest` verifica la integración Android real: alta, recuperación en otra base Room vacía, edición/alta offline, reapertura de la base, reconexión, repetición sin duplicados, baja replicada e invalidación del repositorio anterior. Se omite sin credenciales explícitas en el runner. Pasar `cloudEmail` y `cloudPassword` como argumentos de instrumentación desde un archivo privado o un gestor de secretos, sin publicarlos en logs.

En `firebase-tests`, ejecutar `npm install` y `INKAGENDA_TEST_ACCOUNTS=/ruta/privada/cuentas.json npm test`. El archivo debe contener un array con dos objetos `{email,password,uid?}` de **cuentas de ensayo**. Si no tienen UID se registran; nunca usar datos reales. El script comprueba lectura/escritura propia, lectura/escritura/consulta cruzada denegadas y acceso sin sesión denegado. Usa datos ficticios y deja una lápida de ensayo. `INKAGENDA_TEST_OUTPUT` permite elegir el JSON de resultados. No subir ese archivo de credenciales.

El informe y las evidencias de la entrega registran las pruebas del APK release instalado de forma independiente, sus hashes y la correspondencia con el código. No se considera la variante debug como sustituto de esa validación.

## Referencias oficiales

- [Configuración Android](https://firebase.google.com/docs/android/setup)
- [Autenticación con contraseña](https://firebase.google.com/docs/auth/android/password-auth)
- [Reglas y autenticación](https://firebase.google.com/docs/rules/rules-and-auth)
- [Persistencia offline de Firestore](https://firebase.google.com/docs/firestore/manage-data/enable-offline)
