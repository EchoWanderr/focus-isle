# 计时岛（FocusIsle）

面向 Android 的本地倒计时 / 番茄钟 / 计划队列应用，采用**海洋蓝**配色，支持用**本地图片做背景**和**计时中保持屏幕常亮**；同时保留锁屏常驻通知、歌词式锁屏投放页、顶部悬浮胶囊，以及与官方 **Operit AI** 的双向联动。本项目是独立应用，不是 DSH 插件；所有计时数据、背景图片和配对令牌都留在手机本地。

仓库地址：<https://github.com/EchoWanderr/focus-isle>（MIT 开源）

> 当前交付是 **0.2.2 debug 签名侧载包**。自动化、Android 16 模拟器和若干真机专属边界见文末“验证结果与边界”。

## 0.2.2 新增（2026-12-29）

- **锁屏大界面防误触**：移除锁屏页上的“结束计划 / 结束”按钮，避免把手机放进口袋或锁屏亮屏时误触结束计时。锁屏页现在只保留暂停 / 继续等核心控制，番茄钟的“跳过阶段”仍保留；结束计时请回到计时岛主界面，或使用通知栏上的“结束计划 / 停止”按钮（通知栏未改动）。
- **移除锁屏底部提示小字**：删除锁屏页底部的“按电源键锁屏后仍可显示 · 不会自动解锁设备 · 计时中保持屏幕常亮”，空闲状态下的底部说明小字也一并移除；主按钮和内容区域随可用空间居中排布。
- **Operit ToolPkg 版本同步**：工具包元数据版本更新为 0.2.2，10 个工具及其协议行为保持不变。

## 0.2.1 新增（2026-12-29）

- **通知进度条动起来**：进行中通知的进度条改为按“已计时比例”从空到满动态更新（与主界面圆环、歌词式锁屏页一致），暂停时停在当前进度。Android 16 的 `ProgressStyle` 改为 `setStyledByProgress(true)`，修复原先因 `false` 使整条始终画成实心色块的问题；非 Android 16 或关闭实时更新时，原生 `setProgress` 同样约每秒刷新一次。
- **锁屏大界面免解锁展示**：`LockScreenActivity` 补齐 `setShowWhenLocked` / `setTurnScreenOn`、旧版窗口标志、`android:showWhenLocked` / `android:turnScreenOn`，并改为独立 `taskAffinity` + `singleInstance` + `excludeFromRecents`；新增“亮屏时自动展示锁屏大界面”开关（默认开启）：计时运行、屏幕在锁屏状态亮起时自动尝试把大字号页面放到系统锁屏之上。
- **小米 / HyperOS 锁屏权限适配**：检测 MIUI 私有 AppOps（10020 锁屏显示、10021 后台弹出界面），在“设置 → 显示与权限”显示状态、说明与直达小米“其他权限”的入口；未授权时自动展示会跳过，不会反复弹出一个注定被系统拦下的页面。
- **参考网易云音乐 9.6.48 的静态分析**：借鉴其自定义锁屏 Activity 的 `setShowWhenLocked` + 独立任务 / `singleInstance`、`miui.intent.action.APP_PERM_EDITOR` 跳转；其播放通知用 MediaStyle + MediaSession 由系统渲染锁屏媒体控件，本次只借鉴思路，没有复制其代码或资源。详见下文“参考：网易云音乐 9.6.48 的静态分析”。

## 0.2.0 新增（历史）

- **计划队列**：`start_plan` / `stop_plan`（HTTP API + ToolPkg 工具），一次传入 1–20 步，默认逐格自动推进；每格自然结束单独触发工作流广播并带队列字段；`status` 回报队列进度；支持 `auto_advance=false` 每格停住等 `resume`；主界面显示整条队列、当前格高亮、已完成打勾和完成摘要（可清除）。
- **海洋蓝主题**：浅色 / 深色配色、启动图标、通知、悬浮胶囊与锁屏页统一换色。
- **本地图片背景**：从系统照片选择器选一张图片，压缩并复制到应用私有目录；主界面、设置等页面和歌词式锁屏页都会显示，可更换、开关或移除；不申请存储权限。
- **计时中保持屏幕常亮**：设置中可开启；只在计时运行且计时岛或锁屏投放页处于前台时保持点亮。

## 功能

- **倒计时**：自定义时 / 分 / 秒，1 秒至 24 小时，快捷预设与可编辑名称；支持暂停、继续、停止。
- **番茄钟**：专注、短休息、长休息时长，长休前专注轮数，自动开始休息 / 下一轮专注开关；跳过与结束整个会话。
- **计划队列**：通过 Operit ToolPkg 或本机 HTTP API 创建；最多 20 步，每步 `label + duration_seconds`；支持暂停、继续、整条结束、逐格自动推进或每格停住等“开始下一步”。
- **锁屏倒计时**：进行中常驻通知使用系统倒计时器，公开可见；通知进度条实时反映已计时比例；完成提醒使用独立的高优先级通知，可分别开关声音和振动。
- **实时更新（尽力适配）**：Android 16+ 上请求把进行中通知提升为系统实时更新；只有系统实际提升时才视为成功，不在代码里写死或伪造厂商协议。
- **顶部悬浮胶囊**：系统没有提升或用户选择始终显示时，在其他应用顶部显示自绘圆角胶囊；计划运行时显示“计划 x/y · 时间”。它使用普通悬浮窗，不申请无障碍。
- **歌词式锁屏页**：“锁屏展示”或亮屏自动展示打开原创深色大屏计时页，使用 `showWhenLocked` 叠在系统锁屏之上显示，带当前句 / 下一句、进度条和暂停 / 继续控制按钮；支持计划队列进度与下一步名称，可显示本地背景，并遵循“计时中保持屏幕常亮”设置。锁屏页不提供结束按钮，也没有底部说明小字；番茄钟保留“跳过阶段”。
- **到点唤醒 Operit 工作流**：倒计时、番茄钟阶段或计划队列的每一格自然结束时，向官方 Operit 的 `WorkflowTaskerReceiver` 发送显式广播，携带事件字段。
- **Operit 控制计时岛**：开启控制桥后，在 `127.0.0.1` 提供带配对令牌的本机 HTTP API；配套 ToolPkg 注册 **10 个** AI 工具。
- **外观**：海洋蓝浅色 / 深色主题；可从本地相册选一张图片做背景。
- **屏幕**：可选的“计时中保持屏幕常亮”。
- **能力与权限诊断**：应用内检查通知、精确闹钟、悬浮窗、全屏通知、小米 / HyperOS 锁屏显示与后台弹出界面、电池优化、实时更新授权和当前通知是否被系统提升。

## 截图

| 主界面（海洋蓝） | 计划队列 | 等待继续（`auto_advance=false`） |
| --- | --- | --- |
| ![主界面](docs/screenshots/01-main.png) | ![计划队列](docs/screenshots/03-plan-queue.png) | ![等待继续](docs/screenshots/04-plan-waiting.png) |

