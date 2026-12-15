# ============================================================================
# 一键启动演示环境（后端 demo profile + 前端 dev server）
#
# 常用：
#   powershell -ExecutionPolicy Bypass -File .\start-demo.ps1
#   powershell -ExecutionPolicy Bypass -File .\start-demo.ps1 -ResetData    # 重建演示库（答辩/截图前用）
#   powershell -ExecutionPolicy Bypass -File .\start-demo.ps1 -ResetData -Seed mid  # 重建为中等规模演示数据
#   powershell -ExecutionPolicy Bypass -File .\start-demo.ps1 -ResetData -Seed mass # 重建为大规模演示数据（默认）
#   powershell -ExecutionPolicy Bypass -File .\start-demo.ps1 -NoFrontend   # 只起后端
#   powershell -ExecutionPolicy Bypass -File .\start-demo.ps1 -DbPassword 123456  # 非交互传入数据库口令
#   powershell -ExecutionPolicy Bypass -File .\stop-demo.ps1                # 停止
#
# 参数：-ResetData 重建演示库；-Seed 种子规模（默认 mass=1000 学生/34 班；mid=中等；demo=最小）；
#       -SkipBuild 跳过 mvn package；-NoFrontend 不启前端；
#       -DbPassword 本机 MySQL root 口令（不传则交互输入）；-MysqlExe 指定 mysql 客户端
# ============================================================================
param(
    [switch]$ResetData,
    [switch]$SkipBuild,
    [switch]$NoFrontend,
    [ValidateSet('demo', 'mid', 'mass')]
    [string]$Seed = 'mass',
    [string]$DbPassword,
    [string]$MysqlExe = ''
)

$ErrorActionPreference = 'Stop'
$deployDir = $PSScriptRoot
$srcDir = Split-Path $deployDir -Parent
$repoRoot = Split-Path $srcDir -Parent
$backendDir = Join-Path $srcDir 'backend'
$frontendDir = Join-Path $srcDir 'frontend'
$dbDir = Join-Path $srcDir 'database'
# 种子三选一：mass=大规模虚构学校（默认，1000 学生/34 班/1500 申请，配套完整审批链）；
#             mid=中等规模（96 学生/8 班/16 间宿舍）；demo=最小种子（仅快速冒烟，需显式 -Seed demo）
$seedFile = if ($Seed -eq 'mass') { 'seed_mass_v1.sql' } elseif ($Seed -eq 'mid') { 'seed_mid_v1.sql' } else { 'seed_demo_v1.sql' }
$seedPath = Join-Path $dbDir $seedFile
if (-not (Test-Path $seedPath)) { throw "未找到种子文件：$seedPath" }
$jar = Join-Path $backendDir 'target\leave-approval-backend-0.1.0.jar'
$keyFile = Join-Path $deployDir '.demo-key'
$tokenFile = Join-Path $deployDir '.demo-token'

function Step($text) { Write-Host "`n== $text ==" -ForegroundColor Cyan }

# mysql / mvn 会把警告写到 stderr，在 ErrorActionPreference=Stop 下会被当成终止错误；
# 统一用这个包装器调用，按退出码判断成功与否。
function Invoke-Native {
    param([string]$Exe, [string[]]$Arguments)
    $old = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $output = & $Exe @Arguments 2>&1
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $old
    }
    return [pscustomobject]@{ Output = $output; Code = $code }
}

function Invoke-SqlFile($path) {
    # 中文路径下 cmd 重定向不可靠：先复制到 ASCII 临时路径，再用 mysql 的 source 执行
    $tmp = Join-Path $env:TEMP ("leave_" + [guid]::NewGuid().ToString('N') + ".sql")
    Copy-Item $path $tmp -Force
    try {
        $r = Invoke-Native $MysqlExe @('-uroot', "-p$DbPassword", '--default-character-set=utf8mb4',
            '-e', "source $($tmp -replace '\\','/')")
        $r.Output | Where-Object { $_ -notmatch 'Using a password' } | ForEach-Object { Write-Host "  $_" }
        if ($r.Code -ne 0) { throw "SQL 执行失败：$path" }
    } finally {
        Remove-Item $tmp -Force -ErrorAction SilentlyContinue
    }
}

