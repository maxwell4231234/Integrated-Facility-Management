<#
  register-tasks.ps1  注册开机自启与定期维护任务
  ---------------------------------------------------------------------
  注册两个计划任务：
    PM-WSL-Stack    用户登录时启动 WSL + 端口转发（含 30 秒延迟）
    PM-VHDX-Compact 每周日凌晨 3 点检查并压缩 ext4.vhdx（增长不足阈值会自动跳过）

  用法（管理员）：
    powershell -ExecutionPolicy Bypass -File .\register-tasks.ps1
    powershell -ExecutionPolicy Bypass -File .\register-tasks.ps1 -Distro Debian -Port 80
    powershell -ExecutionPolicy Bypass -File .\register-tasks.ps1 -Unregister

  重要限制（WSL2 固有，不是脚本问题）：
    WSL2 只能在「有用户登录会话」时运行，无法像普通 Windows 服务那样
    以 SYSTEM 身份在无人登录时启动。所以机器重启后，必须先有人登录，
    服务才会起来。物业场景建议开自动登录 + 锁屏，别用「注销」。
#>
[CmdletBinding()]
param(
    [string]$Distro = 'Debian',
    [int]   $Port   = 80,
    [string]$CompactTime = '03:00',
    [switch]$Unregister
)

$ErrorActionPreference = 'Stop'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }

function Write-Log([string]$m) { Write-Host $m }

$isAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
    [Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $isAdmin) { Write-Host '[FAIL] 需要管理员权限' -ForegroundColor Red; exit 1 }

$stackTask   = 'PM-WSL-Stack'
$compactTask = 'PM-VHDX-Compact'

if ($Unregister) {
    foreach ($n in @($stackTask, $compactTask)) {
        if (Get-ScheduledTask -TaskName $n -ErrorAction SilentlyContinue) {
            Unregister-ScheduledTask -TaskName $n -Confirm:$false
            Write-Log "[ OK ] 已删除计划任务 $n"
        }
    }
    exit 0
}

$startPs1   = Join-Path $PSScriptRoot 'start-stack.ps1'
$compactPs1 = Join-Path $PSScriptRoot 'compact-vhdx.ps1'
foreach ($f in @($startPs1, $compactPs1)) {
    if (-not (Test-Path $f)) { Write-Host "[FAIL] 缺少脚本：$f" -ForegroundColor Red; exit 1 }
}

$userId = "$env:USERDOMAIN\$env:USERNAME"
$psExe  = "$env:SystemRoot\System32\WindowsPowerShell\v1.0\powershell.exe"

# ---------------------------------------------------------------------
# 任务 1：登录时启动栈
# ---------------------------------------------------------------------
$arg1 = "-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File `"$startPs1`" -Distro $Distro -Port $Port"
$action1 = New-ScheduledTaskAction -Execute $psExe -Argument $arg1

$trigger1 = New-ScheduledTaskTrigger -AtLogOn -User $userId
try { $trigger1.Delay = 'PT30S' } catch { Write-Log '  （当前系统不支持登录延迟，忽略）' }

$principal1 = New-ScheduledTaskPrincipal -UserId $userId -LogonType Interactive -RunLevel Highest
$settings1  = New-ScheduledTaskSettingsSet `
    -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
    -StartWhenAvailable -MultipleInstances IgnoreNew `
    -ExecutionTimeLimit (New-TimeSpan -Minutes 15) `
    -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 1)

Register-ScheduledTask -TaskName $stackTask -Action $action1 -Trigger $trigger1 `
    -Principal $principal1 -Settings $settings1 `
    -Description '登录时拉起 WSL 内服务并重建端口转发（物业工程运维管理系统）' -Force | Out-Null
Write-Log "[ OK ] 已注册 $stackTask（登录后 30 秒执行）"

# ---------------------------------------------------------------------
# 任务 2：每周压缩 vhdx
# ---------------------------------------------------------------------
$arg2 = "-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File `"$compactPs1`" -Distro $Distro -Port $Port"
$action2  = New-ScheduledTaskAction -Execute $psExe -Argument $arg2
$trigger2 = New-ScheduledTaskTrigger -Weekly -DaysOfWeek Sunday -At $CompactTime
$principal2 = New-ScheduledTaskPrincipal -UserId "$env:USERDOMAIN\$env:USERNAME" -LogonType Interactive -RunLevel Highest
$settings2  = New-ScheduledTaskSettingsSet `
    -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
    -StartWhenAvailable -MultipleInstances IgnoreNew `
    -ExecutionTimeLimit (New-TimeSpan -Hours 1)

Register-ScheduledTask -TaskName $compactTask -Action $action2 -Trigger $trigger2 `
    -Principal $principal2 -Settings $settings2 `
    -Description '每周检查并压缩 WSL2 虚拟磁盘（增长不足 2GB 自动跳过）' -Force | Out-Null
Write-Log "[ OK ] 已注册 $compactTask（每周日 $CompactTime）"

# ---------------------------------------------------------------------
Write-Log ''
Write-Log '查看状态：'
Write-Log "  Get-ScheduledTask -TaskName $stackTask | Get-ScheduledTaskInfo"
Write-Log '手动跑一次：'
Write-Log "  Start-ScheduledTask -TaskName $stackTask"
Write-Log '查看日志：'
Write-Log "  Get-Content `$env:LOCALAPPDATA\pm-stack.log -Tail 30"
Write-Log ''
Write-Host '提醒：WSL2 需要用户登录会话才能运行。' -ForegroundColor Yellow
Write-Host '      建议开启自动登录（netplwiz 取消"必须输入密码"）+ 屏幕锁定，' -ForegroundColor Yellow
Write-Host '      这样机器重启后会自己恢复，而不是必须有人去点桌面。' -ForegroundColor Yellow