| 计划全部完成（可清除） | 通知栏：进行中 + 完成提醒 | 顶部胶囊兜底 |
| --- | --- | --- |
| ![计划完成](docs/screenshots/05-plan-completed.png) | ![通知栏](docs/screenshots/06-notification-plan.png) | ![顶部胶囊](docs/screenshots/07-top-capsule.png) |

| 歌词式锁屏页（仅暂停 / 继续） | 本地图片背景（深色） | 设置：常亮 / 主题 / 背景 |
| --- | --- | --- |
| ![锁屏页](docs/screenshots/08-lockscreen-plan.png) | ![背景图主界面](docs/screenshots/09-background-main.png) | ![设置](docs/screenshots/11-settings.png) |

| 深色设置 + 背景 | Operit 联动（计划触发） | 显示与权限 | 自定义时长 |
| --- | --- | --- | --- |
| ![深色设置](docs/screenshots/10-background-settings.png) | ![Operit 联动](docs/screenshots/12-operit.png) | ![显示与权限](docs/screenshots/13-display.png) | ![自定义时长](docs/screenshots/02-custom-duration.png) |

| 通知进度条动态更新 | 亮屏自动展示锁屏大界面（未解锁，无结束按钮） | 锁屏自动展示与权限设置 |
| --- | --- | --- |
| ![通知进度条](docs/screenshots/14-notification-progress.png) | ![自动展示锁屏大界面](docs/screenshots/15-lockscreen-auto.png) | ![锁屏设置](docs/screenshots/16-display-lockscreen.png) |

截图来自 Android 16 模拟器，背景截图使用了自制的测试渐变图。`15-lockscreen-auto` 是 0.2.2 计时运行中熄屏再亮屏后，应用在系统锁屏之上自动拉起的大界面（此时 `isKeyguardShowing=true`、`mKeyguardOccluded=true`），已不显示结束按钮和底部小字。Pixel / AOSP 的锁屏与国行 HyperOS 外观不同，实际系统界面以设备为准。

## 安装

交付物：

- GitHub Release：<https://github.com/EchoWanderr/focus-isle/releases/tag/v0.2.2>
- APK：Release 附件 `focus-isle-0.2.2-debug.apk`
- 完整压缩包：Release 附件 `focus-isle-0.2.2-complete.zip`（含 APK、ToolPkg、源码、测试、本说明和截图）
- Operit 工具包：仓库内 `operit/focusisle-bridge.toolpkg`（Release 也附了一份）

安装 APK：

```powershell
adb install -r focus-isle-0.2.2-debug.apk
```

没有 adb 时，把 APK 传到手机后通过文件管理器安装，并按系统提示允许“安装未知应用”。最低 Android 8.0（API 26），目标与编译版本为 Android 16（API 36）。这是 debug 签名构建，不用于应用商店发布；升级时保持同一签名即可覆盖安装，旧版本的计时与设置数据会保留。

## 首次使用

1. 打开应用，允许**通知**权限。
2. 在主界面的提示条或“设置 → 显示与权限”中允许**精确闹钟**。没有它时仍可计时，但锁屏或省电状态下结束时间可能明显延后，界面会明确提示。
3. 如需回退胶囊，允许“显示在其他应用上层”。该权限只用于顶部胶囊，不需要无障碍。
4. 可选：在“设置 → 外观 → 自定义背景图片”选择本地图片。
5. 可选：在“设置 → 屏幕”打开“计时中保持屏幕常亮”。
6. 想免解锁看锁屏大界面：在“设置 → 显示与权限 → 歌词式锁屏投放”确认“亮屏时自动展示锁屏大界面”已开启。Android 14+ 建议允许“全屏通知”；允许“显示在其他应用上层”时直接启动更可靠。小米 / HyperOS 还需要在系统“其他权限”中允许“锁屏显示”和“后台弹出界面”。
7. 在 HyperOS 等国产系统上，建议在电池设置中把计时岛设为“不限制”，并允许自启动，避免闹钟和前台服务被系统中断。

## 计划队列（0.2.0 新增）

计划队列由 Operit ToolPkg（`focusisle_start_plan`）或本机 HTTP API（`start_plan`）创建；应用内负责展示当前队列并提供暂停 / 继续 / 开始下一步 / 结束计划 / 清除完成记录。**当前版本没有应用内计划编辑器。**

### 创建与行为

- `steps`：1–20 项，每项是对象 `{"label": "可选名称", "duration_seconds": 整数秒}`；每步时长 1–86400 秒（1 秒至 24 小时），必须为整秒。
- `plan_label`：整条计划名称，可选，默认“计划队列”；`label` / `plan_label` 都会清理换行并截为最多 60 字符；步骤没写名称时默认“步骤 N”。
- `auto_advance`：默认 `true`。每一步**自然**归零后立即切换到下一步（名称、时长、进度、通知同步更新），不停表。
  - 设为 `false` 时，每步自然结束后停在 `ready`（待开始）状态，下一格保持完整时长，等待 `resume`（UI 上的“开始下一步”或 ToolPkg 的 `focusisle_resume`）才开始。
- `trigger_workflow`：默认 `true`；只有每一步**自然结束**才按设置发送工作流广播；手动 `stop` / `stop_plan`、替换计时不会触发。跳过（`skip`）对计划不支持。
- 已有任何计时（运行 / 暂停 / 待开始）时，`start_plan` 默认返回 `busy`；只有显式 `replace=true` 才替换。
- 暂停 / 继续在计划步骤内同样有效：暂停保留剩余时长，继续从剩余时长接着走；`ready` 状态调用 `resume` 会开始整格。
- `stop_plan`：结束整条活动计划（不触发广播）；空闲且保留着“已完成摘要”时清除摘要；空闲且没有计划时幂等成功；当前进行的是非计划计时时返回 `invalid_state`，不会影响它。主界面与通知栏上的“结束计划”按钮结束活动计划（与 `stop` 一样）；锁屏大界面不提供任何结束操作；完成摘要下的“清除记录”与空闲时的 `stop_plan` 等价。
- 全部步骤自然完成后状态回到空闲，但保留队列与完成摘要（最后一步的 `plan_finished=true` 会随广播发出）；摘要保留到点“清除记录”、调用 `stop_plan` 或开始下一个计时为止。
- 单步自然结束的广播事件为 `plan_step_completed`，具体字段见“Operit 联动 A”。

### `status` 的计划字段

活动计划期间 `mode="plan"`、`phase="plan"`、`label` 为当前步骤名称；`remaining_ms` / `total_ms` 为当前步骤的剩余 / 总时长。计划相关字段：

