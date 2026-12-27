package com.focusisle.timer.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focusisle.timer.core.TimerController
import com.focusisle.timer.data.CapsuleMode
import com.focusisle.timer.data.TimerStatus
import com.focusisle.timer.system.AppPermissions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DisplayScreen(
    controller: TimerController,
    onBack: () -> Unit,
    onOpenLockScreen: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings by controller.settings.collectAsStateWithLifecycle()
    val state by controller.state.collectAsStateWithLifecycle()
    var refresh by remember { mutableIntStateOf(0) }
    val colors = MaterialTheme.colorScheme

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh += 1
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            refresh += 1
        }
    }

    val notificationsAllowed = remember(refresh) { AppPermissions.notificationsAllowed(context) }
    val exactAlarmsAllowed = remember(refresh) { AppPermissions.exactAlarmsAllowed(context) }
    val overlayAllowed = remember(refresh) { AppPermissions.overlayAllowed(context) }
    val batteryUnrestricted = remember(refresh) { AppPermissions.ignoringBatteryOptimizations(context) }
    val liveApi = Build.VERSION.SDK_INT >= 36
    val promotionPermissionDefined = liveApi && remember(refresh) { AppPermissions.promotionPermissionDefined(context) }
    val livePermission = liveApi && remember(refresh) { AppPermissions.liveUpdatesPermissionGranted(context) }
    val promoted = remember(refresh) { AppPermissions.ongoingPromoted(context) }
    val liveStateText = when {
        state.status != TimerStatus.RUNNING -> "没有进行中的计时"
        promoted == true -> "已被系统提升为实时更新"
        promoted == false -> "已请求，但系统暂未提升"
        else -> "尚未检测到进行中通知"
    }
    val capsuleMode = settings.capsuleMode

    fun updateSettings(transform: (com.focusisle.timer.data.AppSettings) -> com.focusisle.timer.data.AppSettings) {
        scope.launch {
            val result = controller.updateSettings(transform)
            if (!result.ok) onMessage(result.message)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 28.dp),
    ) {
        PageHeader(title = "显示与权限", onBack = onBack)

        SectionLabel("实时更新与锁屏通知")
        SettingCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                ToggleRow(
                    title = "尝试使用 Android 实时更新",
                    subtitle = "Android 16+ 会请求把进行中的计时提升为状态栏实时更新和锁屏卡片；是否展示由系统决定。",
                    checked = settings.liveUpdatesEnabled,
                    onCheckedChange = { checked -> updateSettings { it.copy(liveUpdatesEnabled = checked) } },
                )
                InfoDivider()
                InfoRow("系统版本", "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
                InfoRow("公开实时更新 API", if (liveApi) "可用" else "不可用，需要 Android 16")
                InfoRow(
                    "系统实时更新授权",
                    when {
                        !liveApi -> "不适用"
                        !promotionPermissionDefined -> "Android 16.0 无需单独权限"
                        livePermission -> "已允许"
                        else -> "未允许，可在实时更新设置中开启"
                    },
                )
                InfoRow("当前计时通知", liveStateText)
                Text(
                    "国行 HyperOS 的“超级岛”通常还涉及厂商审批或自有模板；本应用不调用私有接口，只用公开 API 尽力请求。系统没有提升时，锁屏仍有常驻计时通知，并可启用下面的顶部胶囊兜底。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TonalAction(
                        text = "实时更新",
                        onClick = { AppPermissions.openLiveUpdatesSettings(context) },
                        modifier = Modifier.weight(1f),
                    )
                    TonalAction(
                        text = "通知设置",
                        onClick = { AppPermissions.openNotificationSettings(context) },
                        modifier = Modifier.weight(1f),
                    )
                    TonalAction(
                        text = "刷新",
                        onClick = { refresh += 1 },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
        }

        SectionLabel("顶部悬浮胶囊")
        SettingCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text("胶囊显示方式", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CapsuleMode.entries.forEach { mode ->
                        PillChip(
                            text = mode.displayName,
                            selected = capsuleMode == mode,
                            onClick = { updateSettings { it.copy(capsuleMode = mode) } },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "自动：系统没有把进行中通知提升为实时更新、并且计时岛不在前台时显示。始终显示：即使系统已提升或在计时岛界面内也显示。关闭：不显示。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "胶囊只显示阶段与剩余时间，点击后回到计时岛。它使用普通悬浮窗，不申请无障碍，因此只覆盖普通应用界面，不能显示在锁屏、息屏显示、状态栏或系统安全界面上。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (overlayAllowed) "悬浮窗权限已允许" else "悬浮窗权限尚未允许，请到下方“关键权限”中开启。",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (overlayAllowed) colors.primary else colors.secondary,
                )
            }
        }

        SectionLabel("歌词式锁屏投放")
        SettingCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text(
                    "把剩余时间做成大字号锁屏页面，像音乐锁屏一样展示当前阶段和下一句提示。它只是同一个计时的另一种显示，不会自动解锁或绕过系统锁屏，也不会阻止屏幕自动熄灭。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                TonalAction(
                    text = "打开锁屏投放页",
                    onClick = onOpenLockScreen,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "系统锁屏还会显示常驻计时通知。如果厂商锁屏覆盖了本页面，请以系统通知为准；这是设备相关行为。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        SectionLabel("关键权限")
        SettingCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
                PermissionRow(
                    title = "通知",
                    subtitle = "常驻计时、锁屏显示和完成提醒",
                    status = if (notificationsAllowed) "已开启" else "未开启",
                    ok = notificationsAllowed,
                    actionLabel = if (notificationsAllowed) "通知设置" else "去开启",
                    onAction = { AppPermissions.openNotificationSettings(context) },
                )
                InfoDivider()
                PermissionRow(
                    title = "精确闹钟",
                    subtitle = "没有它时，锁屏或省电状态下结束时间可能延后；界面会明确提示降级。",
                    status = if (exactAlarmsAllowed) "已授权" else "未授权",
                    ok = exactAlarmsAllowed,
                    actionLabel = if (exactAlarmsAllowed) "系统设置" else "去授权",
                    onAction = { AppPermissions.openExactAlarmSettings(context) },
                )
                InfoDivider()
                PermissionRow(
                    title = "显示在其他应用上层",
                    subtitle = "只用于绘制顶部计时胶囊，不需要无障碍权限",
                    status = if (overlayAllowed) "已允许" else "未允许",
                    ok = overlayAllowed,
                    actionLabel = if (overlayAllowed) "系统设置" else "去允许",
                    onAction = { AppPermissions.openOverlaySettings(context) },
                )
                InfoDivider()
                PermissionRow(
                    title = "电池优化",
                    subtitle = "允许后台运行可降低锁屏、重启或到点时被延迟的概率",
                    status = if (batteryUnrestricted) "不受限制" else "可能受限制",
                    ok = batteryUnrestricted,
                    actionLabel = "查看",
                    onAction = { AppPermissions.openBatterySettings(context) },
                )
            }
        }

        SectionLabel("HyperOS 使用建议")
        SettingCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text(
                    "系统可能在后台回收应用。建议在系统设置里允许计时岛自启动，并把省电策略设为不限制；Operit 也需要自启动和后台运行权限，才能在到点时接收工作流广播。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TonalAction(
                        text = "自启动管理",
                        onClick = { AppPermissions.openAutoStart(context) },
                        modifier = Modifier.weight(1f),
                    )
                    TonalAction(
                        text = "应用详情",
                        onClick = { AppPermissions.openAppDetails(context) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "强行停止应用后，安卓会清除它的闹钟并禁止接收广播，直到你再次手动打开；这是系统限制。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    status: String,
    ok: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (ok) colors.primary else colors.secondary,
                )
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        TextButton(onClick = onAction) {
            Text(actionLabel, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            modifier = Modifier.weight(0.42f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            modifier = Modifier.weight(0.58f),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun InfoDivider() {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
    )
}
