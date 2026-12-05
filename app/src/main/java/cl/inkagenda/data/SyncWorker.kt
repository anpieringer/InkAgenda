package cl.inkagenda.data

import android.content.Context
import androidx.work.*
import cl.inkagenda.InkAgendaApplication
import cl.inkagenda.model.ResultadoSync
import java.util.concurrent.TimeUnit

class SyncWorker(context: Context, parametros: WorkerParameters) : CoroutineWorker(context, parametros) {
    override suspend fun doWork(): Result {
        val app = applicationContext as InkAgendaApplication
        val cuenta = app.sesion.cuenta.value ?: return Result.success()
        if (inputData.getString("uid") != cuenta.uid) return Result.success()
        return when (app.repositorio(cuenta).sincronizar()) {
            ResultadoSync.OK -> Result.success()
            ResultadoSync.REINTENTAR -> Result.retry()
            ResultadoSync.REVISAR -> Result.failure()
        }
    }
}
fun programarSincronizacion(context: Context, uid: String, generacion: Long) {
    val trabajo = OneTimeWorkRequestBuilder<SyncWorker>()
        .setInputData(workDataOf("uid" to uid, "generacion" to generacion))
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
    WorkManager.getInstance(context).enqueueUniqueWork("inkagenda-sync-$uid", ExistingWorkPolicy.APPEND_OR_REPLACE, trabajo)
}
