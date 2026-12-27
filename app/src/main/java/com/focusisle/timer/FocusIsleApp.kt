package com.focusisle.timer

import android.app.Application
import com.focusisle.timer.core.TimerController
import com.focusisle.timer.data.DataStoreSnapshotStorage
import com.focusisle.timer.system.AlarmScheduler
import com.focusisle.timer.system.AndroidTimeSource
import com.focusisle.timer.system.AndroidTimerEffects
import com.focusisle.timer.system.NotificationChannels
import com.focusisle.timer.system.NotificationFactory
import com.focusisle.timer.system.OperitBridge
import com.focusisle.timer.system.TimerNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FocusIsleApp : Application() {
    lateinit var container: AppContainer

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotificationChannels.ensureCreated(this)
        container.scope.launch { container.controller.initialize() }
    }
}

class AppContainer(application: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val alarmScheduler = AlarmScheduler(application)
    val notificationFactory = NotificationFactory(application)
    val notifications = TimerNotifications(application)
    val storage = DataStoreSnapshotStorage(application)
    val controller = TimerController(
        storage = storage,
        effects = AndroidTimerEffects(application, alarmScheduler, notifications),
        time = AndroidTimeSource(application),
    )
    val bridge = OperitBridge(application, controller)
}
