# 真机验证归档记录 · RMX5200（2026-12-15）

> 本文档为 **docs-only** 测试归档，不涉及源码改动。记录本次在 RMX5200 上实际执行的验证、证据与未测项；**环境/授权限制不计为代码缺陷**。
> 状态口径：PASS = 真机实际执行并通过；BLOCKED = 被外部条件阻塞；NOT TESTED = 未实际执行，不虚报 PASS。

## 1. 测试环境

| 项 | 值 |
|---|---|
| 设备型号 | RMX5200（OPPO / 真我系，ColorOS） |
| 系统版本 | Android 16（API 36） |
| Root 方案 | KernelSU（进程上下文 `u:r:ksu:s0`） |
| 被测包名 | `com.aitap.autotappro` |
| 被测版本 | 1.0.3（versionCode 5，debuggable 调试包） |
| 测试日期 | 2026-12-15 |
| 应用进程上下文 | `untrusted_app` |

> 设备序列号等身份信息按隐私要求不记录在本文档。

## 2. 调试 Token 授权测试（PASS · 真机）

通过 `adb shell am broadcast` 向 debug 包的 `DebugControlReceiver` 发送广播，调试口令 extra 名为 `com.aitap.autotappro.extra.AUTH_TOKEN`。

| 用例 | 输入 | 结果 | 证据 |
|---|---|---|---|
| 缺失口令 | 不传 AUTH_TOKEN | 拒绝执行 | 日志：`DEBUG receiver 授权校验失败，拒绝执行（凭据不回显）` |
| 错误口令 | 错误字符串 | 拒绝执行 | 同上拒绝日志 |
| 无口令启动录制 | 无 AUTH_TOKEN 的 `DEBUG_RECORD_START` | 拒绝执行 | 同上拒绝日志 |
| 无口令启动回放 | 无 AUTH_TOKEN 的 `DEBUG_START` | 拒绝执行 | 同上拒绝日志 |
| 正确口令放行 | 私有目录随机 Token | 放行 | `DEBUG_DUMP` / `DEBUG_ADD_TEST` 正常执行 |

**状态一致性核验**：上述 4 次未授权广播之后，用正确口令 `DEBUG_DUMP` 读取基线，仍为 `recording=false points=0` —— 未授权广播**未改动点位、运行状态、录制状态**。

**放行后行为**：正确口令 `DEBUG_ADD_TEST` 加入 2 个测试点，`points=2`；随后用 `DEBUG_DEL_LAST` 复位回 `points=0`，测试点位**未写入磁盘存档**（`files/profiles/` 为空），无残留配置。

## 3. logcat 凭据泄漏检查（PASS · 真机）

- 读取应用私有目录 `files/debug_token.bin`（44 字符 Base64），在 `logcat -s TapFloat` 全量日志中逐串比对：**未出现 Token 明文**。
- 拒绝路径日志为固定文案「授权校验失败，拒绝执行（凭据不回显）」，不含凭据本身；放行路径日志只打印点位、分辨率与通道状态，不打印口令。

## 4. 两条执行通道不可用的具体原因

### 4.1 Root 通道 —— BLOCKED · 环境限制（非代码缺陷）

现象：应用内 Root 探测返回「su 进程启动失败或超时」，未进入任何 `input` 命令执行。

排查结论：

- adb shell 上下文下 `su -c id`、`su 0 id` 均退出码 0，输出 `uid=0(root)`；`input tap` / `input` 子命令在 shell 上下文可执行。
- 但在应用（`untrusted_app`）进程视角下，`/system/bin` 中 `toolbox`、`toybox`、`sh`、`input` 均可见，**唯独 `/system/bin/su` 返回 ENOENT（No such file or directory）**。即 KernelSU 的 su 二进制未对应用进程所在 namespace / 进程上下文可见，应用 `ProcessBuilder("su")` 无法启动进程。
- 该限制来自设备 Root 隐藏机制；应用侧的命令构造、`su -c` → `su 0` 备用形式、退出码/回执处理逻辑未在本机得到触发验证，**不能据此判定为应用缺陷**。

> 结论：Root 通道手势派发保持 **NOT TESTED**。后续需换到一台应用进程可访问 `su` 的已 Root 设备再测。

### 4.2 无障碍通道 —— 已手动授权绑定；普通点击 PASS，其余手势 NOT TESTED

授权后只读确认（未启动回放前）：

