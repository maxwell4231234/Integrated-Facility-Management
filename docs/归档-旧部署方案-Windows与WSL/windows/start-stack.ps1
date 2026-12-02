<#
  start-stack.ps1  启动 WSL 内服务并建立端口转发（Windows 10 LTSC）
  ---------------------------------------------------------------------
  作用：
    1. 拉起 WSL 发行版（触发 /etc/wsl.conf 的 [boot] command，或 systemd 服务）
    2. 等待 WSL 拿到 IP
    3. 重建 netsh portproxy 规则（WSL2 的 IP 每次重启都会变）
    4. 确保 IP Helper 服务与防火墙放行
    5. 用本机局域网 IP 做端到端自检

  用法（需管理员）：
    powershell -ExecutionPolicy Bypass -File .\start-stack.ps1
    powershell -ExecutionPolicy Bypass -File .\start-stack.ps1 -Distro Debian -Port 80
#>
[CmdletBinding()]
param(
    [string]$Distro  = 'Debian',
    [int]   $Port    = 80,
    [string]$LogFile = "$env:LOCALAPPDATA\pm-stack.log"
)

$ErrorActionPreference = 'Continue'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }

function Write-Log {
    param([string]$Msg, [switch]$Quiet)
    $line = '[{0}] {1}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Msg
    if (-not $Quiet) { Write-Host $line }
    try { Add-Content -Path $LogFile -Value $line -Encoding UTF8 } catch { }
}

$isAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
    [Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $isAdmin) {
    Write-Host '[FAIL] 需要管理员权限，请右键以管理员身份运行 PowerShell' -ForegroundColor Red
    exit 1
}
if (-not (Get-Command wsl.exe -ErrorAction SilentlyContinue)) {
    Write-Host '[FAIL] 找不到 wsl.exe，本机未启用 WSL' -ForegroundColor Red
    exit 1
}

Write-Log "===== 启动栈：发行版=$Distro 端口=$Port ====="

# ---------------------------------------------------------------------
# 1. IP Helper 服务（portproxy 依赖它，停着时规则加了也不生效）
# ---------------------------------------------------------------------
$svc = Get-Service -Name iphlpsvc -ErrorAction SilentlyContinue
if ($null -eq $svc) {
    Write-Log '[ !! ] 找不到 IP Helper (iphlpsvc) 服务，端口转发可能不可用'
} else {
    if ($svc.StartType -ne 'Automatic') {
        Set-Service -Name iphlpsvc -StartupType Automatic
        Write-Log 'IP Helper 已设为自动启动'
    }
    if ($svc.Status -ne 'Running') {
        Start-Service -Name iphlpsvc
        Write-Log 'IP Helper 已启动'
    }
}

# ---------------------------------------------------------------------
# 2. 拉起 WSL
# ---------------------------------------------------------------------
Write-Log "拉起 WSL 发行版：$Distro"
& wsl.exe -d $Distro -u root -e /bin/true 2>&1 | Out-Null

$wslIp = $null
for ($i = 1; $i -le 30; $i++) {
    $raw = (& wsl.exe -d $Distro -e hostname -I 2>$null) -join ' '
    if ($raw) {
        $clean = ($raw -replace "`0", '').Trim()
        if ($clean) {
            $wslIp = ($clean -split '\s+')[0]
            if ($wslIp -match '^\d+\.\d+\.\d+\.\d+$') { break }
        }
    }
    Start-Sleep -Seconds 2
}
if (-not $wslIp) {
    Write-Log '[FAIL] 30 次重试仍未取到 WSL IP，检查发行版名称是否正确：wsl -l -v'
    exit 1
}
Write-Log "WSL IP：$wslIp"

# ---------------------------------------------------------------------
# 3. 重建端口转发
# ---------------------------------------------------------------------
& netsh interface portproxy delete v4tov4 "listenport=$Port" 'listenaddress=0.0.0.0' 2>&1 | Out-Null
$add = & netsh interface portproxy add v4tov4 "listenport=$Port" 'listenaddress=0.0.0.0' `
        "connectport=$Port" "connectaddress=$wslIp" 2>&1
if ($LASTEXITCODE -ne 0) {
    Write-Log "[FAIL] 添加端口转发失败：$add"
    exit 1
}
Write-Log "端口转发已建立：0.0.0.0:$Port -> ${wslIp}:$Port"

# ---------------------------------------------------------------------
# 4. 防火墙放行
# ---------------------------------------------------------------------
$ruleName = "PM-Web-$Port"
if (-not (Get-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue)) {
    New-NetFirewallRule -DisplayName $ruleName -Direction Inbound -Protocol TCP `
        -LocalPort $Port -Action Allow -Profile Any | Out-Null
    Write-Log "已新增防火墙入站规则：$ruleName"
} else {
    Write-Log "防火墙规则已存在：$ruleName"
}

# ---------------------------------------------------------------------
# 5. 端到端自检（走局域网 IP，这才是同事访问的真实路径）
# ---------------------------------------------------------------------
$lanIp = $null
try {
    # 只取"有默认网关且已连通"的网卡，避免选到 vEthernet(WSL/Hyper-V) 虚拟网卡
    $lanIp = (Get-NetIPConfiguration |
              Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } |
              Select-Object -First 1).IPv4Address.IPAddress
} catch { }

if ($lanIp) {
    $ok = $false
    for ($i = 1; $i -le 15; $i++) {
        try {
            $r = Invoke-WebRequest -Uri "http://${lanIp}:$Port/" -UseBasicParsing -TimeoutSec 4
            if ($r.StatusCode -eq 200) { $ok = $true; break }
        } catch { }
        Start-Sleep -Seconds 2
    }
    if ($ok) {
        Write-Log "[ OK ] 访问地址：http://${lanIp}:$Port/   （http://$env:COMPUTERNAME/ 也可）"
    } else {
        Write-Log "[ !! ] 局域网 $lanIp 的 $Port 端口无响应，但端口转发已配好，排查顺序："
        Write-Log '       1) wsl -d <发行版> -e sh -c "ss -ltn"  看 80 与 8080 是否在听'
        Write-Log '       2) 后端与 nginx 是否在跑：/opt/pm/bootstrap.sh status'
        Write-Log '       3) 防火墙是否被组策略覆盖'
    }
} else {
    Write-Log '[ !! ] 未取到局域网 IP，跳过自检'
}

Write-Log '===== 完成 ====='
