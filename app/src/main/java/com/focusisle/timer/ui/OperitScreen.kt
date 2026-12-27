package com.focusisle.timer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focusisle.timer.core.TimerController
import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.TriggerLogEntry
import com.focusisle.timer.data.TriggerStatus
import com.focusisle.timer.system.AppPermissions
import com.focusisle.timer.system.OperitBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val LOG_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")

@Composable
fun OperitScreen(
    controller: TimerController,
    bridge: OperitBridge,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = MaterialTheme.colorScheme
    val settings by controller.settings.collectAsStateWithLifecycle()
    val triggerLog by controller.triggerLog.collectAsStateWithLifecycle()
    val bridgeState by bridge.uiState.collectAsStateWithLifecycle()
    var resumeTick by remember { mutableIntStateOf(0) }
    val operitInstalled = remember(resumeTick, settings.operitPackage) {
        AppPermissions.isPackageInstalled(context, settings.operitPackage)
    }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var editAction by rememberSaveable { mutableStateOf("") }
    var editPackage by rememberSaveable { mutableStateOf("") }
    var editReceiver by rememberSaveable { mutableStateOf("") }
    var portText by rememberSaveable { mutableStateOf(settings.bridgePort.toString()) }
    val nowMs by produceState(System.currentTimeMillis(), bridgeState.pairingCode) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick += 1
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(settings.bridgePort) {
        portText = settings.bridgePort.toString()
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings, announce: String? = null) {
        scope.launch {
            val result = controller.updateSettings(transform)
            if (!result.ok) onMessage(result.message) else if (announce != null) onMessage(announce)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 28.dp),
    ) {
        PageHeader(title = "Operit 联动", onBack = onBack)

        SectionLabel("到点触发工作流")
        SettingCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                ToggleRow(
                    title = "启用到点触发",
                    subtitle = "计时自然结束时，向 Operit 发送一条显式广播。",
                    checked = settings.operitTriggerEnabled,
                    onCheckedChange = { checked -> updateSettings({ it.copy(operitTriggerEnabled = checked) }) },
                )
                OperitDivider()
                ToggleRow(
                    title = "倒计时结束",
                    subtitle = "倒计时自然归零时触发",
                    checked = settings.triggerOnCountdown,
                    onCheckedChange = { checked -> updateSettings({ it.copy(triggerOnCountdown = checked) }) },
                )
                ToggleRow(
                    title = "番茄钟阶段结束",
                    subtitle = "专注、短休息或长休息自然结束时触发",
                    checked = settings.triggerOnPomodoro,
                    onCheckedChange = { checked -> updateSettings({ it.copy(triggerOnPomodoro = checked) }) },
                )
                ToggleRow(
                    title = "计划队列每格结束",
                    subtitle = "计划队列每一格自然结束时触发一次，带队列进度",
                    checked = settings.triggerOnPlan,
                    onCheckedChange = { checked -> updateSettings({ it.copy(triggerOnPlan = checked) }) },
                )
                OperitDivider()
                Text("触发 Action", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                Spacer(Modifier.height(5.dp))
                SelectionContainer {
                    Text(
                        settings.triggerAction,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = colors.onSurface,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TonalAction(
                        text = "复制 Action",
                        onClick = {
                            clipboard.setText(AnnotatedString(settings.triggerAction))
                            onMessage("已复制触发 Action，请粘贴到 Operit 的 Intent 触发器")
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TonalAction(
                        text = if (showAdvanced) "收起高级设置" else "高级设置",
                        onClick = {
                            if (!showAdvanced) {
                                editAction = settings.triggerAction
                                editPackage = settings.operitPackage
                                editReceiver = settings.operitReceiver
                            }
                            showAdvanced = !showAdvanced
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showAdvanced) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = editAction,
                        onValueChange = { editAction = it },
                        label = { Text("触发 Action") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editPackage,
                        onValueChange = { editPackage = it },
                        label = { Text("Operit 包名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editReceiver,
                        onValueChange = { editReceiver = it },
                        label = { Text("工作流接收器类名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    TonalAction(
                        text = "保存高级设置",
                        onClick = {
                            scope.launch {
                                val result = controller.updateSettings {
                                    it.copy(
                                        triggerAction = editAction.trim(),
                                        operitPackage = editPackage.trim(),
                                        operitReceiver = editReceiver.trim(),
                                    )
                                }
                                if (result.ok) {
                                    showAdvanced = false
                                    onMessage("高级设置已保存")
                                } else {
                                    onMessage(result.message)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "修改 Action 后，别忘了在 Operit 工作流里同步改成相同内容。官方版默认包名为 com.ai.assistance.operit，接收器为 .integrations.tasker.WorkflowTaskerReceiver。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (operitInstalled) "已检测到 Operit（${settings.operitPackage}）" else "未检测到 Operit（${settings.operitPackage}）。可以先复制 Action，安装并打开 Operit 后再测试。",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (operitInstalled) colors.primary else colors.secondary,
                )
                Spacer(Modifier.height(10.dp))
                TonalAction(
                    text = "发送测试事件",
                    onClick = {
                        scope.launch {
                            val result = controller.sendTestTrigger()
                            onMessage(result.message)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "怎么用",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "1. 在 Operit 的工作流编辑器里新建工作流，把触发器设为 Intent，Action 填上面这一串。\n" +
                        "2. 在触发器后面接上你到点希望 Operit 自动执行的消息或工具流程。计时岛会显式广播给官方 WorkflowTaskerReceiver，不需要 Operit 界面在前台。\n" +
                        "3. 工作流的 TriggerNode 会输出 JSON，可读取 event、mode、phase、label、duration_seconds、completed_round、finished_at_epoch_ms、late_ms、request_id。\n" +
                        "4. 计划队列的每一步自然结束都会触发一次，event 为 plan_step_completed，mode 与 phase 为 plan，并额外带 plan_label、step_index（从 1 开始）、step_total、step_label、plan_finished（最后一格为 true）。可用它们判断现在叫的是哪一格。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "只有自然结束才会触发；手动结束、跳过和替换计时不会，计划队列用 stop_plan 结束整条队列时也不会。这里显示“已发送”只代表系统接受了显式广播，不代表工作流已经执行成功，结果请看 Operit 的运行记录。被强行停止的 Operit 需要手动重新打开；省电或自启动限制也请在系统设置里放行。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                OperitDivider()
                Text("最近触发记录", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                if (triggerLog.isEmpty()) {
                    Text(
                        "还没有触发记录。到点自然结束或点上面的测试按钮后会出现在这里。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                } else {
                    triggerLog.take(5).forEach { entry -> TriggerLogRow(entry) }
                }
                Spacer(Modifier.height(6.dp))
            }
        }

        SectionLabel("Operit 控制计时岛")
        SettingCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                ToggleRow(
                    title = "启用本机控制桥",
                    subtitle = "开启后计时岛会保持一个低打扰的前台服务，只在本机 127.0.0.1 上监听，供 Operit 工具包控制。关闭后 Operit 不能主动开始或暂停计时。",
                    checked = settings.bridgeEnabled,
                    onCheckedChange = { checked -> updateSettings({ it.copy(bridgeEnabled = checked) }) },
                )
                OperitDivider()
                val statusText = when {
                    !settings.bridgeEnabled -> "控制桥已关闭"
                    bridgeState.serverRunning -> "控制桥运行中 · http://127.0.0.1:${bridgeState.boundPort ?: settings.bridgePort}"
                    !bridgeState.error.isNullOrBlank() -> bridgeState.error ?: ""
                    else -> "控制桥启动中…"
                }
                Text(
                    statusText,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = when {
                        !settings.bridgeEnabled -> colors.onSurfaceVariant
                        bridgeState.serverRunning -> colors.primary
                        else -> colors.secondary
                    },
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { next -> portText = next.filter { it.isDigit() }.take(5) },
                        label = { Text("监听端口") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TonalAction(
                        text = "应用端口",
                        onClick = {
                            val port = portText.toIntOrNull()
                            if (port == null) {
                                onMessage("端口必须是整数")
                            } else {
                                scope.launch {
                                    val result = controller.updateSettings { it.copy(bridgePort = port) }
                                    if (result.ok) {
                                        onMessage("端口已设为 $port；如果修改了端口，请在 Operit 中重新配对或更新端口")
                                    } else {
                                        onMessage(result.message)
                                    }
                                }
                            }
                        },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "默认端口 48621。配对成功后，Operit 工具包会记住实际端口与令牌；修改端口会重启控制桥并使旧配对码失效。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                OperitDivider()
                if (bridgeState.hasToken) {
                    Text(
                        "已配对：${bridgeState.pairedClient ?: "Operit"}",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.primary,
                    )
                    Spacer(Modifier.height(6.dp))
                    TonalAction(
                        text = "撤销配对令牌",
                        onClick = {
                            bridge.revokePairing()
                            onMessage("配对令牌已撤销，Operit 需要重新配对")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "撤销后，已配对的 ToolPkg 立即无法查询或控制计时岛；需要重新生成配对码才能再次接入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "尚未配对",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.secondary,
                    )
                }
                Spacer(Modifier.height(12.dp))
                val code = bridgeState.pairingCode
                val expiresAt = bridgeState.pairingExpiresAtMs
                val remainingMs = if (expiresAt != null) (expiresAt - nowMs).coerceAtLeast(0L) else 0L
                val secondsLeft = (remainingMs + 999L) / 1000L
                if (code != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = colors.primaryContainer.copy(alpha = 0.65f),
                        contentColor = colors.onPrimaryContainer,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                "本次配对码",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onPrimaryContainer.copy(alpha = 0.75f),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                code.chunked(4).joinToString(" "),
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 2.sp,
                                ),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (secondsLeft > 0) {
                                    "约 ${secondsLeft / 60} 分 ${secondsLeft % 60} 秒内有效 · 仅可使用一次"
                                } else {
                                    "配对码已过期，请重新生成"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (secondsLeft > 0) colors.onPrimaryContainer else colors.error,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TonalAction(
                        text = "复制配对码",
                        enabled = code != null && secondsLeft > 0,
                        onClick = {
                            if (code != null) {
                                clipboard.setText(AnnotatedString(code))
                                onMessage("配对码已复制")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TonalAction(
                        text = if (code == null) "生成配对码" else "重新生成",
                        enabled = settings.bridgeEnabled && bridgeState.serverRunning,
                        onClick = {
                            if (bridge.requestPairingCode()) {
                                onMessage("新的配对码已生成，有效期 5 分钟")
                            } else {
                                onMessage("控制桥尚未启动，请先开启控制桥并稍候再试")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "在 Operit 中先安装配套 ToolPkg（项目 README 的 operit/focusisle-bridge.toolpkg，含 10 个工具），再让 AI 调用 focusisle_pair 工具并填入上面的 8 位配对码。配对成功后令牌只保存在 Operit 工具包的私有目录和本机 Keystore 中，此后可直接查询状态、开始倒计时、番茄钟或计划队列，以及暂停、继续、跳过、停止和结束计划。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "配对码 5 分钟过期，输错 5 次会作废；令牌不会出现在应用日志或通知里。控制桥只监听 127.0.0.1，不接受浏览器跨域请求。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun TriggerLogRow(entry: TriggerLogEntry) {
    val colors = MaterialTheme.colorScheme
    val time = remember(entry.timestampMs) {
        Instant.ofEpochMilli(entry.timestampMs).atZone(ZoneId.systemDefault()).format(LOG_TIME_FORMAT)
    }
    val (statusLabel, statusColor) = when (entry.status) {
        TriggerStatus.SENT -> "已发送" to colors.primary
        TriggerStatus.SENDING -> "发送中" to colors.onSurfaceVariant
        TriggerStatus.SKIPPED_NOT_INSTALLED -> "未安装 Operit" to colors.secondary
        TriggerStatus.SKIPPED_RECEIVER_MISSING -> "未找到接收器" to colors.secondary
        TriggerStatus.FAILED -> "发送失败" to colors.error
        else -> entry.status to colors.onSurfaceVariant
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                entry.summary,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
            Text(
                statusLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = statusColor,
            )
        }
        Text(
            "$time · 请求 ${entry.requestId.take(8)}…",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        if (entry.detail.isNotBlank()) {
            Text(
                entry.detail,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OperitDivider() {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
    )
}