| 字段 | 出现时机 | 含义 |
| --- | --- | --- |
| `plan_label` | 活动计划或保留完成摘要 | 整条计划名称 |
| `step_total` | 活动计划或保留完成摘要 | 总步数 |
| `step_index` | 活动计划（含 `ready` / `paused`） | 当前格序号，从 1 开始；`ready` 时是等待开始的那一格 |
| `step_label` | 活动计划（含 `ready` / `paused`） | 当前格名称 |
| `steps_completed` | 活动计划或保留完成摘要 | 已自然完成的步数（`ready` 时不含等待中的下一格） |
| `next_step_index` / `next_step_label` | 活动计划且当前格之后还有步骤 | 下一格的序号 / 名称；当前是最后一格时省略 |
| `auto_advance` | 活动计划 | 是否逐格自动推进 |
| `plan_completed` | 始终返回布尔值 | 仅当计时空闲且保留“计划自然全部完成”的摘要时为 `true`，其余为 `false` |

自然全部完成后的摘要状态：`status="idle"`、`mode="idle"`、`phase="idle"`、`label=""`、`remaining_ms=0`，返回 `plan_label`、`step_total`、`steps_completed=step_total` 和 `plan_completed=true`；不返回 `step_index` / `step_label` / `next_step_*` / `auto_advance`。非计划计时不返回这些计划字段（`plan_completed=false`）。

### HTTP 示例

```http
POST /v1/command
Authorization: Bearer <token>
Content-Type: application/json

{
  "command": "start_plan",
  "replace": false,
  "args": {
    "plan_label": "今晚专注计划",
    "auto_advance": true,
    "trigger_workflow": true,
    "steps": [
      {"label": "阅读", "duration_seconds": 1500},
      {"label": "写作", "duration_seconds": 1200},
      {"label": "复盘", "duration_seconds": 600}
    ]
  }
}
```

结束整条队列或清除完成摘要：

```json
{"command": "stop_plan", "replace": false, "args": {}}
```

HTTP 中 `duration_seconds` 必须是 JSON 整数（不能是字符串），`auto_advance` / `trigger_workflow` 这类开关必须是 JSON 布尔值；`replace` 位于命令对象顶层。ToolPkg 的 `focusisle_start_plan` 已经帮 AI 做好类型转换。

## Operit 联动 A：到点触发工作流

应用默认使用这些入口，可在应用内“设置 → Operit 联动”修改：

- 包名：`com.ai.assistance.operit`
- 接收器：`.integrations.tasker.WorkflowTaskerReceiver`
- 触发 Action：`com.focusisle.timer.OPERIT_WORKFLOW_TRIGGER`（可在应用内复制）

步骤：

1. 在 Operit 工作流编辑器中新建工作流，添加 **Intent** 触发器，Action 填上面的字符串。
2. 在触发器后接上到点希望 Operit 执行的动作（例如“发送消息给 AI”或调用某个工具）。
3. 在计时岛点击“发送测试事件”，再到 Operit 的工作流运行记录中确认。
4. 正常启动倒计时、番茄钟或计划队列。只有**自然结束**才会发送；手动结束、跳过、替换现有计时不会。计划队列的**每一格**自然结束各发送一次，可通过开关“计划队列每格结束”单独关闭。

工作流的 TriggerNode 会收到以下字符串 extras（同时成为其 JSON 输出字段）：

| 字段 | 含义 |
| --- | --- |
| `event` | `countdown_completed`、`pomodoro_phase_completed`、`plan_step_completed` 或 `test` |
| `mode` | `countdown`、`pomodoro`、`plan` 或 `test` |
| `phase` | `countdown`、`focus`、`short_break`、`long_break`、`plan` 或 `test` |
| `label` | 用户填写的任务名（计划为当前格名称；清理换行并截为最多 60 字符） |
| `duration_seconds` | 刚自然结束的阶段 / 步骤总时长（秒） |
| `completed_round` | 自然完成的累计专注轮数（跳过不计；计划事件为 `0`） |
| `finished_at_epoch_ms` | 结算发生的墙钟时间（毫秒） |
| `late_ms` | 相对本应结束时刻的延迟；关机期间到期的计时会带延迟值 |
| `request_id` | 本次事件的随机唯一 ID，用于在 Operit 运行记录中核对 |
| `plan_label` | 仅计划事件：计划名称 |
| `step_index` | 仅计划事件：刚结束的是第几步，从 1 开始 |
| `step_total` | 仅计划事件：计划总步数 |
| `step_label` | 仅计划事件：刚结束步骤的名称 |
| `plan_finished` | 仅计划事件：`"true"` 表示这是最后一格，`"false"` 表示后面还有 |

**如何理解“已发送”**：应用记录“已发送”只表示系统接受了显式广播，不代表工作流已执行成功；最终结果以 Operit 的运行记录为准。若提示“未安装 Operit”或“未找到接收器”，先安装官方版并手动打开一次。被强行停止的应用（包括 Operit）收不到广播或闹钟，这是 Android 的限制。

**广播触发只在结算事务提交后发一次**；重复闹钟、重复刷新不会重复计数或重复触发。计划队列的每一步也只在自然结束时发送一次。跨进程 / 关机恢复的到期计时会在恢复时结算一次，并带上 `late_ms`。

## Operit 联动 B：让 Operit 控制计时岛

### 1. 启用控制桥并配对

1. 在计时岛“设置 → Operit 联动”打开“启用本机控制桥”。此时会出现低打扰前台通知“计时岛待命中”，并在 `127.0.0.1:48621` 监听（可改端口）。
2. 在 Operit 中导入 `operit/focusisle-bridge.toolpkg`（通过 Operit 的包管理 / 导入包入口；不同版本菜单文字可能略有差异）。
3. 回到计时岛点击“生成配对码”。配对码 8 位、5 分钟有效、只能使用一次，输错 5 次立即作废。
4. 让 Operit 调用 `focusisle_pair`，把配对码交给它（也可以把配对码直接告诉 AI，让它调用工具）。如果端口不是 48621，同时提供 `port` 参数。
5. 配对成功后计时岛显示“已配对：Operit”。令牌只出现在本机 Keystore 保护的存储与 Operit 工具包私有配置目录；应用不会把令牌写进日志或通知，工具返回值也不包含令牌。

要断开时，在应用内点“撤销配对令牌”或关闭控制桥。改端口会重启控制桥并使当前配对码失效。

### 2. 工具列表（10 个）

