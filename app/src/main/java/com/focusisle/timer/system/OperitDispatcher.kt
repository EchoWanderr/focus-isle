package com.focusisle.timer.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.focusisle.timer.core.TriggerDispatch
import com.focusisle.timer.core.TriggerDispatchResult
import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.TriggerStatus

object OperitDispatcher {
    suspend fun send(context: Context, dispatch: TriggerDispatch): TriggerDispatchResult {
        val packageManager = context.packageManager
        val isOfficialPackage = dispatch.packageName == AppSettings.DEFAULT_OPERIT_PACKAGE
        if (isOfficialPackage && !isPackageInstalled(packageManager, dispatch.packageName)) {
            return TriggerDispatchResult(TriggerStatus.SKIPPED_NOT_INSTALLED, "未安装 Operit，本次未发送")
        }
        val component = runCatching { ComponentName(dispatch.packageName, dispatch.receiverClass) }.getOrNull()
            ?: return TriggerDispatchResult(TriggerStatus.FAILED, "工作流接收器类名无效")
        if (isOfficialPackage) {
            val exists = runCatching {
                packageManager.getReceiverInfo(component, 0)
            }.isSuccess
            if (!exists) {
                return TriggerDispatchResult(
                    TriggerStatus.SKIPPED_RECEIVER_MISSING,
                    "未找到 Operit 工作流接收器，请确认版本和组件名",
                )
            }
        }
        val intent = Intent(dispatch.action).apply {
            this.component = component
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            dispatch.extras.forEach { (key, value) -> putExtra(key, value) }
        }
        return runCatching {
            context.sendBroadcast(intent)
            TriggerDispatchResult(TriggerStatus.SENT, "已发送给 Operit 的显式工作流接收器")
        }.getOrElse { failure ->
            TriggerDispatchResult(TriggerStatus.FAILED, failure.message?.take(160) ?: "系统拒绝发送广播")
        }
    }

    private fun isPackageInstalled(packageManager: PackageManager, packageName: String): Boolean =
        runCatching { packageManager.getPackageInfo(packageName, 0) }.isSuccess
}