- 系统授权列表含本组件 `com.aitap.autotappro/com.aitap.autotappro.service.TapAccessibilityService`，总开关 `accessibility_enabled=1`；
- `dumpsys accessibility` 的 `Bound services` 含 `AutoTapPro`，`ConnectionRecord` 绑定到应用进程；服务持续回传 `TYPE_WINDOW_STATE_CHANGED / TYPE_WINDOW_CONTENT_CHANGED` 事件，说明 `instance` 非空；
- 服务配置 `canPerformGestures=true`、`canRetrieveWindowContent=true`，`dumpsys` 能力位含手势能力。

回放实测（普通点击）：

- Runner 日志 `START runMode=LOOP_UNTIL_STOP cycleCount=1 loopInterval=200ms channel=ACCESSIBILITY`，**正确识别无障碍通道**；
- `dispatchGesture tap` 返回 `started=true`，回调 `onCompleted (x,y)` 多次成功；派发坐标 `(540,1058)`、`(756,1646)` 与配置一致；点间隔等待约 200–245ms（基准 200ms + 随机偏移）。

> 长按、滑动、录制停止、风控急停、音量键急停、横竖屏换算见第 6 节；本轮未构造对应点位或未触发对应场景，保持 NOT TESTED，未将点击链路通过等同于全部手势通过。

## 5. NONE 通道下未派发操作的证据

当两条通道均不可用时，通道解析结果为 `ChannelKind.NONE`：

- Runner 日志：`通道未就绪: 无障碍与 Root 均不可用，请先授权`，运行状态置为 `RunState.Failed`。
- 日志中**没有任何** Root 通道 `input tap` / `input swipe` / `input keyevent` 命令记录，也没有无障碍 `dispatchGesture` 派发记录 —— 通道不可用时未派发任何手势操作，未伪装运行成功。

> 注意：**通道判定逻辑（Resolver / NONE 回执）通过，不等于真正完成了手势派发测试**。两者在本归档中分别记录。

## 6. NOT TESTED 项及原因

| 编号 | 项 | 状态 | 原因 / 证据 |
|---|---|---|---|
| 1 | Root 通道普通点击 / 长按 / 滑动真机派发 | NOT TESTED | KernelSU 对应用进程隐藏 `su`，应用无法启动 Root 进程（见 4.1） |
| 2 | Root 备用命令链路（`su -c` 不兼容 → `su 0`） | NOT TESTED | 主形式在应用侧即无法启动，未进入备用分支 |
| 3 | 无障碍通道普通点击 | **PASS** | 服务绑定后 `channel=ACCESSIBILITY`，`dispatchGesture tap started=true` 且 `onCompleted` 多次成功（见 4.2） |
| 4 | 无障碍通道长按 / 滑动 / 间隔节奏 | NOT TESTED | 调试广播仅支持构造 CLICK 点位，本轮未构造 LONG_PRESS / SWIPE 点位进行真机派发；其 `dispatchSwipe` 与点击同框架，未单独验证 |
| 5 | 录制态面板停止钮点验 | NOT TESTED | 依赖悬浮服务与触摸层进入录制态，本轮未进入录制 |
| 6 | 风控弹窗自动停止真机复验 | NOT TESTED | 未构造真实风控确认框，未触发弹窗监听分支 |
| 7 | 音量下键急停真机拦截 | NOT TESTED | `adb input keyevent` 注入的按键未触达无障碍 `onKeyEvent`（日志无该回调）；该拦截需物理按键在运行态验证，不能以注入方式结果判定通过或失败 |
| 8 | 横竖屏坐标换算真机复验 | NOT TESTED | 本轮未切换横屏比对落点解析坐标 |
| 9 | 云备份 / 设备间迁移（D2D）真机实测 | NOT TESTED | 未触发系统备份与设备间迁移流程 |
| 10 | 历史遗留待办（本轮未处理） | NOT TESTED | 录制面板误触、风控弹窗穿透兜底、三方风控对照、新机落点 y 轴缩放偏移 |

## 7. 待后续补测的前置条件

- **无障碍通道剩余手势**：服务已在本机绑定，普通点击已通过；后续在录制态或点位参数面板构造 LONG_PRESS / SWIPE 点位后，补长按、滑动派发与落点比对；音量键急停需用物理按键在运行态验证；风控停止、录制停止钮、横竖屏换算随对应场景补测。
- **Root 通道**：更换一台应用进程能够访问 `su` 的已 Root 设备后复测。

## 8. v1.0.4 release 真机复测（2026-12-15 续）

环境：在 RMX5200（Android 16）上覆盖安装 v1.0.4（versionCode 6）**release** 包；release 不可调试（`run-as` / 私有目录 shell 均被拒）。

