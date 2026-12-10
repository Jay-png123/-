# ============================================================================
# 演示库端到端冒烟脚本（目标模型 v1）
#
# 用法：
#   powershell -ExecutionPolicy Bypass -File .\smoke.ps1            # 后端已在 8080 运行
#   powershell -ExecutionPolicy Bypass -File .\smoke.ps1 -StartServer  # 脚本自己拉起后端
#
# 前置：
#   1. 已执行 database/schema_demo_v1.sql 与 database/seed_demo_v1.sql（库 leave_approval_demo_v1）
#   2. 已执行 mvn package 生成 backend/target/leave-approval-backend-0.1.0.jar
#
# 覆盖：登录 → 提交（按天路由）→ 审批 → 销假双阶段 → 归档 → 撤销 → 越权拒绝
# ============================================================================
param(
    [switch]$StartServer,
    [switch]$KeepRunning
)

$ErrorActionPreference = 'Stop'
# 默认打 8080；可用环境变量指向临时实例（例如先在新 jar 上验证再切换）
$base = if ($env:SMOKE_BASE) { $env:SMOKE_BASE } else { 'http://127.0.0.1:8080' }
$script:pass = 0
$script:fail = 0

function Check($name, $condition, $detail) {
    if ($condition) {
        $script:pass++
        Write-Host "  [PASS] $name" -ForegroundColor Green
    } else {
        $script:fail++
        Write-Host "  [FAIL] $name -> $detail" -ForegroundColor Red
    }
}

function Api($method, $path, $body, $token) {
    # 用 WebClient 而不是 Invoke-WebRequest：PS 5.1 的 HttpWebRequest 在响应头没带 charset 时
    # 按 ISO-8859-1 解码，中文全变乱码（后端返回的是 application/json，按 RFC 8259 应是 UTF-8）。
    # WebClient.Encoding 同时管请求体编码与响应解码。
    $wc = New-Object System.Net.WebClient
    $wc.Encoding = [System.Text.Encoding]::UTF8
    if ($token) { $wc.Headers['Authorization'] = "Bearer $token" }
    try {
        if ($method -eq 'POST') {
            $wc.Headers['Content-Type'] = 'application/json; charset=utf-8'
            $payload = if ($body) { $body } else { '' }
            $text = $wc.UploadString("$base$path", 'POST', $payload)
        } else {
            $text = $wc.DownloadString("$base$path")
        }
    } catch {
        # WebClient 抛的是 MethodInvocationException，真正的 WebException（带 Response）在 InnerException 里
        $ex = $_.Exception
        if ($ex.InnerException) { $ex = $ex.InnerException }
        $resp = $ex.Response
        if ($resp -eq $null) { return [pscustomobject]@{ code = -1; message = $ex.Message } }
        $ms = New-Object System.IO.MemoryStream
        $resp.GetResponseStream().CopyTo($ms)
        $text = [System.Text.Encoding]::UTF8.GetString($ms.ToArray())
    } finally {
        $wc.Dispose()
    }
    try { return ($text | ConvertFrom-Json) } catch { return [pscustomobject]@{ code = -2; message = $text } }
}