# ---------- 1. MySQL 客户端 ----------
Step '检查 MySQL 客户端'
if (-not $MysqlExe) {
    $cmd = Get-Command mysql -ErrorAction SilentlyContinue
    if ($cmd) {
        $MysqlExe = $cmd.Source
    } elseif (Test-Path 'D:\Mysql\mysql-8.0.36-winx64\bin\mysql.exe') {
        $MysqlExe = 'D:\Mysql\mysql-8.0.36-winx64\bin\mysql.exe'
    } else {
        throw '未找到 mysql.exe，请用 -MysqlExe 指定路径'
    }
}
Write-Host "mysql: $MysqlExe"
Write-Host "种子规模：$Seed（$seedFile）" -ForegroundColor DarkGray

if (-not $DbPassword) {
    $sec = Read-Host '请输入本机 MySQL root 口令' -AsSecureString
    $DbPassword = [System.Runtime.InteropServices.Marshal]::PtrToStringAuto(
        [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec))
}

# ---------- 2. 演示库 ----------
Step '检查演示库 leave_approval_demo_v1'
$countQuery = "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA='leave_approval_demo_v1';"
$countResult = Invoke-Native $MysqlExe @('-uroot', "-p$DbPassword", '-N', '-e', $countQuery)
$tableCount = [int](@($countResult.Output) | Where-Object { "$_" -match '^\d+$' } | Select-Object -First 1)
if (-not $tableCount) { $tableCount = 0 }

if ($ResetData) {
    Write-Host "重建演示库（仅 leave_approval_demo_v1，不触碰旧库），种子：$seedFile ..." -ForegroundColor Yellow
    Invoke-SqlFile (Join-Path $dbDir 'reset_database.sql')
    Invoke-SqlFile (Join-Path $dbDir 'schema_demo_v1.sql')
    Invoke-SqlFile $seedPath
    Write-Host "演示库已重建并写入虚构种子数据（$seedFile）" -ForegroundColor Green
} elseif ($tableCount -lt 17) {
    Write-Host "演示库不存在或表不足（当前 $tableCount 张），执行初始化（种子：$seedFile）..." -ForegroundColor Yellow
    Invoke-SqlFile (Join-Path $dbDir 'schema_demo_v1.sql')
    Invoke-SqlFile $seedPath
} else {
    Write-Host "演示库就绪：$tableCount 张表（未改动数据；如需换种子请加 -ResetData -Seed mid）"
}

# ---------- 3. 构建后端 ----------
Step '构建后端'
$portBusy = $null -ne (Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue)
if ($portBusy -and -not $SkipBuild) {
    # 后端在跑时 Windows 会锁住 target 下的 jar，打包会失败并把 jar 写成半成品，
    # 这里提前拦住，避免出现“构建失败但 jar 已损坏”的坑。
    throw '8080 端口已被占用（后端可能还在运行）。请先执行 stop-demo.ps1 停止后端，再重新启动；' +
          '若确认要复用当前进程，可加 -SkipBuild -NoFrontend 之外的方式单独启动前端。'
}
if ($SkipBuild -and (Test-Path $jar)) {
    Write-Host '已跳过构建（-SkipBuild）'
} else {
    $mvn = (Get-Command mvn -ErrorAction SilentlyContinue).Source
    if (-not $mvn) {
        $candidate = Join-Path $repoRoot 'tmp\apache-maven-3.9.9\bin\mvn.cmd'
        if (Test-Path $candidate) { $mvn = $candidate }
    }
    if (-not $mvn) { throw '未找到 Maven：请安装 Maven，或解压一份到 tmp\apache-maven-3.9.9' }
    Push-Location $backendDir
    try {
        $r = Invoke-Native $mvn @('-o', '-B', '-q', 'package', '-Dmaven.test.skip=true')
        if ($r.Code -ne 0) {
            $tail = ($r.Output | Select-Object -Last 8) -join "`n"
            throw "后端构建失败：`n$tail"
        }
    } finally {
        Pop-Location
    }
    Write-Host "构建完成：$jar"
}

# ---------- 4. 启动后端 ----------
Step '启动后端（demo profile）'
if (-not (Test-Path $keyFile)) {
    $bytes = New-Object byte[] 32
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    Set-Content -Path $keyFile -Value ([Convert]::ToBase64String($bytes)) -Encoding ASCII
    Write-Host "已生成演示密钥：$keyFile（已被 .gitignore 忽略）" -ForegroundColor DarkGray
}
if (-not (Test-Path $tokenFile)) {
    $tokenBytes = New-Object byte[] 32
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($tokenBytes)
    Set-Content -Path $tokenFile -Value ([Convert]::ToBase64String($tokenBytes)) -Encoding ASCII
    Write-Host "已生成随机令牌密钥：$tokenFile（已被 .gitignore 忽略）" -ForegroundColor DarkGray
}
$env:DEMO_DB_USERNAME = 'root'
$env:DEMO_DB_PASSWORD = $DbPassword
$env:DEMO_TOKEN_SECRET = (Get-Content $tokenFile -Raw).Trim()
$env:DEMO_REASON_KEY_V1 = (Get-Content $keyFile -Raw).Trim()