### 8.1 已确证（PASS · 真机 / 产物核验）

| 项 | 结果 | 证据 |
|---|---|---|
| 覆盖安装升级 | PASS | `adb install -r` 成功，由 1.0.3(versionCode 5) 升级到 1.0.4(versionCode 6)，无安装错误 |
| 启动无崩溃 | PASS | 启动后 logcat 无 `FATAL` / `AndroidRuntime`，MainActivity 处于 resumed 前台 |
| 正式包不可调试 | PASS | `dumpsys package` flags=0x0，无 DEBUGGABLE 标志 |
| 无网络权限 | PASS | 打包 Manifest 的 `uses-permission` 仅 `SYSTEM_ALERT_WINDOW`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、动态接收器权限；**无 `INTERNET`** |
| 无调试入口残留 | PASS | release Manifest 未注册 `DebugControlReceiver`；唯一 receiver 为 `androidx.profileinstaller.ProfileInstallReceiver` |
| Release APK 核验 | PASS | 大小 10,502,204 字节；SHA-256 `82d57fb691947bd1534be6ccb20c132fc94e0682a5bf2d79d375901b9ff0302a`；签名 v2，证书与历史 release 一致；下载入口 HTTP 200 |
| 自动化单元测试 | PASS | 8 套件 33 例，0 失败 / 0 错误 / 0 跳过（`test-results/testDebugUnitTest/*.xml`） |

### 8.2 阻塞 / 受限（不计为代码缺陷）

| 编号 | 项 | 状态 | 原因 / 证据 |
|---|---|---|---|
| A1 | 无障碍服务正式绑定 | BLOCKED | ColorOS 在 `force-stop` 后收回无障碍授权；`adb settings put secure enabled_accessibility_services` 仅写入系统在册配置，**未触发真正的 `onServiceConnected` 绑定**，应用进程 `instance=null`，ChannelResolver 判 NONE。需在系统设置确认弹窗手动点「允许」完成绑定后复测 |
| A2 | 无障碍通道手势回归（点击/长按/滑动/间隔/中断/边缘坐标/横竖屏换算/断开重绑） | NOT TESTED | 依赖 A1 完成正式绑定；绑定后须核对完成回调与可观察结果，不能仅凭 `started=true` 判成功 |
| A3 | 急停真机验证（悬浮钮/风控弹窗/物理音量下键/录制态停止/通道切换停止） | NOT TESTED | 依赖 A1；物理音量下键必须真实按键，`adb input keyevent` 注入不计入真机验证 |
| A4 | 录制与回放真机验证（开始/停止/100 步边界/回放中途停止/状态冲突） | NOT TESTED | 依赖 A1；既有 100 步边界单测保留，未退化 |
| A5 | 升级后原有配置 / 数据保留 | 受限观察 | release 非 debuggable，shell 无权读取私有目录，无法做配置文件级比对；覆盖安装默认不清数据，旧配置是否保留需在可调试构建或授权后人工核对 |
| A6 | Root 通道真机派发 | BLOCKED / NOT TESTED | KernelSU 未给本应用授权 su，应用进程视角不可用；与 4.1 同属环境限制，未伪造 Root 真机 PASS |
| A7 | 云备份 / D2D 设备迁移真机恢复 | NOT TESTED | 备份配置层已关闭并经代码核验；系统备份与跨机迁移的实际恢复行为未在真机触发，配置语法不代表迁移成功 |

## 9. v1.0.4 无障碍通道 / 录制真机复测（2026-12-16，RMX5200）

环境：RMX5200（Android 16 / API 36，KernelSU，1080×2352，override density 480 → density 3.0）。本轮先临时安装**诊断 debug 包**（debuggable）以读取进程内静态字段与回调；诊断用临时日志仅加在 `ChannelResolver`，复测结束后已还原，与远端 main 对应 blob 哈希一致（`6eec20bf1c4549dfb145dc846b032e250f869b45`），未进入 release。复测完成后已卸载 debug、重装 v1.0.4 正式 release。

### 9.1 已确证（PASS · debug 真机日志 / 界面证据）