| 工具 | 作用 |
| --- | --- |
| `focusisle_pair` | 用配对码配对；参数 `code`（必填）、`port`（可选，默认 48621） |
| `focusisle_status` | 查询状态、模式、阶段、名称、剩余时间、完成轮数；计划还返回 `plan_label`、`step_index`、`step_total`、`steps_completed`、`step_label`、`next_step_index`、`next_step_label`、`auto_advance`、`plan_completed` |
| `focusisle_start_countdown` | `duration_seconds`（1–86400，必填）、`label`、`trigger_workflow`、`replace` |
| `focusisle_start_pomodoro` | `focus_minutes`、`short_break_minutes`、`long_break_minutes`、`rounds_before_long_break`、`auto_start_breaks`、`auto_start_focus`、`label`、`trigger_workflow`、`replace` |
| `focusisle_start_plan` | `steps`（1–20 项数组，每项 `label?` + `duration_seconds`）、`plan_label`、`auto_advance`、`trigger_workflow`、`replace` |
| `focusisle_pause` | 暂停；已暂停时幂等 |
| `focusisle_resume` | 继续暂停的计时，或开始 `ready` 的下一阶段 / 计划下一格；运行中幂等 |
| `focusisle_skip` | 跳过番茄钟当前阶段到下一阶段 `ready`，不计完成、不触发工作流；倒计时和计划队列会报不支持 |
| `focusisle_stop` | 停止当前计时（包括计划队列），不触发工作流；空闲时幂等；计划队列优先用 `focusisle_stop_plan` |
| `focusisle_stop_plan` | 结束整条活动计划、清除已完成摘要，不触发工作流；空闲或只有完成摘要时也安全；非计划计时进行中返回 `invalid_state` |

参数类型说明：旧工具的参数在 ToolPkg 元数据中是字符串，时长类可传数字或数字字符串、开关类可传布尔或 `true` / `false` 字符串；`focusisle_start_plan` 的 `steps` 声明为数组（对象数组，也可以传 JSON 字符串），`auto_advance` / `trigger_workflow` / `replace` 声明为布尔值。没有填写时长 / 开关的番茄钟参数使用计时岛当前设置。

**安全替换**：已有计时（运行、暂停或待开始，包括计划）时，`start_*` 默认返回冲突和当前状态；只有设置 `replace=true` 才会替换。工具描述要求 AI 在用户明确同意前不要传 `replace=true`。

### 3. 本机 HTTP API

控制桥只绑定 IPv4 回环 `127.0.0.1`，不支持 CORS，单响应后关闭连接，请求体上限 16 KiB、最多 8 个并发连接；`POST` 必须使用 `Content-Type: application/json`，携带 `Origin` 头的浏览器跨域请求会被拒绝。`/v1/status` 和 `/v1/command` 需要 `Authorization: Bearer <token>`。

```http
POST /v1/pair
{"code":"ABCD2345","client_name":"Operit"}

GET /v1/status
Authorization: Bearer <token>

POST /v1/command
Authorization: Bearer <token>
Content-Type: application/json
{"command":"start_countdown","replace":false,"args":{"duration_seconds":60,"label":"阅读"}}
```

成功响应形如 `{"ok":true,"data":...}`；失败响应形如 `{"ok":false,"error":{"code":"busy","message":"已有计时正在进行"},"data":{...当前状态...}}`。主要 HTTP 状态码：401 未授权、409 状态冲突 / busy、400 参数错误或未知命令、429 配对码错误次数过多、413 请求体过大。

命令：`start_countdown`、`start_pomodoro`、`start_plan`、`pause`、`resume`、`skip`、`stop`、`stop_plan`。状态字段与开关见 `app/src/main/java/com/focusisle/timer/bridge/BridgeContract.kt` 的 `StatusData`，时间均用毫秒 / 墙钟 epoch 毫秒。

开发调试时可把端口转到电脑：

```powershell
adb forward tcp:48621 tcp:48621
```

手机本机运行时不需要 adb；Operit 工具包直接访问回环地址。

### 4. 验证 ToolPkg 脚本（无需安装 Operit 的简化宿主）

仓库带了一个小型测试宿主，用 Node.js（18+）执行真实 ToolPkg JS，并把模拟的 `Tools.Net.http` 转发到 `adb forward` 后的真实控制桥：

```powershell
adb forward tcp:48621 tcp:48621
node tools\test-toolpkg.mjs <刚生成的8位配对码>
```

没有配对码参数时会离线校验 manifest、METADATA（10 个工具及其参数类型）、导出工具和 `start_plan` 的离线参数校验，不发网络请求。带配对码时会额外联调 15 项：原有倒计时 / 番茄钟回归，开始计划、自动推进、停住等 `resume`、完成摘要、`stop_plan`、冲突保护、参数校验和不可达桥提示。

## 外观与屏幕

### 海洋蓝主题

浅色与深色都由 Material 3 配色驱动：主色为海蓝（深色 `#6BD4FF`，浅色 `#00688C`），辅以海泡绿与浅蓝；背景为深海蓝渐变（深色 `#030D17`、浅色 `#F3F9FE`）。启动图标、通知强调色、悬浮胶囊与歌词式锁屏页也同步改为海洋色。主题可在“设置 → 外观 → 主题”选择跟随系统 / 深色 / 浅色。0.2.0 同时修复了深色模式下未显式着色的文字继承黑色的问题。

### 本地图片背景

1. 打开“设置 → 外观 → 自定义背景图片”。
2. 点“选择本地图片”，在系统照片选择器中选一张图片；之后可“更换图片”。
3. 图片会被缩小到最长边不超过 2400 像素、以 JPEG（质量 88）保存到应用私有目录 `filesDir/background_image.jpg`；自动处理 EXIF 方向。若所选文件无法解码，会提示“无法读取所选图片，请换一张图片重试”。
4. 有图后会出现“显示背景图片”开关和“移除背景”按钮；移除会删除私有副本并恢复海洋蓝渐变。

背景图显示在计时岛所有根页面（主界面、设置、显示与权限、Operit 联动）和歌词式锁屏页；卡片保留半透明遮罩，锁屏页使用更深遮罩，以保证文字可读。应用通过系统照片选择器只读取你选中的单张图片，**不申请存储 / 相册权限**，图片不会上传网络。无法解码的文件不会被当作有效背景，会提示重新选择。

### 计时中保持屏幕常亮

在“设置 → 屏幕”打开“计时中保持屏幕常亮”（默认关闭）。开启后：

- 计时正在 `RUNNING` 且计时岛主界面在应用前台时，主窗口设置 `keepScreenOn`（对应窗口标志 `FLAG_KEEP_SCREEN_ON`）。
- 打开“锁屏投放”后，锁屏投放页在前台且计时运行时同样保持点亮。
- 暂停、停在“等待开始”、计时结束，或应用 / 投放页退到后台，窗口不再保持屏幕点亮，恢复系统息屏策略；退出投放页会销毁该窗口。
- 它只在屏幕已经亮着时阻止自动息屏，本身不负责点亮屏幕（锁屏投放页启动时会请求系统点亮一次屏幕以显示页面），手动按电源键仍可正常熄屏；会增加耗电。使用 Android 标准 API，不需要额外权限；标准 Android 8.0+ 系统均可用，无需“系统不支持则跳过”。

## 状态与边界

