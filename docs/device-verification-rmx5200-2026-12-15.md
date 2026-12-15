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