| 项 | 结果 | 证据 |
|---|---|---|
| 无障碍通道普通点击 | PASS | `dispatchGesture tap (540,1176) duration=50ms` → `returned started=true` → `tap onCompleted (540,1176)` 完成回调；非仅 `started=true`；循环间隔约 206–240ms，节奏生效 |
| 无障碍通道长按 | PASS | LONG_PRESS 点位 `tap duration=400ms` → `started=true` → `onCompleted`，完成回调在约 402ms 后返回，与长按时长吻合 |
| 无障碍通道滑动 | PASS | `dispatchGesture swipe (540,1176)->(540,1176) duration=50ms` → `started=true` → `swipe onCompleted`；起终点为默认重叠中心，未拖拽改端 |
| 通道解析判定 | PASS | `ChannelResolver` 实测 `a11y instance 非空`、`final kind=ACCESSIBILITY rootOk=false`；Runner 启动时再次解析，不依赖界面副标 |
| 运行中面板停止（急停之一） | PASS | 运行态点启停钮后协程被取消（`StandaloneCoroutine was cancelled`），停止瞬间在途手势回调完成后，数秒内无新派发；界面状态正确回到「空闲」 |
| 录制开始 / 停止 / 存点 | PASS | 进入录制态后捕获 3 次点击：`(540,1500)`、`(300,900)`、`(700,1700)`，坐标与注入一致；每次穿透回放 `CLICK -> Completed`；停止后录制捕获层恢复不可触摸，点位 3/100 |
| 正式包换回与启动 | PASS | 卸载 debug 后重装 v1.0.4 release（versionCode 6，10,502,204 字节，SHA-256 见 8.1）；启动无 `FATAL` / `AndroidRuntime`；无 `INTERNET`、未注册 `DebugControlReceiver`、非 debuggable |

### 9.2 观察到的现象 / 待办（不计为阻断性缺陷）

| 编号 | 项 | 状态 | 说明 |
|---|---|---|---|
| B1 | 主界面通道副标并发回写竞态 | 观察项 | 多个 `refreshChannelStatus` 协程按完成先后回写，旧的 NONE 探测后完成会覆盖新的 ACCESSIBILITY 文案；Resolver 实测返回 ACCESSIBILITY，Runner 启动时重新解析，**不影响实际派发**，仅界面副标可能短暂残留旧文案 |
| B2 | 未保存点位随面板重开清空 | 设计行为 + 提示 | 录制点位仅在内存，需点「保存」落盘；本轮观察到悬浮面板服务退出后重开点位回到 0。未保存配置不持久化属现有设计，建议在产品文案提示用户录制后及时保存 |
| B3 | 调试接收器 debug 包内未触达 | 待定位 | debug 包 Manifest 已注册 `DebugControlReceiver`，`am broadcast` 投递后 `onReceive` 无日志、私有目录未生成 `debug_token.bin`；未作为加点位 / 驱动 Runner 的手段使用 |
| B4 | 录制态窄条按钮重排 | 观察项 | 录制态隐藏启停 / 编辑钮后按钮纵向重排，固定坐标点击存在误触关闭钮的可能；真实手指按图标位置点按不受影响，adb 坐标操作需按当帧 rect 定位 |

### 9.3 仍未在真机验证（NOT TESTED / BLOCKED，未伪造 PASS）

| 编号 | 项 | 状态 | 原因 |
|---|---|---|---|
| C1 | 物理音量下键急停 | NOT TESTED | 必须真实物理按键在运行态拦截；`adb input keyevent` 注入不触达无障碍 `onKeyEvent`，不计入真机验证 |
| C2 | 边缘 / 多区域落点拖拽、横竖屏坐标换算真机复测 | NOT TESTED | 本轮落点集中在屏幕中心；横屏换算由 `PointCoordsTest` 等单测覆盖，真机未切屏比对 |
| C3 | 服务断开重绑恢复 / 异常退出安全处理 | NOT TESTED | 未强停 / 解绑无障碍服务；强停会被 ColorOS 收回授权，代码层 `onDestroy` 置空实例并回 NONE，未真机强测 |
| C4 | 录制内容整段回放、回放中途停止 | 部分覆盖 | 回放派发复用与手动点位相同的 Runner 遍历路径（已在点击 / 长按 / 滑动场景实证 `onCompleted`）；中途停止复用同一 `ClickRunner.stop()`（已实证取消协程、无新派发）。录制点位整段连续回放未单独跑一轮 |
| C5 | 100 步边界真机 | NOT TESTED | 由既有计数边界单测覆盖，真机未压到上限 |
| C6 | Root 通道应用进程 su 派发 | BLOCKED / NOT TESTED | KernelSU 未给本应用授权 su，应用进程视角不可用；未伪造 Root 真机 PASS |
| C7 | 升级后原有配置 / 数据保留 | 受限观察 | release 非 debuggable，无权读取私有目录做文件级比对 |
| C8 | 云备份 / D2D 设备迁移真机恢复 | NOT TESTED | 同 A7，配置层已关闭并经代码核验，系统级迁移未触发 |