- **暂停**冻结剩余时长；**继续**以单调时钟重新锚定。系统修改时间不会改变正在运行的剩余时长。
- **自然完成**按顺序进入下一阶段；自动开始关闭时下一阶段为 `ready`，需要再次开始。计划队列同理：`auto_advance=false` 时每步结束后停在 `ready`，调用 `resume` 才开始下一格。
- **跳过**不计完成、不触发工作流、不自动开始下一阶段；跳过番茄钟长休后进入下一轮专注；计划和倒计时不支持跳过。
- **计划结束与替换**：`stop` / `stop_plan` 立即结束并清除活动队列，不触发广播；自然全部完成后保留完成摘要，开始任何新计时或清除记录都会移除摘要；`auto_advance=true` 的自动推进依靠结算后重新排定的系统闹钟，并辅以前台服务在到点时的主动结算。
- **短步骤与 Doze**：`setExactAndAllowWhileIdle` 在非 Doze 状态有每应用约 5 秒一次的系统节流，因此应用让前台服务在到点时刻主动结算（模拟器实测 1 秒步骤可按约 1 秒推进）；如果手机进入深度 Doze 或进程被系统杀死，1–5 秒级的短步骤仍可能被系统延后，长步骤通常不受影响。精确闹钟权限缺失时整体都会降级。
- **关机期间到期**：开机后结算一次，计入完成并在工作流事件里提供 `late_ms`，不会自动开始下一阶段。计划队列若在关机期间整步到期，会按恢复逻辑结算该步（可能留下完成摘要或自动进入下一格）。
- **进程重启**：同一次开机内以单调时钟恢复；重启手机后改用保存的墙钟目标恢复或结算。普通强停后重新打开，活动计时会从保存的状态恢复。
- **强制停止应用**会清除闹钟并阻止接收广播，直到再次手动打开；这是 Android 行为，应用不会尝试绕过。

## 显示能力说明

### 实时更新

应用声明了 `POST_PROMOTED_NOTIFICATIONS`，在 Android 16+ 上对进行中通知使用 `ProgressStyle`、`requestPromotedOngoing` 和 `shortCriticalText`，并在每次发布后读取实际 `FLAG_PROMOTED_ONGOING` 判断是否被系统提升。计划队列每进入下一格都会更新通知标题 / 文案 / 进度与操作按钮（“暂停”“结束计划”）。

通知进度条以 `TimerProgress` 的统一 1000 级刻度表示“已计时比例”：0 为空、1000 为满；主界面圆环、歌词式锁屏页和通知共用同一计算。`ProgressStyle` 使用单段长度 1000 的蓝色段并设置 `setStyledByProgress(true)`，让未计时部分保持未填充外观；`FocusService` 在计时运行中按约 1 秒的节奏（进度桶变化且距上次发布至少 0.9 秒）重新发布通知，因此进度条会随时间推进。暂停、待开始和空闲时保持当前进度，不会继续走。

- Android 16.0（API 36）本身没有单独的 `POST_PROMOTED_NOTIFICATIONS` 运行时权限；Android 16 QPR2（36.1）才定义该权限，并可能要求用户在系统“实时更新”设置中允许本应用。
- **系统决定是否提升**。国行 HyperOS 的“超级岛”通常还需要小米开发者认证、应用上架、场景审核、白名单 / 正式签名，或使用厂商自有模板；本应用不伪造 `miui.focus.param` 等私有数据，也不依赖 Root / Xposed。
- 在本次 AOSP Android 16（API 36）模拟器中，通知已带正确的 `ProgressStyle`、`android.requestPromotedOngoing=true` 和 `shortCriticalText`，但系统没有设置 `FLAG_PROMOTED_ONGOING`，所以自动回退到顶部悬浮胶囊。**系统实时更新的最终外观与是否展示需要在目标 Redmi Turbo 3 上验证。**

### 顶部悬浮胶囊

- 使用 `TYPE_APPLICATION_OVERLAY`，由用户显式授予“显示在其他应用上层”。仅当计时活动且模式为“始终显示”，或“自动”且系统未提升、计时岛不在前台时显示。
- 显示格式：倒计时 / 番茄钟为“阶段 · 剩余时间”；计划为“计划 x/y · 剩余时间”；暂停为“已暂停 · 第 x/y 格 · 剩余时间”，待开始为“第 x/y 格待开始 · 剩余时间”。
- 只覆盖普通应用窗口；不能显示在系统锁屏、息屏显示、状态栏或系统安全界面之上。点击胶囊回到计时岛；进入计时岛后自动模式会隐藏。
- 如果系统不允许绘制悬浮窗，胶囊自动禁用，不影响通知、闹钟和锁屏页。

### 歌词式锁屏页

- 可由通知上的“锁屏展示”、设置页的“打开锁屏投放页”进入，也可由“亮屏时自动展示锁屏大界面”在计时运行且锁屏亮屏时自动尝试打开。Activity 使用 `showWhenLocked` + `turnScreenOn`（旧版本降级为窗口标志），不调用请求解锁设备的方法；不设置常亮**除非**用户开启“计时中保持屏幕常亮”且计时正在运行；不读取通知内容。
- 支持倒计时、番茄钟与计划队列；计划会显示“计划 x/y · 进行中”、当前格名称、“此刻，只走好这一格”和“下一格：名称 · 时长”，待开始时主按钮为“开始下一步”。
- 控制区只保留暂停 / 继续（番茄钟另有“跳过阶段”），**不提供“结束计划 / 结束”按钮**，也没有底部说明小字；结束计时请在主界面或通知栏操作。主按钮在暂停、继续、待开始间切换，布局随可用空间居中。
- 可显示本地背景图；未设置或关闭时使用海洋蓝深色渐变。
- 自动展示的优先级：① 允许“显示在其他应用上层”（`SYSTEM_ALERT_WINDOW`）时，随后台服务直接 `startActivity`；这是 Android 允许的后台启动豁免之一，模拟器实测有效。② 否则，若 Android 14+ 的“全屏通知”权限可用，则发送一条短暂的高优先级通知并附 `fullScreenIntent` 作为兜底。在本次 AOSP 模拟器上，全屏通知在锁屏亮屏场景只表现为可点按的提示，并不自动拉起页面，所以**要让页面自动出现，悬浮窗权限是最可靠的**；没有它时仍可从通知的“锁屏展示”进入。
- 在本次 AOSP Android 16 模拟器上验证了：计时运行中按电源键熄屏再亮屏，系统锁屏显示时应用自动把该页拉到锁屏之上（`adb dumpsys`：`isKeyguardShowing=true`、`mKeyguardOccluded=true`、`topResumedActivity=…LockScreenActivity`），全程没有解锁；再次熄屏 / 亮屏后页面仍在。此前也验证了页面本身叠在系统锁屏之上时可暂停 / 继续同一条计时。
- 该行为依赖厂商锁屏实现。HyperOS 对第三方应用另有“锁屏显示”（AppOps 10020）和“后台弹出界面”（AppOps 10021）开关；未允许时 `setShowWhenLocked` 可能被系统静默忽略。应用在“设置 → 显示与权限”显示这两项的状态并跳转到小米权限编辑页，但**无法绕过系统授权**。如果 HyperOS 仍用系统锁屏覆盖该页，系统常驻通知会继续展示计时；首次进入沉浸模式时 Android 可能显示一次“全屏查看”确认。

