<#
  compact-vhdx.ps1  压缩 WSL2 的 ext4.vhdx
  ---------------------------------------------------------------------
  为什么需要：WSL2 的虚拟磁盘只涨不缩。装了 LibreOffice（>1GB）、
  MySQL 数据文件、日志之后，vhdx 会一直变大，即使删了文件空间也不还。
  Windows 11 可以用 wsl --manage --set-sparse，Windows 10 只能手工压。

  用法（管理员）：
    powershell -ExecutionPolicy Bypass -File .\compact-vhdx.ps1
    powershell -ExecutionPolicy Bypass -File .\compact-vhdx.ps1 -VhdxPath "C:\...\ext4.vhdx"
    powershell -ExecutionPolicy Bypass -File .\compact-vhdx.ps1 -Force     # 跳过增长判断，总是压

  注意：执行期间会 wsl --shutdown，所有 WSL 内的服务（含本系统）会中断，
        压缩完成后自动调用 start-stack.ps1 恢复。
#>
[CmdletBinding()]
param(
    [string]$VhdxPath,
    [double]$MinGrowthGB = 2,
    [switch]$Force,
    [string]$Distro = 'Debian',
    [int]   $Port   = 80
)

$ErrorActionPreference = 'Stop'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }

$stateFile = "$env:LOCALAPPDATA\pm-vhdx.json"

function Write-Log([string]$m) { Write-Host "[$(Get-Date -Format 'HH:mm:ss')] $m" }

$isAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
    [Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $isAdmin) { Write-Host '[FAIL] 需要管理员权限' -ForegroundColor Red; exit 1 }

# ---------------------------------------------------------------------
# 定位 vhdx
# ---------------------------------------------------------------------
if (-not $VhdxPath) {
    $found = @(Get-ChildItem "$env:LOCALAPPDATA\Packages" -Filter 'ext4.vhdx' -Recurse -ErrorAction SilentlyContinue)
    if ($found.Count -eq 0) { Write-Host '[FAIL] 找不到 ext4.vhdx' -ForegroundColor Red; exit 1 }
    if ($found.Count -gt 1) {
        Write-Host '找到多个 WSL 磁盘，请用 -VhdxPath 指定：' -ForegroundColor Yellow
        $found | ForEach-Object { Write-Host ("  {0}  ({1:N1} GB)" -f $_.FullName, ($_.Length/1GB)) }
        exit 1
    }
    $VhdxPath = $found[0].FullName
}
if (-not (Test-Path $VhdxPath)) { Write-Host "[FAIL] 文件不存在：$VhdxPath" -ForegroundColor Red; exit 1 }

$sizeBefore = (Get-Item $VhdxPath).Length
Write-Log ("当前大小：{0:N1} GB  {1}" -f ($sizeBefore/1GB), $VhdxPath)

# ---------------------------------------------------------------------
# 增长判断：距上次压缩增长不足 MinGrowthGB 就跳过，避免频繁中断服务
# ---------------------------------------------------------------------
if (-not $Force -and (Test-Path $stateFile)) {
    try {
        $state = Get-Content $stateFile -Raw | ConvertFrom-Json
        $lastBytes = [double]$state.lastBytes
        $grownGB = ($sizeBefore - $lastBytes) / 1GB
        if ($grownGB -lt $MinGrowthGB) {
            Write-Log ("自上次压缩只增长 {0:N2} GB，未达阈值 {1} GB，跳过。要强制压缩加 -Force" -f $grownGB, $MinGrowthGB)
            exit 0
        }
        Write-Log ("自上次压缩增长 {0:N2} GB，开始压缩" -f $grownGB)
    } catch {
        Write-Log '状态文件损坏，直接压缩'
    }
}

# ---------------------------------------------------------------------
# 关闭 WSL 并压缩
# ---------------------------------------------------------------------
Write-Log '关闭 WSL（服务会中断约 1-3 分钟）'
& wsl.exe --shutdown
Start-Sleep -Seconds 5

$tmp = Join-Path $env:TEMP "pm-compact-$([guid]::NewGuid().ToString('N')).txt"
@(
    "select vdisk file=`"$VhdxPath`""
    'attach vdisk readonly'
    'compact vdisk'
    'detach vdisk'
    'exit'
) | Set-Content -Path $tmp -Encoding ASCII

try {
    Write-Log '执行 diskpart compact vdisk（大磁盘可能耗时数分钟）'
    $out = & diskpart.exe /s $tmp 2>&1
    $out | ForEach-Object { Write-Log "  $_" }
} finally {
    Remove-Item $tmp -ErrorAction SilentlyContinue
}

$sizeAfter = (Get-Item $VhdxPath).Length
Write-Log ("压缩后：{0:N1} GB，释放 {1:N2} GB" -f ($sizeAfter/1GB), (($sizeBefore - $sizeAfter)/1GB))

@{
    lastBytes     = $sizeAfter
    lastCompactAt = (Get-Date).ToString('s')
    vhdxPath      = $VhdxPath
} | ConvertTo-Json | Set-Content -Path $stateFile -Encoding UTF8

# ---------------------------------------------------------------------
# 恢复服务
# ---------------------------------------------------------------------
$starter = Join-Path $PSScriptRoot 'start-stack.ps1'
if (Test-Path $starter) {
    Write-Log '恢复服务'
    & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $starter -Distro $Distro -Port $Port
} else {
    Write-Log "压缩完成。请手动执行 start-stack.ps1 恢复服务"
}