## 10. 音量下键急停真机复测（2026-12-16 二轮，RMX5200）

背景：用户反馈「已给 Root 权限，但音量键急停不能使用」。本轮先定位失效根因，再用真实物理按键实证主路径。

### 10.1 失效根因（证据）

- 初始 `dumpsys accessibility`：`accessibility_enabled=0`、`Bound services:{}`、服务被列入 `Crashed services`。两条按键链路（无障碍 `onKeyEvent`、MediaSession 兜底）都挂在服务实例内，实例未绑定 → 监听无对象。
- 重新授权后复测：`onServiceConnected` 回调，日志 `flags=33`（1 DEFAULT + 32 `FLAG_REQUEST_FILTER_KEY_EVENTS`）、`capabilities=41`、`canPerformGestures=true`、`canRetrieveWindowContent=true`。
- 应用进程 Root 探测：`su -c id` → `uid=0(root) gid=0(root) groups=0(root) context=u:r:ksu:s0`，exit=0，`root=true`；KernelSU 已授权本应用。

### 10.2 物理音量下键急停（PASS · debug 真机日志，两次独立回放）

| 项 | 结果 | 证据 |
|---|---|---|
| 按键分发到 onKeyEvent | PASS | 实体音量下：`onKeyEvent action=0(DOWN) keyCode=25 runnerActive=true`；UP：`action=1 runnerActive=false`。`adb input keyevent` 注入同按键不触达，未作为依据 |
| 命中即停止 Runner | PASS | DOWN 后 `handleStopKey` → `ClickRunner.stop()`，日志「音量下键强制停止」；UP 时 `runnerActive=false` |
| 停止后无排队手势继续派发 | PASS | 停止前处于 `wait 670ms before dispatch#2`，stop 后 `dispatch#2` 未再出现；在途手势回调完成后无新派发 |
| 复测后换回正式包 | PASS | 卸载 debug 重装 v1.0.4 release（versionCode 6，非 debuggable，签名 DN `CN=AutoTapPro, OU=Local, O=Local, L=ZZ, ST=HN, C=CN`，证书 SHA-256 `299bb3beedd7412ef90012ce035f18ded72e64cc10f0bbaf571c4125652b0f5d`）；启动无 `FATAL` / `AndroidRuntime` |

### 10.3 观察项 / 未闭环（不计为阻断性缺陷）

| 编号 | 项 | 状态 | 说明 |
|---|---|---|---|
| B5 | 停止日志来源文案易混淆 | 观察项 | `handleStopKey` 共用「MediaSession 兜底」文案，`onKeyEvent` 主路径命中也打该句；本次成功实际来自 onKeyEvent。属日志标注问题，不影响功能与安全 |
| B6 | 调试接收器触发受限 | 待定位 | ColorOS 上隐式 action 广播不触达接收器，显式 component 才触达；`debug_token.bin` 未落盘（私有目录根可写，写文件异常被 `runCatching` 吞）。release 不注册接收器，不影响正式包 |
| B7 | MediaSession 兜底对音量键未独立验证 | NOT TESTED | 本次 onKeyEvent 已先拦截；按 Android 机制媒体会话只分发媒体按钮，音量键通常不走该回调，兜底对 VOLUME_DOWN 天然不可靠 |
| B8 | Root 通道 + 无障碍未绑定的急停缺口 | 待评估 | 若走 Root 通道且无障碍服务未绑定，音量键监听无实例；当前 AUTO 优先无障碍且已绑定，暂不触发 |
| C6 更新 | Root 通道应用进程 su 探测 | 探测 PASS / 派发 NOT TESTED | 本轮探测 `uid=0`（ksu），Root 通道手势派发未单独跑一轮 |

### 10.4 本轮未在真机复测（沿用 9.3 状态）

C2 边缘 / 横竖屏换算、C3 断开重绑 / 异常退出、C4 整段回放 / 中途停止、C5 100 步边界、C7 升级数据保留文件级比对、C8 云备份 / D2D 迁移，本轮均未触及。

### 10.5 换包后需用户重新授予

- 卸载重装后应用 uid 变更：无障碍服务授权、KernelSU su 授权需在系统设置 / 授权弹窗重新授予。
- 已存档的「默认配置」随卸载清除，需在 App 内重新录制并保存。
