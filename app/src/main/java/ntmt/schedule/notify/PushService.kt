package ntmt.schedule.notify

import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import ntmt.schedule.data.Prefs
import ntmt.schedule.data.ScheduleNotifyMode

/** Принимает пуш сервера о том, что расписание на сайте изменилось */
class PushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val type = message.data["type"]
        if (type == "test") {
            // Тест сервера тем же путём, что и настоящий пуш (только data, показывает приложение)
            val title = message.data["title"] ?: return
            val st = runBlocking { Prefs(applicationContext).state.first() }
            if (!st.watchesSchedule(ScheduleNotifyMode.Server)) return
            Notify.show(applicationContext, 91, Notify.CH_CHANGE, title, message.data["text"].orEmpty())
            return
        }
        if (type == "update") {
            onUpdatePush(message.data)
            return
        }
        if (type != "schedule") return
        // Пуш сигнализирует о новых данных. Воркер сравнит свою группу с локальным кэшем.
        val req = OneTimeWorkRequestBuilder<ScheduleWorker>()
            .setInputData(workDataOf("reason" to "push"))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && message.priority == RemoteMessage.PRIORITY_HIGH) {
            req.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        WorkManager.getInstance(applicationContext)
            .enqueueUniqueWork("ntmt-push", ExistingWorkPolicy.REPLACE, req.build())
    }

    /** Сервер увидел на GitHub новый выпуск канала. Показываем, только если он новее установленного */
    private fun onUpdatePush(data: Map<String, String>) {
        val app = applicationContext
        if (data["test"] == "1") {
            Notify.showUpdate(app, "Проверка уведомления об обновлении", "Пуши о новых версиях с сервера доходят")
            return
        }
        val code = data["code"]?.toIntOrNull() ?: return
        val prefs = Prefs(app)
        runBlocking {
            val st = prefs.state.first()
            val channel = data["channel"] ?: return@runBlocking
            if (!st.updateNotify || channel != st.updateChannel) {
                Push.syncUpdates(app, st.updateChannel, st.updateNotify)
                return@runBlocking
            }
            if (code <= ntmt.schedule.update.AppUpdate.installedCode(app)) return@runBlocking
            prefs.setAvailableUpdate(code)
            // remind=1: ручное напоминание с сервера, показывается, даже если об этой версии уже сообщали
            if (st.lastNotifiedUpdate != code || data["remind"] == "1") {
                Notify.showUpdate(app, "Доступно обновление", "${data["name"].orEmpty().ifBlank { "Новая версия" }}. Откройте, чтобы скачать.")
                prefs.setLastNotifiedUpdate(code)
            }
        }
    }

    override fun onNewToken(token: String) {
        // Новый токен: подписку на топики нужно повторить
        val st = runBlocking { Prefs(applicationContext).state.first() }
        Push.syncSchedule(st.watchesSchedule(ScheduleNotifyMode.Server))
        Push.syncUpdates(applicationContext, st.updateChannel, st.updateNotify)
    }
}
