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
$base = 'http://127.0.0.1:8080'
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
    $headers = @{}
    if ($token) { $headers['Authorization'] = "Bearer $token" }
    $param = @{
        Uri = "$base$path"; Method = $method; Headers = $headers
        UseBasicParsing = $true; TimeoutSec = 20
    }
    if ($method -eq 'POST') {
        $param['ContentType'] = 'application/json; charset=utf-8'
        $param['Body'] = [System.Text.Encoding]::UTF8.GetBytes($body)
    }
    try {
        $r = Invoke-WebRequest @param
        return $r.Content | ConvertFrom-Json
    } catch {
        $resp = $_.Exception.Response
        if ($resp -eq $null) { return [pscustomobject]@{ code = -1; message = $_.Exception.Message } }
        $sr = New-Object System.IO.StreamReader($resp.GetResponseStream())
        $text = $sr.ReadToEnd()
        try { return ($text | ConvertFrom-Json) } catch { return [pscustomobject]@{ code = [int]$resp.StatusCode; message = $text } }
    }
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

    Write-Host "`n== 2. 提交与分级路由 ==" -ForegroundColor Cyan
    $r3 = Api 'POST' '/api/requests' ('{"leaveTypeId":2,"startTime":"2026-12-01T09:00:00",' +
        '"endTime":"2026-12-03T18:00:00","reason":"冒烟-3天","periodCount":6}') $st
    Check '3 天申请提交成功' ($r3.code -eq 0) "$($r3.code) $($r3.message)"
    $id3 = $r3.data

    $r10 = Api 'POST' '/api/requests' ('{"leaveTypeId":2,"startTime":"2026-12-04T09:00:00",' +
        '"endTime":"2026-12-13T18:00:00","reason":"冒烟-10天","periodCount":0}') $st
    Check '10 天申请提交成功' ($r10.code -eq 0) "$($r10.code) $($r10.message)"
    $id10 = $r10.data

    $r45 = Api 'POST' '/api/requests' ('{"leaveTypeId":2,"startTime":"2026-12-05T09:00:00",' +
        '"endTime":"2027-01-18T18:00:00","reason":"冒烟-45天","periodCount":0}') $st
    Check '45 天申请提交成功' ($r45.code -eq 0) "$($r45.code) $($r45.message)"
    $id45 = $r45.data

    $mine = Api 'GET' '/api/requests/mine' $null $st
    $rows = @($mine.data)
    $three = $rows | Where-Object { "$($_.id)" -eq "$id3" } | Select-Object -First 1
    Check '3 天申请天数按自然日含首尾=3' ($three.days -eq 3) "实际 $($three.days)"

    $d10 = (Api 'GET' "/api/requests/$id10" $null $st).data
    Check '10 天申请从辅导员开始' ($d10.currentApproverRoleCode -eq 'COUNSELOR') "实际 $($d10.currentApproverRoleCode)"
    $d45 = (Api 'GET' "/api/requests/$id45" $null $st).data
    Check '45 天申请从辅导员开始（逐级）' ($d45.currentApproverRoleCode -eq 'COUNSELOR') "实际 $($d45.currentApproverRoleCode)"
    Check '45 天申请不是直接转休学' ($d45.status -eq 'PENDING') "实际 $($d45.status)"

    Write-Host "`n== 3. 权限隔离 ==" -ForegroundColor Cyan
    $other = Api 'POST' '/api/requests' ('{"leaveTypeId":2,"startTime":"2026-12-20T09:00:00",' +
        '"endTime":"2026-12-21T18:00:00","reason":"越权续假","periodCount":0,"parentId":' + $id3 + '}') (Login '2024001002')
    Check '他人申请不能作为续假父单（403）' ($other.code -eq 403) "$($other.code) $($other.message)"

    Write-Host "`n== 4. 逐级审批 ==" -ForegroundColor Cyan
    $p = Api 'GET' '/api/requests/pending' $null $te
    $d3 = (Api 'GET' "/api/requests/$id3" $null $st).data
    Check '3 天申请当前停在辅导员' ($d3.currentApproverRoleCode -eq 'COUNSELOR') "实际 $($d3.currentApproverRoleCode)"
    $a = Api 'POST' "/api/requests/$id3/approve" '{"action":"APPROVE","comment":"冒烟通过"}' $te
    Check '3 天申请辅导员通过' ($a.code -eq 0) "$($a.code) $($a.message)"
    $s3 = (Api 'GET' "/api/requests/$id3" $null $st).data
    Check '3 天申请通过后即为 APPROVED（单级）' ($s3.status -eq 'APPROVED') "实际 $($s3.status)"

    $null = Api 'POST' "/api/requests/$id10/approve" '{"action":"APPROVE","comment":"辅导员通过"}' $te
    $s10 = (Api 'GET' "/api/requests/$id10" $null $st).data
    Check '10 天申请辅导员通过后仍为审批中' ($s10.status -eq 'PENDING') "实际 $($s10.status)"
    Check '10 天申请推进到学院分管领导' ($s10.currentApproverRoleCode -eq 'COLLEGE_LEADER') "实际 $($s10.currentApproverRoleCode)"

    $ld = Login 'leader1'
    $null = Api 'POST' "/api/requests/$id10/approve" '{"action":"APPROVE","comment":"院领导通过"}' $ld
    $s10b = (Api 'GET' "/api/requests/$id10" $null $st).data
    Check '院领导通过后推进到院长' ($s10b.currentApproverRoleCode -eq 'DEAN') "实际 $($s10b.currentApproverRoleCode)"

    $dn = Login 'dean1'
    $null = Api 'POST' "/api/requests/$id10/approve" '{"action":"APPROVE","comment":"院长通过"}' $dn
    $s10c = (Api 'GET' "/api/requests/$id10" $null $st).data
    Check '院长（末级）通过后 10 天申请为 APPROVED' ($s10c.status -eq 'APPROVED') "实际 $($s10c.status)"
    Write-Host "`n== 5. 销假双阶段 ==" -ForegroundColor Cyan
    $c = Api 'POST' "/api/requests/$id3/check-in" '{"actualReturnTime":"2026-12-03T10:00:00","note":"冒烟返校"}' $st
    Check '学生确认返校' ($c.code -eq 0 -and $c.data.status -eq 'WAITING_COUNSELOR') "$($c.code) $($c.message)"
    $cp = Api 'GET' '/api/requests/check-in/pending' $null $te
    Check '辅导员销假待办可见' ($cp.data.total -ge 1) "total=$($cp.data.total)"
    $v = Api 'POST' "/api/requests/$id3/check-in/verify" ('{"result":"RETURNED",' +
        '"verifiedReturnTime":"2026-12-03T10:00:00","note":"冒烟核验"}') $te
    Check '辅导员核验完成销假' ($v.code -eq 0 -and $v.data.status -eq 'COMPLETED') "$($v.code) $($v.message)"

    Write-Host "`n== 6. 附件上传与受控下载 ==" -ForegroundColor Cyan
    $png = Join-Path $env:TEMP ("smoke_" + [guid]::NewGuid().ToString('N') + ".png")
    [System.IO.File]::WriteAllBytes($png, [byte[]](137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82,0,0,0,1,0,0,0,1,8,6,0,0,0,31,21,196,137))
    $up = curl.exe -s -X POST "http://127.0.0.1:8080/api/requests/$id10/attachments" -H "Authorization: Bearer $st" -F "file=@$png" 2>$null
    Check '学生可为本人申请上传附件' ($up -match '"code":0') "响应 $up"
    $attachmentId = ([regex]::Match($up, '"id":(\d+)')).Groups[1].Value

    $listJson = curl.exe -s "http://127.0.0.1:8080/api/requests/$id10/attachments" -H "Authorization: Bearer $st" 2>$null
    Check '附件清单包含刚上传的文件' ($listJson -match '"fileName"') "响应 $listJson"

    $outFile = Join-Path $env:TEMP "smoke_download.png"
    $dlCode = curl.exe -s -o $outFile -w "%{http_code}" "http://127.0.0.1:8080/api/attachments/$attachmentId" -H "Authorization: Bearer $st" 2>$null
    Check '本人可下载附件' ("$dlCode" -eq '200') "HTTP $dlCode"

    $s2 = Login '2024001002'
    $denyJson = curl.exe -s "http://127.0.0.1:8080/api/attachments/$attachmentId" -H "Authorization: Bearer $s2" 2>$null
    Check '他人下载附件被拒绝（业务码 403）' ($denyJson -match '"code":403') "响应 $denyJson"

    Remove-Item $png, $outFile -Force -ErrorAction SilentlyContinue

    Write-Host "`n== 7. 归档与撤销 ==" -ForegroundColor Cyan
    $ar = Api 'POST' "/api/requests/$id3/archive" '' $ad
    Check '管理员归档' ($ar.code -eq 0) "$($ar.code) $($ar.message)"

    $r1 = Api 'POST' '/api/requests' ('{"leaveTypeId":3,"startTime":"2099-01-05T09:00:00",' +
        '"endTime":"2099-01-05T18:00:00","reason":"冒烟-撤销","periodCount":2}') $st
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
