# 调试广播授权与本地开发者取 Token 说明

适用范围：仅 **debug 构建**。Release 包不注册 `DebugControlReceiver`，也不包含调试入口。

## 1. 授权模型

- 调试口令（Token）在应用首次启动时由 `SecureRandom` 随机生成（32 字节），Base64 后存入应用私有目录 `files/debug_token.bin`。
- Token **不硬编码**进 Kotlin 源码、`BuildConfig`、APK 资源，也不写入 Logcat / Toast / 异常信息；任何接口都不回显明文。
- `DebugControlReceiver.onReceive` 先做 `BuildConfig.DEBUG` 双保险，再用 `DebugToken.matches(...)` 常量时间比对口令：
  - 缺少口令、口令错误、读取异常 → 一律拒绝，不执行任何控制动作；
  - 仅口令与私有目录凭据一致时才放行。
- 第三方应用不知道 Token，也无法猜测；导出入口只存在于 debuggable 包。

## 2. 本地开发者如何通过已授权 ADB 取 Token

前置条件：设备已开启 USB 调试，当前安装的是 debuggable 的 debug 包。

```bash
# 读取应用私有目录中的调试 Token（run-as 仅对 debuggable 包可用）
adb shell run-as com.aitap.autotappro cat files/debug_token.bin
```

输出即为 Base64 形式的调试口令。注意：

- 不要把该 Token 复制进源码、脚本常量、截图或 issue；
- 卸载应用、清除应用数据后 Token 会重新随机生成；
- 没有 `run-as` 权限（非 debuggable / 正式包）无法读取，也不应读取。

## 3. 通过授权 ADB 发送调试广播

广播口令通过 extra 传入，extra 名固定为：

```
com.aitap.autotappro.extra.AUTH_TOKEN
```

示例（先按上一步取到 `<TOKEN>`）：

```bash
# 启动回放（正确口令）
adb shell am broadcast \
  -a com.aitap.autotappro.DEBUG_START \
  -p com.aitap.autotappro \
  --es com.aitap.autotappro.extra.AUTH_TOKEN "<TOKEN>"

# 停止回放
adb shell am broadcast \
  -a com.aitap.autotappro.DEBUG_STOP \
  -p com.aitap.autotappro \
  --es com.aitap.autotappro.extra.AUTH_TOKEN "<TOKEN>"

# 开始 / 停止录制
adb shell am broadcast -a com.aitap.autotappro.DEBUG_RECORD_START -p com.aitap.autotappro --es com.aitap.autotappro.extra.AUTH_TOKEN "<TOKEN>"
adb shell am broadcast -a com.aitap.autotappro.DEBUG_RECORD_STOP  -p com.aitap.autotappro --es com.aitap.autotappro.extra.AUTH_TOKEN "<TOKEN>"
```

## 4. 授权三态验证（真机 / Instrumentation）

可重复脚本见仓库 `scripts/verify_debug_auth.ps1`，覆盖：

1. **缺失口令拒绝**：广播不带 `AUTH_TOKEN`，接收器应拒绝，日志出现「授权校验失败，凭据不回显」，点位 / 运行 / 录制状态不变；
2. **错误口令拒绝**：传入错误字符串，同样拒绝，状态不变；
3. **正确口令放行**：传入私有目录 Token，接收器正常执行对应动作；
4. **日志不泄露 Token**：过滤 logcat，确认任何日志行都不含 Token 明文。

> 测试口径：纯 JVM 单测只覆盖常量时间比对（缺失 / 空 / 错误 / 正确 / 长度不符）。
> 「未授权广播不得改变点位、运行、录制状态」与「日志不输出 Token」属于 Android Framework / 真机行为，
> 必须在真机或 Instrumentation 环境执行上述脚本核验；在未实际执行前，这两项记 **NOT TESTED**，不得标记 PASS。

## 5. Release 边界

- Release 构建的合并 Manifest 中不存在 `DebugControlReceiver`；
- Release 包不可调试（非 debuggable）；
- 历史公开 Release 上的旧 debug APK 属于待清理附件，处置见本轮交付清单，需单独批准。
