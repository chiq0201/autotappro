#Requires -Version 5.1
<#
.SYNOPSIS
    真机 debug 包调试广播授权三态验证脚本（可重复执行）。

.DESCRIPTION
    覆盖：缺失口令拒绝 / 错误口令拒绝 / 正确口令放行 / 日志不泄露 Token。
    前置条件：已连接一台开启 USB 调试的设备，安装的是 debuggable 的 debug 包。
    注意：本脚本必须在真机或可运行 Android Framework 的环境执行；未实际运行前，
    对应验收项记 NOT TESTED，不得标记 PASS。

.PARAMETER Package
    应用包名，默认 com.aitap.autotappro。

.PARAMETER Serial
    可选 adb 设备序列号；多设备连接时指定。

.PARAMETER Adb
    adb 可执行文件路径，默认在 PATH 中查找。

.EXAMPLE
    .\verify_debug_auth.ps1
    .\verify_debug_auth.ps1 -Serial 3B15AE0158K00000
#>
param(
    [string]$Package = "com.aitap.autotappro",
    [string]$Serial = "",
    [string]$Adb = "adb"
)

$ErrorActionPreference = "Stop"
$ExtraAuth = "com.aitap.autotappro.extra.AUTH_TOKEN"
$ActionAddTest = "com.aitap.autotappro.DEBUG_ADD_TEST"
$Tag = "TapFloat"

function Invoke-Adb([string[]]$Arguments) {
    $cmd = @()
    if ($Serial) { $cmd += @("-s", $Serial) }
    & $Adb @cmd @Arguments
}

function Send-Broadcast([string]$Action, [string]$Token) {
    $args = @("shell", "am", "broadcast", "-a", $Action, "-p", $Package)
    if ($null -ne $Token) { $args += @("--es", $ExtraAuth, $Token) }
    Invoke-Adb $args | Out-Null
}

function Get-Logcat() {
    $args = @("logcat", "-d", "-s", $Tag)
    Invoke-Adb $args
}

# 0. 设备与包可用性检查
$devices = Invoke-Adb @("devices") | Out-String
if ($LASTEXITCODE -ne 0 -or $devices -notmatch "device\b") {
    Write-Host "未检测到在线设备。请连接真机并开启 USB 调试后再运行。" -ForegroundColor Red
    exit 1
}

# 1. 从私有目录读取 Token（run-as 仅 debuggable 包可用）
$tokenRaw = (Invoke-Adb @("shell", "run-as", $Package, "cat", "files/debug_token.bin") | Out-String).Trim()
if ([string]::IsNullOrWhiteSpace($tokenRaw)) {
    Write-Host "未能读取调试 Token：请确认安装的是 debuggable debug 包。" -ForegroundColor Red
    exit 1
}
$token = $tokenRaw

# 2. 清空日志，发送「缺失口令」广播
Invoke-Adb @("logcat", "-c") | Out-Null
Send-Broadcast $ActionAddTest $null
Start-Sleep -Milliseconds 500
$logNoAuth = (Get-Logcat | Out-String)

# 3. 清空日志，发送「错误口令」广播
Invoke-Adb @("logcat", "-c") | Out-Null
Send-Broadcast $ActionAddTest "wrong-token-0000"
Start-Sleep -Milliseconds 500
$logBadAuth = (Get-Logcat | Out-String)

# 4. 清空日志，发送「正确口令」广播
Invoke-Adb @("logcat", "-c") | Out-Null
Send-Broadcast $ActionAddTest $token
Start-Sleep -Milliseconds 500
$logGoodAuth = (Get-Logcat | Out-String)

# 5. 合并全量日志，检查是否泄露 Token 明文
$allLog = "$logNoAuth`n$logBadAuth`n$logGoodAuth"

$results = @()
$results += [pscustomobject]@{
    Item = "缺失口令被拒绝"
    Pass = $logNoAuth -match "授权校验失败"
}
$results += [pscustomobject]@{
    Item = "错误口令被拒绝"
    Pass = $logBadAuth -match "授权校验失败"
}
$results += [pscustomobject]@{
    Item = "正确口令未被当作失败"
    Pass = ($logGoodAuth -notmatch "授权校验失败")
}
$results += [pscustomobject]@{
    Item = "日志未泄露 Token 明文"
    Pass = ($allLog -notmatch [regex]::Escape($token))
}

$results | ForEach-Object {
    $color = if ($_.Pass) { "Green" } else { "Red" }
    $status = if ($_.Pass) { "PASS" } else { "FAIL" }
    Write-Host ("[{0}] {1}" -f $status, $_.Item) -ForegroundColor $color
}

if ($results.Where({ -not $_.Pass }).Count -gt 0) { exit 1 }
Write-Host "全部授权检查通过。" -ForegroundColor Green
