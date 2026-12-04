package cl.inkagenda.data

import android.content.Context
import androidx.work.*
import cl.inkagenda.InkAgendaApplication
import cl.inkagenda.model.ResultadoSync
import java.util.concurrent.TimeUnit

class SyncWorker(context: Context, parametros: WorkerParameters) : CoroutineWorker(context, parametros) {
    override suspend fun doWork(): Result = when ((applicationContext as InkAgendaApplication).repository.sincronizar()) {
        ResultadoSync.OK -> Result.success()
        ResultadoSync.REINTENTAR -> Result.retry()
        ResultadoSync.REVISAR -> Result.failure()
    }
}
fun programarSincronizacion(context: Context) {
    val trabajo = OneTimeWorkRequestBuilder<SyncWorker>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
    // Cadena única: los eventos concurrentes quedan serializados y no se pierde un cambio final.
    WorkManager.getInstance(context).enqueueUniqueWork("inkagenda-sync", ExistingWorkPolicy.APPEND_OR_REPLACE, trabajo)
}
