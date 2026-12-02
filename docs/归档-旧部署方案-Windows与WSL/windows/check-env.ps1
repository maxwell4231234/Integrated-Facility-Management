<#
  check-env.ps1  部署环境体检（只读，不改任何配置）
  用法（建议管理员）：
    powershell -ExecutionPolicy Bypass -File .\check-env.ps1
    powershell -ExecutionPolicy Bypass -File .\check-env.ps1 -Distro Debian -Port 80
#>
[CmdletBinding()]
param(
    [string]$Distro = 'Debian',
    [int]   $Port   = 80
)

$ErrorActionPreference = 'Continue'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }

function Head([string]$t) {
    Write-Host ''
    Write-Host "== $t ==" -ForegroundColor Cyan
}
function Ok([string]$t)   { Write-Host "[ OK ] $t" -ForegroundColor Green }
function Bad([string]$t)  { Write-Host "[ !! ] $t" -ForegroundColor Yellow }
function Info([string]$t) { Write-Host "       $t" -ForegroundColor DarkGray }

function Invoke-Wsl {
    param([string]$Cmd)
    $out = & wsl.exe -d $Distro -u root -e sh -c $Cmd 2>$null
    if ($null -eq $out) { return '' }
    return (($out -join "`n") -replace "`0", '').Trim()
}

Head 'Windows'
$os = Get-CimInstance Win32_OperatingSystem
Info "系统：$($os.Caption)  Build $($os.BuildNumber)"
Info "内存：$([math]::Round($os.TotalVisibleMemorySize/1MB,1)) GB"
$isAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
    [Security.Principal.WindowsBuiltInRole]::Administrator)
if ($isAdmin) { Ok '当前为管理员权限' } else { Bad '非管理员权限，部分检查会失败（建议以管理员重跑）' }

Head 'WSL 版本'
$wslVer = (& wsl.exe --version 2>&1) -join "`n"
if ($LASTEXITCODE -eq 0 -and $wslVer -notmatch '无效|invalid|不是') {
    Ok '已安装 Microsoft Store 版 WSL 2.x'
    Info (($wslVer -split "`n" | Select-Object -First 4) -join ' | ')
    Info '结论：systemd=true 可用，[boot] command 也可用'
} else {
    Bad '系统自带的老版 WSL（无 --version 选项），这是 LTSC 的常见情况'
    Info '结论：systemd 不可用，必须用 /etc/wsl.conf 的 [boot] command 拉起服务'
    Info '       install.sh 会自动判别并写入对应配置'
}

Head 'WSL 发行版'
$list = (& wsl.exe -l -v 2>&1) -join "`n"
if ($list -match [regex]::Escape($Distro)) {
    Ok "发行版 $Distro 存在"
    Info ($list -replace "`0", '' -replace "`r", '')
} else {
    Bad "未找到发行版 $Distro，现有列表："
    Info ($list -replace "`0", '' -replace "`r", '')
    Info '改发行版名：-Distro <名称>；或先安装：wsl --install -d Debian'
}

Head 'WSL 内部状态'
$sysd = Invoke-Wsl 'test -d /run/systemd/system && echo yes || echo no'
if ($sysd -eq 'yes') { Ok 'WSL 内 systemd 已运行' } else { Bad 'WSL 内无 systemd（服务靠 [boot] command 或手工启动）' }

$ip = Invoke-Wsl 'hostname -I'
if ($ip) { Ok "WSL IP：$ip" } else { Bad '取不到 WSL IP（发行版未启动？）' }

$ports = Invoke-Wsl "ss -ltn 2>/dev/null | grep -E ':(80|8080)\b'"
if ($ports) { Ok "端口监听：`n$ports" } else { Bad 'WSL 内 80 / 8080 都没有监听' }

foreach ($t in @(
    @{ n='Java';    c='java -version 2>&1 | head -1' },
    @{ n='nginx';   c='nginx -v 2>&1' },
    @{ n='MySQL';   c='mysql --version 2>/dev/null || echo 未安装' },
    @{ n='soffice'; c='soffice --version 2>/dev/null | head -1 || echo 未安装' },
    @{ n='应用进程'; c='pgrep -af pm-server.jar || echo 未运行' }
)) {
    $v = Invoke-Wsl $t.c
    if ($v -match '未安装|未运行') { Bad "$($t.n)：$v" } else { Ok "$($t.n)：$v" }
}

Head '端口转发'
$pp = (& netsh interface portproxy show v4tov4 2>&1) -join "`n"
Info ($pp -replace "`0", '')
$hasRule = $pp -match "0\.0\.0\.0\s+$Port\b"
if ($hasRule) { Ok "存在 $Port 端口的转发规则" } else { Bad "没有 $Port 端口的转发规则，执行 start-stack.ps1" }

$svc = Get-Service -Name iphlpsvc -ErrorAction SilentlyContinue
if ($svc -and $svc.Status -eq 'Running') { Ok 'IP Helper 服务运行中（portproxy 依赖）' }
else { Bad 'IP Helper 服务未运行，端口转发不会生效' }

Head '防火墙'
$rule = Get-NetFirewallRule -DisplayName "PM-Web-$Port" -ErrorAction SilentlyContinue
if ($rule) { Ok "入站规则 PM-Web-$Port 已存在" } else { Bad "缺少入站规则 PM-Web-$Port" }

Head '访问自检'
foreach ($target in @('127.0.0.1', $env:COMPUTERNAME)) {
    try {
        $r = Invoke-WebRequest -Uri "http://${target}:$Port/" -UseBasicParsing -TimeoutSec 4
        Ok "http://${target}:$Port/ -> $($r.StatusCode)"
    } catch {
        Bad "http://${target}:$Port/ 无响应"
    }
}
$lanIp = $null
try {
    $lanIp = (Get-NetIPConfiguration |
              Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } |
              Select-Object -First 1).IPv4Address.IPAddress
} catch { }
if ($lanIp) {
    try {
        $r = Invoke-WebRequest -Uri "http://${lanIp}:$Port/" -UseBasicParsing -TimeoutSec 4
        Ok "局域网地址可用：http://${lanIp}:$Port/"
    } catch {
        Bad "局域网地址不可用：http://${lanIp}:$Port/  （同事访问的就是这个地址）"
    }
}

Head '磁盘'
$vhdx = Get-ChildItem "$env:LOCALAPPDATA\Packages" -Filter 'ext4.vhdx' -Recurse -ErrorAction SilentlyContinue
if ($vhdx) {
    foreach ($v in $vhdx) { Info ("{0}  {1:N1} GB" -f $v.FullName, ($v.Length/1GB)) }
    Info 'vhdx 只涨不缩，涨到异常大时执行 compact-vhdx.ps1'
} else {
    Bad '未找到 ext4.vhdx'
}

Write-Host ''
Write-Host '体检结束。' -ForegroundColor Cyan
