package com.focusisle.timer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.focusisle.timer.data.PomodoroPlan
import com.focusisle.timer.domain.TimeFormat

@Composable
fun PillChip(
    text: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (selected) colors.primary else colors.surfaceVariant.copy(alpha = 0.55f),
        contentColor = if (selected) colors.onPrimary else colors.onSurfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

@Composable
fun TonalAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceVariant.copy(alpha = 0.50f),
        contentColor = if (enabled) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                icon()
                Spacer(Modifier.width(6.dp))
            }
            Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DurationPickerSheet(
    currentSeconds: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var hours by remember { mutableIntStateOf((currentSeconds / 3600).coerceIn(0, 23)) }
    var minutes by remember { mutableIntStateOf(((currentSeconds % 3600) / 60).coerceIn(0, 59)) }
    var seconds by remember { mutableIntStateOf((currentSeconds % 60).coerceIn(0, 59)) }
    val total = hours * 3600 + minutes * 60 + seconds
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            Text("自定义倒计时", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "最长 24 小时，支持精确到秒",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DurationColumn("小时", hours, 0, 23, Modifier.weight(1f)) { hours = it }
                DurationColumn("分钟", minutes, 0, 59, Modifier.weight(1f)) { minutes = it }
                DurationColumn("秒", seconds, 0, 59, Modifier.weight(1f)) { seconds = it }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = TimeFormat.clock(total * 1000L),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = if (total > 0) colors.primary else colors.error,
            )
            Text(
                text = if (total > 0) "确认后可在主界面开始" else "倒计时时长不能为 0",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { onConfirm(total) },
                enabled = total > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(18.dp),
            ) {
                Text("使用这个时长", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun DurationColumn(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    modifier: Modifier = Modifier,
    onChange: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceVariant.copy(alpha = 0.38f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.3f)),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Text(
                value.toString().padStart(2, '0'),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(
                    onClick = { onChange((value - 1).coerceAtLeast(min)) },
                    enabled = value > min,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "减少$label")
                }
                FilledTonalIconButton(
                    onClick = { onChange((value + 1).coerceAtMost(max)) },
                    enabled = value < max,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "增加$label")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PomodoroConfigSheet(
    initialPlan: PomodoroPlan,
    onDismiss: () -> Unit,
    onConfirm: (PomodoroPlan) -> Unit,
) {
    var focusMinutes by remember { mutableIntStateOf((initialPlan.focusMs / 60_000L).toInt().coerceIn(1, 180)) }
    var shortBreakMinutes by remember { mutableIntStateOf((initialPlan.shortBreakMs / 60_000L).toInt().coerceIn(1, 180)) }
    var longBreakMinutes by remember { mutableIntStateOf((initialPlan.longBreakMs / 60_000L).toInt().coerceIn(1, 180)) }
    var rounds by remember { mutableIntStateOf(initialPlan.roundsBeforeLongBreak.coerceIn(1, 10)) }
    var autoStartBreaks by remember { mutableStateOf(initialPlan.autoStartBreaks) }
    var autoStartFocus by remember { mutableStateOf(initialPlan.autoStartFocus) }
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            Text("番茄钟节奏", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "修改后的节奏从下一次开始的番茄钟生效，不会打断当前计时。",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            MaterialStepperRow("专注时长", focusMinutes, 1, 180, "分钟") { focusMinutes = it }
            MaterialStepperRow("短休息", shortBreakMinutes, 1, 180, "分钟") { shortBreakMinutes = it }
            MaterialStepperRow("长休息", longBreakMinutes, 1, 180, "分钟") { longBreakMinutes = it }
            MaterialStepperRow("长休前专注轮数", rounds, 1, 10, "轮") { rounds = it }
            Spacer(Modifier.height(6.dp))
            ToggleRow(
                title = "自动开始休息",
                subtitle = "专注结束后直接开始短休息或长休息",
                checked = autoStartBreaks,
                onCheckedChange = { autoStartBreaks = it },
            )
            ToggleRow(
                title = "自动开始下一轮专注",
                subtitle = "休息结束后直接进入下一轮专注",
                checked = autoStartFocus,
                onCheckedChange = { autoStartFocus = it },
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    onConfirm(
                        PomodoroPlan(
                            focusMs = focusMinutes * 60_000L,
                            shortBreakMs = shortBreakMinutes * 60_000L,
                            longBreakMs = longBreakMinutes * 60_000L,
                            roundsBeforeLongBreak = rounds,
                            autoStartBreaks = autoStartBreaks,
                            autoStartFocus = autoStartFocus,
                        ),
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(18.dp),
            ) {
                Text("保存节奏", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
fun MaterialStepperRow(
    title: String,
    value: Int,
    min: Int,
    max: Int,
    unit: String,
    onChange: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        FilledTonalIconButton(
            onClick = { onChange((value - 1).coerceAtLeast(min)) },
            enabled = value > min,
            modifier = Modifier.size(36.dp),
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = "减少$title")
        }
        Text(
            text = "$value $unit",
            modifier = Modifier.width(88.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = colors.onSurface,
        )
        FilledTonalIconButton(
            onClick = { onChange((value + 1).coerceAtMost(max)) },
            enabled = value < max,
            modifier = Modifier.size(36.dp),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "增加$title")
        }
    }
}

@Composable
fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun SettingCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = colors.surface.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
        content = content,
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 6.dp, top = 18.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}