### 锁屏通知

- 进行中通知使用无声音、无振动的默认重要性渠道，因此会出现在系统锁屏而不是被折叠进“静默通知”；它在 Pixel/AOSP 锁屏上显示标题、倒计时和进度。它不会响铃。
- 计划进行中通知标题为当前格名称，正文为“计划 x/y 进行中 · 下一步：名称” / 暂停 / 待开始变体。
- 完成提醒使用另外四个渠道（声音+振动 / 仅声音 / 仅振动 / 静音），可分别调整。计划每格自然结束都会提醒；最后一格提示“计划队列完成”。

## 权限与数据

声明的权限：

- `POST_NOTIFICATIONS`：常驻通知、锁屏通知和完成提醒。
- `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`：计时 / 控制桥前台服务。
- `SCHEDULE_EXACT_ALARM`：到点准确结算；未授权时降级并提示。
- `RECEIVE_BOOT_COMPLETED`：重启后恢复计时和控制桥。
- `VIBRATE`：完成提醒渠道振动。
- `INTERNET`：只用于 `127.0.0.1` 回环 HTTP 服务（Android 网络权限同样适用于本机监听）。
- `SYSTEM_ALERT_WINDOW`：顶部胶囊，以及“亮屏自动展示锁屏大界面”时从后台启动锁屏页；可按需授予。
- `POST_PROMOTED_NOTIFICATIONS`：Android 16.1+ 实时更新请求所需，普通权限，是否生效由系统决定。
- `USE_FULL_SCREEN_INTENT`：Android 14+ 的锁屏全屏通知兜底；需要在系统“全屏通知”特殊权限中允许，未允许时不会自动拉起锁屏页。

**没有**存储 / 相册权限、定位、通讯录、短信、无障碍、读取通知、读取使用情况、后台弹窗或小米私有权限。背景图片通过系统照片选择器的单张选择授权读取，随后只保留在应用私有目录。没有账号、云同步、统计 SDK 或遥测。

数据存放：

- 计时、设置、完成统计、触发记录：应用私有 DataStore（`focus_isle_store`）。
- 本地背景图片：应用私有文件 `filesDir/background_image.jpg`（最长边 ≤ 2400，JPEG 质量 88）；“移除背景”会删除它。
- 配对令牌：应用私有 SharedPreferences 中保存 AES-GCM 密文，密钥在 Android Keystore 中不可导出。只在成功输入一次性配对码后签发；撤销 / 轮换即删除。
- Operit ToolPkg 配置目录里的 `focus_isle_bridge_config.json` 保存令牌和端口明文，位于 Operit 的 ToolPkg 私有配置目录；这是本机同一用户内的工具包数据，其他普通应用无法直接读取。
- HTTP 回环仅本机可访问；没有 TLS，因为不离开回环接口。已 Root 或已攻破的设备不在本方案的安全边界内。

## 项目结构

```text
focus-isle/
├─ app/                                  Android 应用（Kotlin / Compose）
│  └─ src/main/java/com/focusisle/timer/
│     ├─ core/                           TimerController 单一命令入口与触发规划
│     ├─ data/                           snapshot 模型、DataStore、序列化
│     ├─ domain/                         TimerEngine 纯状态机、TimeFormat
│     ├─ bridge/                         HTTP 回环服务、配对、协议 DTO（纯 JVM）
│     ├─ system/                         服务、闹钟、通知、胶囊、Keystore、Operit 桥、背景图存储
│     └─ ui/                             主界面、设置、显示与权限、Operit 联动、主题、背景加载
├─ app/src/test/                         38 个 JVM 单元测试
├─ operit/focusisle-bridge/              ToolPkg 源文件（manifest + JS）
├─ operit/focusisle-bridge.toolpkg       可直接导入 Operit 的 ZIP 归档（10 个工具）
├─ tools/test-toolpkg.mjs                ToolPkg 真实脚本测试宿主
├─ docs/screenshots/                     模拟器截图
├─ dist/                                 本地打包产物（发布时作为 GitHub Release 资产，不纳入 Git）
├─ LICENSE
└─ THIRD_PARTY_NOTICES.md
```

## 从源码构建

环境：Windows、JDK 17、Android SDK Platform 36 / Build Tools 36、Git 可选。本仓库的 Gradle Wrapper 8.13 使用可访问的腾讯镜像（`mirrors.cloud.tencent.com/gradle`），网络可直连 official Gradle 时可改回 `services.gradle.org`。

```powershell
$env:JAVA_HOME = "<JDK 17 安装路径>"
$env:ANDROID_HOME = "<Android SDK 安装路径>"
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:Path"
.\gradlew.bat --console=plain testDebugUnitTest lintDebug assembleDebug
```

也可以把 `sdk.dir` 写进本地的 `local.properties`（该文件已在 `.gitignore` 中，不会被提交）。APK 输出在 `app/build/outputs/apk/debug/app-debug.apk`；当前 `versionName` 为 `0.2.2`、`versionCode` 为 4。

重新制作 ToolPkg 归档：`.toolpkg` 是 ZIP，根目录包含 `manifest.json`、`dist/main.js`、`dist/packages/focus_isle.js`；可以使用任意 ZIP 工具，但路径分隔符应是 `/`。

## 参考：网易云音乐 9.6.48 的静态分析（2026-12-29）

用户提供的官方 APK 为 `com.netease.cloudmusic` 9.6.48（versionCode 9006048，targetSdk 33，compileSdk 34，约 136 MB）。本次只做了静态分析：用 `aapt2` 解析 AndroidManifest，用 `dexdump` 和 DEX 字符串搜索查看方法调用；没有运行该 APK，也没有复制其代码、布局或资源。