# 运行副本：后端进程锁住的是这个副本，而不是 target 下的构建产物。
# 否则每次改代码后重新 mvn package 都会因为文件被占用而失败，并把 jar 写成半成品。
$runDir = Join-Path $deployDir '.running'
New-Item -ItemType Directory -Force -Path $runDir | Out-Null
$runJar = Join-Path $runDir 'leave-approval-backend.jar'
Copy-Item $jar $runJar -Force

$backendProc = Start-Process -FilePath 'java' -PassThru -WindowStyle Minimized `
    -WorkingDirectory $backendDir `
    -ArgumentList @('-jar', "`"$runJar`"", '--spring.profiles.active=demo')
Set-Content -Path (Join-Path $deployDir '.run-backend.pid') -Value $backendProc.Id -Encoding ASCII

$up = $false
for ($i = 0; $i -lt 60; $i++) {
    try {
        Invoke-WebRequest 'http://127.0.0.1:8080/api/types' -UseBasicParsing -TimeoutSec 2 | Out-Null
        $up = $true; break
    } catch {
        if ($_.Exception.Response) { $up = $true; break }
        Start-Sleep -Milliseconds 800
    }
}
if (-not $up) { throw '后端启动超时，请检查后端窗口日志（端口 8080 是否被占用）' }
Write-Host '后端已启动：http://127.0.0.1:8080'

# ---------- 5. 启动前端 ----------
if (-not $NoFrontend) {
    Step '启动前端 dev server'
    if (-not (Test-Path (Join-Path $frontendDir 'node_modules'))) {
        Write-Host '未检测到 node_modules，先执行 npm install ...' -ForegroundColor Yellow
        Push-Location $frontendDir
        try {
            $r = Invoke-Native 'npm.cmd' @('install')
            if ($r.Code -ne 0) { throw 'npm install 失败' }
        } finally { Pop-Location }
    }
    $frontProc = Start-Process -FilePath 'npm.cmd' -PassThru -WindowStyle Minimized `
        -WorkingDirectory $frontendDir -ArgumentList @('run', 'dev')
    Set-Content -Path (Join-Path $deployDir '.run-frontend.pid') -Value $frontProc.Id -Encoding ASCII
    Start-Sleep -Seconds 4
    Write-Host '前端已启动：http://localhost:5173'
}

Step '演示账号（默认密码均为 12345678，均为虚构数据）'
Write-Host @'
  学生     2024000001 ~ 2024001000（学号即账号；2024000004 有通知与在假记录）
  辅导员   counselor1 ~ counselor34（counselor1 = 1 班）
  院领导   leader1（信息工程学院）/ leader2（外国语学院）
  院长     dean1 / dean2；党政联席会 committee1（两个学院）
  任课教师 teacher1 ~ teacher6（我的课程，按课表看请假学生）
  查寝人员 dorm1（A 区 10/11 栋）/ dorm2（B 区 12/13 栋）
  考勤人员 attendance1（信息工程学院）/ attendance2（外国语学院）
  学院管理 manager1 / manager2（按授权学院看统计与导出）
  管理员   admin1（归档、账号与授权、假别、规则、统计导出、审计）
'@ -ForegroundColor Gray

if ($Seed -eq 'mass') {
    Write-Host @'
  本次使用大规模种子：2 学院 / 4 专业 / 34 班 / 1000 学生 / 52 教职工 / 102 门课 / 172 间宿舍 / 1500 条申请。
  演示库已按“每条待审申请都有当前审批节点”的规则生成，可逐级体验四级审批。
'@ -ForegroundColor DarkGray
} elseif ($Seed -eq 'mid') {
    Write-Host @'
  本次使用中等规模种子：2 学院 / 8 班 / 96 学生 / 18 教职工 / 24 课程 / 16 间宿舍（每间 6 人）。
  学生账号为学号（2024001xxx 起），密文口令同为 12345678。
'@ -ForegroundColor DarkGray
}

Write-Host @'

访问 http://localhost:5173 登录。
停止服务：powershell -ExecutionPolicy Bypass -File .\stop-demo.ps1
冒烟验证：powershell -ExecutionPolicy Bypass -File .\smoke.ps1
'@ -ForegroundColor Cyan
