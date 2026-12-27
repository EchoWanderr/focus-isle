package com.focusisle.timer.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focusisle.timer.BuildConfig
import com.focusisle.timer.core.TimerController
import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.ThemeMode
import com.focusisle.timer.system.BackgroundImageStore
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: AppSettings,
    controller: TimerController,
    onBack: () -> Unit,
    onOpenDisplay: () -> Unit,
    onOpenOperit: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showPlanSheet by remember { mutableStateOf(false) }
    val hasBackgroundImage = BackgroundImageStore.exists(context)
    val backgroundPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val imported = BackgroundImageStore.importImage(context, uri)
                if (imported) {
                    val result = controller.updateSettings {
                        it.copy(
                            backgroundImageEnabled = true,
                            backgroundImageRevision = it.backgroundImageRevision + 1,
                        )
                    }
                    onMessage(if (result.ok) "背景图片已更新" else result.message)
                } else {
                    onMessage("无法读取所选图片，请换一张图片重试")
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 28.dp),
    ) {
        PageHeader(title = "设置", onBack = onBack)
        SectionLabel("番茄钟节奏")
        SettingCard(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .clickable { showPlanSheet = true },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("默认节奏", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "专注 ${(settings.pomodoroPlan.focusMs / 60_000L).toInt()} 分钟 · 短休 ${(settings.pomodoroPlan.shortBreakMs / 60_000L).toInt()} 分钟 · 长休 ${(settings.pomodoroPlan.longBreakMs / 60_000L).toInt()} 分钟",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        "每 ${settings.pomodoroPlan.roundsBeforeLongBreak} 轮专注后长休息",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = "修改", tint = colors.primary)
            }
        }

        SectionLabel("提醒")
        SettingCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                ToggleRow(
                    title = "完成时发出声音",
                    subtitle = "倒计时或专注阶段结束时播放系统通知音",
                    checked = settings.soundEnabled,
                    onCheckedChange = { checked ->
                        scope.launch {
                            val result = controller.updateSettings { it.copy(soundEnabled = checked) }
                            if (!result.ok) onMessage(result.message)
                        }
                    },
                )
                ToggleRow(
                    title = "完成时振动",
                    subtitle = "适合手机静音但希望感知提醒的场景",
                    checked = settings.vibrationEnabled,
                    onCheckedChange = { checked ->
                        scope.launch {
                            val result = controller.updateSettings { it.copy(vibrationEnabled = checked) }
                            if (!result.ok) onMessage(result.message)
                        }
                    },
                )
                Text(
                    "提醒由系统通知渠道播放；如果听不到声音，请在系统设置中检查“完成提醒”渠道。",
                    modifier = Modifier.padding(bottom = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        SectionLabel("屏幕")
        SettingCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                ToggleRow(
                    title = "计时中保持屏幕常亮",
                    subtitle = "计时正在运行且计时岛或锁屏投放页在前台时不自动息屏；暂停、待开始、结束或退出页面后恢复系统息屏。会增加耗电。",
                    checked = settings.keepScreenOn,
                    onCheckedChange = { checked ->
                        scope.launch {
                            val result = controller.updateSettings { it.copy(keepScreenOn = checked) }
                            if (!result.ok) onMessage(result.message)
                        }
                    },
                )
            }
        }

        SectionLabel("外观")
        SettingCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text("主题", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        PillChip(
                            text = mode.displayName,
                            selected = settings.themeMode == mode,
                            onClick = {
                                scope.launch {
                                    val result = controller.updateSettings { it.copy(themeMode = mode) }
                                    if (!result.ok) onMessage(result.message)
                                }
                            },
                        )
                    }
                }
            }
        }

        SettingCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text("自定义背景图片", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        !hasBackgroundImage -> "从手机本地选择一张图片作为计时岛背景，默认仍是海洋蓝渐变。"
                        settings.backgroundImageEnabled -> "已启用本地图片背景；图片只保存在应用私有目录，不会上传。"
                        else -> "已保存背景图片，当前处于关闭状态。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TonalAction(
                        text = if (hasBackgroundImage) "更换图片" else "选择本地图片",
                        onClick = {
                            backgroundPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                    if (hasBackgroundImage) {
                        TonalAction(
                            text = "移除背景",
                            onClick = {
                                scope.launch {
                                    BackgroundImageStore.clear(context)
                                    val result = controller.updateSettings {
                                        it.copy(
                                            backgroundImageEnabled = false,
                                            backgroundImageRevision = it.backgroundImageRevision + 1,
                                        )
                                    }
                                    if (!result.ok) onMessage(result.message) else onMessage("已移除本地背景图片")
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (hasBackgroundImage) {
                    ToggleRow(
                        title = "显示背景图片",
                        subtitle = "主界面、设置页与歌词式锁屏页生效；卡片保留半透明遮罩保证文字可读。",
                        checked = settings.backgroundImageEnabled,
                        onCheckedChange = { checked ->
                            scope.launch {
                                val result = controller.updateSettings {
                                    it.copy(backgroundImageEnabled = checked)
                                }
                                if (!result.ok) onMessage(result.message)
                            }
                        },
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "照片会压缩并复制到应用私有目录，不需要存储权限，也不会上传到网络。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        SectionLabel("更多")
        SettingsLinkCard(
            title = "Operit 联动",
            subtitle = "到点触发工作流、测试事件与本机控制桥配对",
            onClick = onOpenOperit,
        )
        Spacer(Modifier.height(8.dp))
        SettingsLinkCard(
            title = "显示与权限",
            subtitle = "实时更新、顶部胶囊、锁屏投放与通知/闹钟/悬浮窗权限",
            onClick = onOpenDisplay,
        )

        SectionLabel("关于")
        SettingCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = colors.primaryContainer.copy(alpha = 0.8f),
                        contentColor = colors.onPrimaryContainer,
                    ) {
                        Text(
                            "岛",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.size(10.dp))
                    Column {
                        Text("计时岛", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "版本 ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "一个本地的倒计时、番茄钟与计划队列工具。计时数据、设置、背景图片和 Operit 配对令牌只保存在这台手机上；没有账号、云端同步或遥测。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "工程基于 MIT 许可的 FocusTime 构建配置与设计经验；其余实现和原创视觉来自本项目。系统是否展示实时更新、锁屏页面是否被厂商锁屏覆盖，由实际设备决定。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }

    if (showPlanSheet) {
        PomodoroConfigSheet(
            initialPlan = settings.pomodoroPlan,
            onDismiss = { showPlanSheet = false },
            onConfirm = { plan ->
                showPlanSheet = false
                scope.launch {
                    val result = controller.updateSettings { it.copy(pomodoroPlan = plan) }
                    if (!result.ok) onMessage(result.message) else onMessage("番茄钟节奏已保存，下次开始生效")
                }
            },
        )
    }
}

@Composable
private fun SettingsLinkCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SettingCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = "进入", tint = colors.primary)
        }
    }
}

@Composable
fun PageHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Text(
            title,
            modifier = Modifier.padding(start = 14.dp),
            style = MaterialTheme.typography.titleLarge,
        )
    }
}