- **通知栏播放进度 / 锁屏播放控件 → MediaSession + MediaStyle**。其主播放通知构造器使用 `androidx.media.app.NotificationCompat$MediaStyle`，通过 `setMediaSession(MediaSessionCompat.Token)` 绑定 `MediaSessionCompat`，用 `setShowActionsInCompactView` / `setShowCancelButton` 控制折叠操作，并设置 `VISIBILITY_PUBLIC`。播放进度来自 `MediaMetadataCompat` 与 `PlaybackStateCompat.Builder.setState(...)`；系统媒体控件根据会话状态自行显示和插值进度，不需要应用每秒 `notify()`。主播放通知构造路径没有 `setCustomContentView`（`setCustomContentView` 出现在其其他工具 / 通知代码中），即它依赖系统媒体样式而不是自定义 RemoteViews。
- **免解锁的全屏歌词 / 播放页 → 独立的 showWhenLocked Activity**。`com.netease.cloudmusic.activity.LockScreenActivity` 在 SDK≥27 调用 `setShowWhenLocked(true)`；旧版本对其窗口加 `0x480000` 标志（`FLAG_DISMISS_KEYGUARD | FLAG_SHOW_WHEN_LOCKED`）。该 Activity 声明独立 `taskAffinity="com.netease.music.lockscreen.task"`、`excludeFromRecents=true`、`launchMode=singleInstance`（3），内部是歌词视图、封面、进度与自定义播放按钮。另有 `LockScreenCtrlActivity` 和 `LockScreenPermissionDialogActivity` 负责锁屏控制与权限引导。
- **小米 / HyperOS 权限引导**。其代码会启动 `miui.intent.action.APP_PERM_EDITOR`，显式指向 `com.miui.securitycenter/.permcenter.permissions.PermissionsEditorActivity`（`AppPermissionsEditorActivity` 兜底），并携带 `extra_pkgname`；对应系统“其他权限”里的锁屏相关开关。它同时显示权限说明 Activity，而不是假设 `showWhenLocked` 一定会生效。
- **前台服务与媒体集成**。清单包含 `foregroundServiceType=mediaPlayback`（0x2）的 `MainProcessPlayService`、`MediaButtonEventReceiver`，以及 `android.media.browse.MediaBrowserService` 的 intent-filter（UCar 服务）；这是媒体类应用的完整会话链路，不等同于计时器需求。

**借鉴到计时岛的部分**：自绘锁屏页使用 `setShowWhenLocked` + `setTurnScreenOn`，独立 `taskAffinity` / `singleInstance` / `excludeFromRecents`（本次采用，避免被主界面任务或最近任务干扰）；通过 `miui.intent.action.APP_PERM_EDITOR` + `extra_pkgname` 带用户去开启“锁屏显示 / 后台弹出界面”（本次采用）；把“厂商可能拦截”当成一等公民在“显示与权限”里显示状态和解释。

**未采用 MediaStyle / MediaSession 作为计时通知的原因**：系统媒体卡片是“媒体播放”语义，进度通常由 `PlaybackState` 正向外推（已播放时长），并会引入媒体按键、音频焦点、媒体会话生命周期等行为；计时岛需要的是剩余时间、暂停 / 停止以及计时结束广播，不是播放控制。因此计时岛保留计时专用通知，进度条使用 Android 16 的 `ProgressStyle`（`setStyledByProgress(true)`）与原生 `setProgress`，由前台服务按约 1 秒刷新；锁屏大界面则沿用并强化了网易云音乐同类的自绘 `showWhenLocked` Activity 方案，并额外增加了悬浮窗权限下的亮屏自动拉起。

## 验证结果与边界（2026-12-29）

### 已自动验证

- `testDebugUnitTest`：**38 / 38 通过**（含 0.2.1 新增的 `TimerProgressTest`，校验通知 / 锁屏 / 主界面共用的 1000 级进度刻度与边界钳制；以及计划自动推进、停住等 `resume`、摘要清除、步骤校验与冲突、计划广播字段和触发开关等用例）。0.2.2 的锁屏布局改动没有新增 JVM 用例，本次重新运行全套测试。
- `lintDebug`：**0 errors, 26 warnings**（依赖可更新、固定竖屏、commit 写 SharedPreferences、ExifInterface 等非阻塞项）。
- `assembleDebug`：成功生成 **0.2.2** 可安装 APK；`apksigner` 校验通过，签名与 0.2.1 相同（Android Debug，versionCode 4，versionName 0.2.2）。
- ToolPkg：`manifest.json` 版本同步为 **0.2.2**，重新打包的 `.toolpkg` 结构为 `manifest.json`、`dist/main.js`、`dist/packages/focus_isle.js`，离线脚本校验 **2 / 2 通过**；工具脚本与 0.2.1 相同。0.2.1 的完整 **17 项检查**（离线 2 项 + 对真实运行的控制桥联调 15 项）当时已通过，本次未改工具逻辑，也未重复受影响的远端配对联调。

### 已在 Android 16 模拟器（Pixel 6 AOSP，API 36，WHPX）验证

- 0.1.0 → 0.2.0 → 0.2.1 覆盖安装；安装后计时 / 设置 / 配对数据保留（重新打开后活动计时按保存状态恢复）。
- 计划队列：`start_plan` 创建 6 个 1 秒步骤，实测每步约 1 秒自动推进（总约 6.4 秒），名称、时长、进度与下一格同步更新；`auto_advance=false` 时自然结束后停在 `ready`，`resume` 后跑完并留下完成摘要；`stop_plan` 结束活动队列、清除摘要；暂停 / 继续在计划中保持步骤字段；非计划计时下 `stop_plan` 被拒绝。
- 主界面：计划运行时出现“计划”页签；队列卡片显示整条队列、已完成打勾、当前格高亮与“正在计时 / 已暂停 / 等待继续后开始”，全部完成显示“整条队列已完成”和“清除记录”，点击后摘要消失；倒计时 / 番茄钟原有界面回归正常。
- 通知：进行中通知标题为当前格名称、正文为“计划 x/y 进行中 · 下一步：…”，操作为“暂停”“结束计划”；每格自然结束的完成通知与最后一格的“计划队列完成”均出现。
- 顶部胶囊：退到桌面后显示“计划 1/2 · 14:34”，海洋蓝配色正常；系统未提升实时更新时自动回退。
- 歌词式锁屏页：计划文案、下一步名称、暂停 / 结束计划按钮正常；页面在前台且计时运行时窗口带 `KEEP_SCREEN_ON`。
- 海洋蓝主题：浅色与深色主界面、设置、Operit 联动、显示与权限页均已实测；深色下标题与计划名称可读。
- 本地背景图：通过系统照片选择器选图 → 压缩复制到私有目录（实测约 107 KB JPEG）→ 主界面 / 设置 / 锁屏投放页显示；关闭“显示背景图片”后恢复渐变；更换与“移除背景”正常（移除后私有文件消失）。未申请存储权限。
- 计时中保持屏幕常亮：开启后，主界面在 `RUNNING` 时窗口带 `KEEP_SCREEN_ON`，暂停 / 空闲时移除；关闭设置后运行中的窗口也立即移除；重新开启后恢复。锁屏投放页同样验证。
- 控制桥经 `adb forward` 从宿主机真实调用；`status` 返回的计划字段、暂停 / 继续和各类错误与上述一致。
- Android 16.0 上应用确实提交了 `ProgressStyle` + `requestPromotedOngoing=true` 通知；该 AOSP 镜像未把通知标记为 `FLAG_PROMOTED_ONGOING`，自动走了胶囊回退。
- **0.2.1 通知进度条**：60 秒倒计时中，`dumpsys notification --noredact` 看到 `android.template=android.app.Notification$ProgressStyle`、`android.styledByProgress=true`、`progressMax=1000`，`android.progress` 从约 2 秒时的 60 增长到约 7 秒后的 226；关闭实时更新后改走原生进度，约 2 秒时 58、约 8 秒时 209。展开的通知截图中可见已填充部分与未填充轨道。暂停时进度保持不变。
- **0.2.1 锁屏自动展示**：90 秒倒计时运行中按电源键熄屏再亮屏（未解锁），3 秒后 `topResumedActivity` 为 `.LockScreenActivity`，`isKeyguardShowing=true`、`mKeyguardOccluded=true`；页面显示秒数、进度条和暂停 / 结束按钮。再次熄屏 / 亮屏后同一页面仍在。日志显示本次直接启动被系统以 `BAL_ALLOW_SAW_PERMISSION` 放行（悬浮窗权限已授予）。无悬浮窗权限时，测试中全屏通知兜底只显示为锁屏上可点按的通知，而不是自动拉起。
- 0.2.1 的小米 / HyperOS 权限检测与 `miui.intent.action.APP_PERM_EDITOR` 跳转代码已编译通过；AOSP 模拟器不是小米设备，因此不显示小米权限行，真实 HyperOS 上的系统开关和锁屏行为未在本环境实测。