function Login($name) {
    $r = Api 'POST' '/api/auth/login' "{`"username`":`"$name`",`"password`":`"12345678`"}" $null
    if ($r.code -ne 0) { throw "登录失败: $name -> $($r.code) $($r.message)" }
    return $r.data.token
}

function Wait-Server() {
    for ($i = 0; $i -lt 60; $i++) {
        try {
            Invoke-WebRequest "$base/api/types" -UseBasicParsing -TimeoutSec 2 | Out-Null
            return $true
        } catch {
            if ($_.Exception.Response -ne $null) { return $true }  # 有响应即视为已启动（含 401/400）
            Start-Sleep -Milliseconds 800
        }
    }
    return $false
}

# ---------- 准备后端进程 ----------
$server = $null
if ($StartServer) {
    $jar = Join-Path $PSScriptRoot '..\backend\target\leave-approval-backend-0.1.0.jar'
    $jar = (Resolve-Path $jar).Path
    if (-not $env:DEMO_DB_USERNAME) { $env:DEMO_DB_USERNAME = 'root' }
    if (-not $env:DEMO_DB_PASSWORD) { $env:DEMO_DB_PASSWORD = '123456' }
    if (-not $env:DEMO_TOKEN_SECRET) {
        $tokenFile = Join-Path $PSScriptRoot '.demo-token'
        if (Test-Path $tokenFile) {
            $env:DEMO_TOKEN_SECRET = (Get-Content $tokenFile -Raw).Trim()
            Write-Host "复用本地令牌密钥：$tokenFile（已加入 .gitignore）" -ForegroundColor DarkGray
        } else {
            $tokenBytes = New-Object byte[] 32
            [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($tokenBytes)
            $env:DEMO_TOKEN_SECRET = [Convert]::ToBase64String($tokenBytes)
            Set-Content -Path $tokenFile -Value $env:DEMO_TOKEN_SECRET -Encoding ASCII
            Write-Host "已生成随机令牌密钥并保存：$tokenFile（已加入 .gitignore）" -ForegroundColor DarkGray
        }
    }
    if (-not $env:DEMO_REASON_KEY_V1) {
        $keyFile = Join-Path $PSScriptRoot '.demo-key'
        if (Test-Path $keyFile) {
            $env:DEMO_REASON_KEY_V1 = (Get-Content $keyFile -Raw).Trim()
            Write-Host "复用本地演示密钥：$keyFile（已加入 .gitignore）" -ForegroundColor DarkGray
        } else {
            $bytes = New-Object byte[] 32
            [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
            $env:DEMO_REASON_KEY_V1 = [Convert]::ToBase64String($bytes)
            Set-Content -Path $keyFile -Value $env:DEMO_REASON_KEY_V1 -Encoding ASCII
            Write-Host "已生成演示密钥并保存：$keyFile（重建数据库前请一直使用同一密钥）" -ForegroundColor DarkGray
        }
    }
    Write-Host "启动后端：$jar" -ForegroundColor Cyan
    $server = Start-Process -FilePath 'java' -PassThru -WindowStyle Hidden `
        -ArgumentList @('-jar', "`"$jar`"", '--spring.profiles.active=demo')
    if (-not (Wait-Server)) { throw '后端启动超时' }
} else {
    if (-not (Wait-Server)) { throw "无法连接 $base，请先启动后端或加 -StartServer" }
}

try {
    Write-Host "`n== 1. 登录与身份 ==" -ForegroundColor Cyan
    $st = Login '2024001001'
    $te = Login 'teacher1'
    $ad = Login 'admin1'
    Check '学生/辅导员/管理员均可登录' ($st -and $te -and $ad) 'token 为空'

    Write-Host "`n== 2. 提交与固定班次 ==" -ForegroundColor Cyan
    $rA = Api 'POST' '/api/requests' ('{"leaveTypeId":2,"leaveDate":"2026-12-01","periodSlot":"MORNING",' +
        '"offCampus":"NO","reason":"冒烟-半天不离校"}') $st
    Check '不离校半天申请提交成功' ($rA.code -eq 0) "$($rA.code) $($rA.message)"
    $idA = $rA.data

    $rB = Api 'POST' '/api/requests' ('{"leaveTypeId":2,"leaveDate":"2026-12-04","periodSlot":"AFTERNOON",' +
        '"offCampus":"YES","departureTime":"2026-12-04T14:30:00","plannedReturnTime":"2026-12-04T18:10:00",' +
        '"destination":"市图书馆","reason":"冒烟-半天离校"}') $st
    Check '离校半天申请提交成功' ($rB.code -eq 0) "$($rB.code) $($rB.message)"
    $idB = $rB.data

    $dA = (Api 'GET' "/api/requests/$idA" $null $st).data
    Check '上午班次换算为 08:20-12:00' ($dA.startTime -like '*T08:20*' -and $dA.endTime -like '*T12:00*') "$($dA.startTime) ~ $($dA.endTime)"
    Check '半天申请 days=1（页面按 0.5 天展示）' ($dA.days -eq 1) "实际 $($dA.days)"
    Check '不离校不写离返校字段' ($dA.offCampus -eq 'NO' -and $null -eq $dA.departureTime -and $null -eq $dA.destination) "offCampus=$($dA.offCampus)"

    $dB = (Api 'GET' "/api/requests/$idB" $null $st).data
    Check '离校申请回显去向与计划返校时间' ($dB.offCampus -eq 'YES' -and $dB.destination -eq '市图书馆' -and $null -ne $dB.plannedReturnTime) "dest=$($dB.destination)"
    Check '下午班次换算为 14:30-18:10' ($dB.startTime -like '*T14:30*' -and $dB.endTime -like '*T18:10*') "$($dB.startTime) ~ $($dB.endTime)"

    $bad1 = Api 'POST' '/api/requests' ('{"leaveTypeId":2,"leaveDate":"2026-12-08","periodSlot":"MORNING",' +
        '"reason":"缺是否离校"}') $st
    Check '未选是否离校被拒绝' ($bad1.code -ne 0) "$($bad1.code) $($bad1.message)"
    $bad2 = Api 'POST' '/api/requests' ('{"leaveTypeId":2,"leaveDate":"2026-12-09","periodSlot":"AFTERNOON","offCampus":"YES",' +
        '"departureTime":"2026-12-09T14:30:00","plannedReturnTime":"2026-12-09T18:10:00","reason":"缺去向"}') $st
    Check '离校未填去向被拒绝' ($bad2.code -ne 0) "$($bad2.code) $($bad2.message)"
    $bad3 = Api 'POST' '/api/requests' ('{"leaveTypeId":2,"leaveDate":"2026-12-10","periodSlot":"EVENING","offCampus":"YES",' +
        '"departureTime":"2026-12-10T21:00:00","plannedReturnTime":"2026-12-10T20:00:00","destination":"教学楼",' +
        '"reason":"时间倒挂"}') $st
    Check '返校早于离校被拒绝' ($bad3.code -ne 0) "$($bad3.code) $($bad3.message)"

    Write-Host "`n== 3. 权限隔离 ==" -ForegroundColor Cyan
    $other = Api 'POST' '/api/requests' ('{"leaveTypeId":2,"leaveDate":"2026-12-20","periodSlot":"MORNING",' +
        '"offCampus":"NO","reason":"越权续假","parentId":' + $idA + '}') (Login '2024001002')
    Check '他人申请不能作为续假父单（403）' ($other.code -eq 403) "$($other.code) $($other.message)"

    Write-Host "`n== 4. 审批推进 ==" -ForegroundColor Cyan
    Check '提交后停在辅导员' ($dA.currentApproverRoleCode -eq 'COUNSELOR') "实际 $($dA.currentApproverRoleCode)"
    $a = Api 'POST' "/api/requests/$idA/approve" '{"action":"APPROVE","comment":"冒烟通过"}' $te
    Check '辅导员通过' ($a.code -eq 0) "$($a.code) $($a.message)"
    $sA = (Api 'GET' "/api/requests/$idA" $null $st).data
    Check '半天申请单级审批通过后为 APPROVED' ($sA.status -eq 'APPROVED') "实际 $($sA.status)"
    # 固定班次下每单为 0.5 天，按规则只走辅导员一级；多级路由见 README「已知限制」
    $null = Api 'POST' "/api/requests/$idB/approve" '{"action":"APPROVE","comment":"冒烟通过"}' $te

    Write-Host "`n== 5. 销假双阶段与不离校拦截 ==" -ForegroundColor Cyan
    $blocked = Api 'POST' "/api/requests/$idA/check-in" '{"actualReturnTime":"2026-12-01T11:30:00","note":"不离校"}' $st
    Check '不离校申请不能确认返校（业务码 409）' ($blocked.code -eq 409) "$($blocked.code) $($blocked.message)"

    $c = Api 'POST' "/api/requests/$idB/check-in" '{"actualReturnTime":"2026-12-04T17:00:00","note":"冒烟返校"}' $st
    Check '离校申请学生确认返校' ($c.code -eq 0 -and $c.data.status -eq 'WAITING_COUNSELOR') "$($c.code) $($c.message)"
    $cp = Api 'GET' '/api/requests/check-in/pending' $null $te
    Check '辅导员销假待办可见' ($cp.data.total -ge 1) "total=$($cp.data.total)"
    $v = Api 'POST' "/api/requests/$idB/check-in/verify" ('{"result":"RETURNED",' +
        '"verifiedReturnTime":"2026-12-04T17:00:00","note":"冒烟核验"}') $te
    Check '辅导员核验完成销假' ($v.code -eq 0 -and $v.data.status -eq 'COMPLETED') "$($v.code) $($v.message)"

    Write-Host "`n== 6. 附件上传与受控下载 ==" -ForegroundColor Cyan
    $rC = Api 'POST' '/api/requests' ('{"leaveTypeId":1,"leaveDate":"2026-12-15","periodSlot":"MORNING",' +
        '"offCampus":"NO","reason":"冒烟-附件"}') $st
    Check '病假申请提交成功（诊断证明可后补）' ($rC.code -eq 0) "$($rC.code) $($rC.message)"
    $idC = $rC.data

    $png = Join-Path $env:TEMP ("smoke_" + [guid]::NewGuid().ToString('N') + ".png")
    [System.IO.File]::WriteAllBytes($png, [byte[]](137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82,0,0,0,1,0,0,0,1,8,6,0,0,0,31,21,196,137))
    $up = curl.exe -s -X POST "$base/api/requests/$idC/attachments" -H "Authorization: Bearer $st" -F "file=@$png" 2>$null
    Check '学生可为本人申请上传附件' ($up -match '"code":0') "响应 $up"
    $attachmentId = ([regex]::Match($up, '"id":(\d+)')).Groups[1].Value

    $listJson = curl.exe -s "$base/api/requests/$idC/attachments" -H "Authorization: Bearer $st" 2>$null
    Check '附件清单包含刚上传的文件' ($listJson -match '"fileName"') "响应 $listJson"

    $outFile = Join-Path $env:TEMP "smoke_download.png"
    $dlCode = curl.exe -s -o $outFile -w "%{http_code}" "$base/api/attachments/$attachmentId" -H "Authorization: Bearer $st" 2>$null
    Check '本人可下载附件' ("$dlCode" -eq '200') "HTTP $dlCode"

    $s2 = Login '2024001002'
    $denyJson = curl.exe -s "$base/api/attachments/$attachmentId" -H "Authorization: Bearer $s2" 2>$null
    Check '他人下载附件被拒绝（业务码 403）' ($denyJson -match '"code":403') "响应 $denyJson"

    Remove-Item $png, $outFile -Force -ErrorAction SilentlyContinue

    Write-Host "`n== 7. 归档与撤销 ==" -ForegroundColor Cyan
    $ar = Api 'POST' "/api/requests/$idB/archive" '' $ad
    Check '管理员归档' ($ar.code -eq 0) "$($ar.code) $($ar.message)"

    $r1 = Api 'POST' '/api/requests' ('{"leaveTypeId":3,"leaveDate":"2099-01-05","periodSlot":"MORNING",' +
        '"offCampus":"NO","reason":"冒烟-撤销"}') $st
    Check '1 天申请提交成功' ($r1.code -eq 0) "$($r1.code) $($r1.message)"
    $rv = Api 'POST' "/api/requests/$($r1.data)/revoke" '' $st
    Check '请假开始前可撤销' ($rv.code -eq 0) "$($rv.code) $($rv.message)"
} finally {
    if ($server -and -not $KeepRunning) {
        try { Stop-Process -Id $server.Id -Force -ErrorAction SilentlyContinue } catch { }
        Write-Host "`n后端进程已停止（加 -KeepRunning 可保留）" -ForegroundColor DarkGray
    }
}

Write-Host "`n================ 冒烟结果 ================" -ForegroundColor Cyan
Write-Host ("通过 {0} 项，失败 {1} 项" -f $script:pass, $script:fail) -ForegroundColor $(if ($script:fail -eq 0) { 'Green' } else { 'Red' })
if ($script:fail -gt 0) { exit 1 }
exit 0