#### 0.2.2 本轮验证（锁屏防误触与移除底部小字）

- **覆盖安装**：从已安装的 0.2.1（versionCode 3）执行 `adb install -r` 覆盖为 0.2.2（versionCode 4）成功，既有计时设置、背景图片与控制桥设置保留（测试用的旧令牌返回 401，随后在应用内重新生成配对码并配对成功）；应用“关于”页面显示“版本 0.2.2”。
- **锁屏控制与防误触**：计时岛控制桥启动 4 步计划（第 2 步“写作”运行）并进入锁屏大界面，UIAutomator 层级显示“计划 2/4 进行中 / 写作 / 此刻，只走好这一格 / 下一格：复盘 · 10:00 / 暂停”，**没有“结束计划”或“结束”文本，也没有底部提示小字**。点击主按钮后状态变为 `paused`、按钮变为“继续”；再点后恢复 `running`，仍是同一步计划。120 秒倒计时运行中点击原 v0.2.1“结束计划”按钮所在位置（屏幕坐标 540, 2110）后，控制桥状态仍为 `running`，剩余时间从 81,675 ms 正常递减到 79,945 ms，确认该位置没有残留可点击操作。
- **番茄钟保留跳过**：启动番茄钟后锁屏页显示“暂停”和“跳过阶段”，没有结束按钮与小字；点击“跳过阶段”后状态按既有逻辑变为 `ready`、阶段 `short_break`。
- **空闲状态**：结束计时后锁屏页显示“这一段结束了 / 回到计时岛，安排下一段倒计时、番茄钟或计划队列 / 打开计时岛”，底部说明小字同样不再显示。
- **自动展示回归**：0.2.2 下运行 120 秒倒计时和计划时，按电源键熄屏再亮屏，均自动把 `.LockScreenActivity` 拉到系统锁屏之上；`dumpsys window` 显示 `isKeyguardShowing=true`、`mKeyguardOccluded=true`，`topResumedActivity` 为该 Activity。截图 `docs/screenshots/08-lockscreen-plan.png` 与 `15-lockscreen-auto.png` 已用 0.2.2 模拟器截图替换，可见画面底部只有“暂停”按钮、没有结束按钮和提示小字。

### 尚未验证 / 需要真机确认

- **Redmi Turbo 3 / 国行 HyperOS 3** 上的实时更新是否会被系统提升、系统锁屏 / 桌面实际外观、自启动与省电策略下的到点精度、后台背景图读取与锁屏页行为。
- “亮屏自动展示锁屏大界面”在 HyperOS 上还需要用户手动允许“锁屏显示”（AppOps 10020）和“后台弹出界面”（AppOps 10021）；不同 HyperOS 版本的 AppOps 编号和权限页入口可能不同，本次只按公开资料和网易云音乐同类入口实现；若 MIUI 私有检查仍拦截，应用会退回通知卡片上的“锁屏展示”手动入口。HyperOS 上真实自动拉起效果需要目标机验证。
- 0.2.2 的锁屏防误触与去小字改动只在 AOSP Android 16 模拟器上运行和截图验证；HyperOS 真机上的实际字体缩放、屏幕比例与系统锁屏叠加效果仍需用户以安装后的 0.2.2 页面为准。
- HyperOS 是否会覆盖歌词式锁屏页；不保证所有 ROM 都像 AOSP 模拟器一样允许该 Activity 位于锁屏之上。系统通知是兜底。
- 实机上官方 Operit 的 WorkflowTaskerReceiver 冷启动、工作流执行及 ToolPkg 在 Operit 内的真实导入 / 调用。官方最新版 `v1.12.2` 的 APK 约 385.5 MB；本次环境直连 GitHub 下载超时，可访问的镜像实测吞吐不足以在会话内完成下载，所以没有把官方 Operit 装进模拟器。已改用真实回环接口 + 真实 ToolPkg 脚本（在模拟宿主中）完成联调，并验证了“测试事件”“未安装 Operit”日志与应用内的显式广播构建代码。`focusisle_start_plan` 的 Operit 参数转换（`array` / `boolean`）依据 Operit 官方 ToolPkg 文档声明，尚未在官方应用内实际调用。
- 官方小米“超级岛”接入未实现；它需要企业开发者资质、上架、场景审核、白名单 / 正式签名。Android 16 QPR2 的实时更新授权与真实系统侧边胶囊外观也需目标机验证。
- 锁屏大屏页不能显示在息屏显示（AOD）上；只有开启“计时中保持屏幕常亮”且计时正在运行、页面在前台时才会保持点亮，手动按电源键仍会熄屏；它不会解锁设备，系统安全限制优先。
- 极短计划步骤（1–5 秒）在深度 Doze 或进程被强杀时可能被系统延后；实际长步骤不受“5 秒节流”影响。EMUI / HyperOS 等系统若额外限制后台前台服务，也可能影响逐格推进。
- 对网易云音乐 9.6.48 的结论来自静态分析，未在真机运行该 APK 验证其锁屏行为；计时岛只借鉴接口和交互思路，未复制其资源或业务代码。

## 许可与参考

- 本项目代码：MIT，见 [LICENSE](LICENSE)。
- Gradle Wrapper 与 Android 构建配置参考了 MIT 许可的 FocusTime，其许可全文保存在 `LICENSE-FocusTime-MIT.txt`，详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
- 设计调研参考了 Stanza（GPL-3.0）、FocusTime（MIT）、live-updates-compat（Apache-2.0）与 Operit 官方公开文档；除明确保留的 FocusTime 构建配置 / 许可外，没有复制这些项目的业务代码。
