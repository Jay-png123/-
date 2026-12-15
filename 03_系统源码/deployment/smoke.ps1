# ============================================================================
# 演示库端到端冒烟脚本（目标模型 v1）
#
# 用法：
#   powershell -ExecutionPolicy Bypass -File .\smoke.ps1            # 后端已在 8080 运行
#   powershell -ExecutionPolicy Bypass -File .\smoke.ps1 -StartServer  # 脚本自己拉起后端
#
# 前置：
#   1. 已执行 database/schema_demo_v1.sql 与 database/seed_mid_v1.sql（库 leave_approval_demo_v1）
#   2. 已执行 mvn package 生成 backend/target/leave-approval-backend-0.1.0.jar
#
# 覆盖：登录 → 提交（按天路由）→ 审批 → 销假双阶段 → 归档 → 撤销 → 越权拒绝
#       → 岗位查询（考勤班级总览、查寝四级定位、职责工作台名册、统计下钻、审计留痕）
#
# 说明：日期夹具按“今天”相对生成，不写死日期；同一天重复执行会产生重叠申请。
#       后端已启用本人申请时段重叠校验（重复提交返回 409 属预期行为），
#       每次执行前请先用 start-demo.ps1 -ResetData 重置演示库，确保结果可重复。
# ============================================================================
param(
    [switch]$StartServer,
    [switch]$KeepRunning
)

$ErrorActionPreference = 'Stop'
# 默认打 8080；可用 SMOKE_BASE 指向临时实例（例如先在新 jar 上验证再切换）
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
    # 按 ISO-8859-1 解码，中文断言会假失败。WebClient.Encoding 同时管请求体编码与响应解码。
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
    $body = @{ username = $name; password = '12345678' } | ConvertTo-Json -Compress
    $r = Api 'POST' '/api/auth/login' $body $null
    if ($r.code -ne 0) { throw "登录失败: $name -> $($r.code) $($r.message)" }
    return $r.data.token
}

# 用对象生成 JSON：避免手写引号/大括号与字符串拼接、-f 格式化的转义陷阱
function Json($obj) { return ($obj | ConvertTo-Json -Compress) }

function LeaveBody($start, $end, $off, $extra) {
    $o = [ordered]@{ leaveTypeId = 2; startTime = $start; endTime = $end; offCampus = $off }
    if ($extra) { foreach ($k in $extra.Keys) { $o[$k] = $extra[$k] } }
    return (Json $o)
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
    # 学号取自演示库（mass seed 为 2024000001..2024001000）；该生在本脚本使用的时间窗口内
    # 没有其它有效申请，避免"时间重叠"把提交用例判成失败。
    $st = Login '2024000002'
    $te = Login 'teacher1'
    $ad = Login 'admin1'
    Check '学生/辅导员/管理员均可登录' ($st -and $te -and $ad) 'token 为空'

    # 日期夹具：相对今天生成（提交校验：开始日期不得早于今天）
    $today = (Get-Date).Date
    function D($n) { return $today.AddDays($n).ToString('yyyy-MM-dd') }
    $A_START = D(0);  $A_END = D(2)    # 3 天：今天 ~ 今天+2
    $B_START = D(3);  $B_END = D(12)   # 10 天：今天+3 ~ 今天+12
    $C_START = D(13); $C_END = D(57)   # 45 天：今天+13 ~ 今天+57
    # 返校时间：早于当前 1 分钟，既晚于请假开始（今天 00:00）也不晚于当前
    $NOW_MINUS = (Get-Date).AddMinutes(-1).ToString('yyyy-MM-ddTHH:mm:ss')

    Write-Host "`n== 2. 提交与分级路由 ==" -ForegroundColor Cyan
    $r3 = Api 'POST' '/api/requests' (LeaveBody "$($A_START)T08:20:00" "$($A_END)T18:10:00" 'YES' @{
        departureTime = "$($A_START)T08:00:00"; plannedReturnTime = "$($A_END)T18:10:00"
        destination = '市图书馆'; reason = '冒烟-3天离校'
    }) $st
    Check '3 天申请提交成功（离校）' ($r3.code -eq 0) "$($r3.code) $($r3.message)"
    $id3 = $r3.data

    $r10 = Api 'POST' '/api/requests' (LeaveBody "$($B_START)T08:20:00" "$($B_END)T18:10:00" 'NO' @{
        reason = '冒烟-10天不离校'
    }) $st
    Check '10 天申请提交成功（不离校）' ($r10.code -eq 0) "$($r10.code) $($r10.message)"
    $id10 = $r10.data

    $r45 = Api 'POST' '/api/requests' (LeaveBody "$($C_START)T08:20:00" "$($C_END)T18:10:00" 'NO' @{
        reason = '冒烟-45天'
    }) $st
    Check '45 天申请提交成功' ($r45.code -eq 0) "$($r45.code) $($r45.message)"
    $id45 = $r45.data

    $mine = Api 'GET' '/api/requests/mine' $null $st
    $rows = @($mine.data.items)
    $three = $rows | Where-Object { "$($_.id)" -eq "$id3" } | Select-Object -First 1
    Check '3 天申请天数按自然日含首尾=3' ($three.days -eq 3) "实际 $($three.days)"

    $full3 = (Api 'GET' "/api/requests/$id3" $null $st).data
    Check '离校申请回显去向与计划返校时间' ($full3.offCampus -eq 'YES' -and $full3.destination -eq '市图书馆' -and $null -ne $full3.plannedReturnTime) "dest=$($full3.destination)"

    # 三条反例也用未来日期：确保被拒绝的原因是字段缺失/时间倒挂，而不是"开始日期早于今天"
    $bad1 = Api 'POST' '/api/requests' (Json ([ordered]@{ leaveTypeId = 2; startTime = "$(D(60))T08:20:00"; endTime = "$(D(60))T18:10:00"; reason = '缺是否离校' })) $st
    Check '未选是否离校被拒绝' ($bad1.code -ne 0) "$($bad1.code) $($bad1.message)"
    $bad2 = Api 'POST' '/api/requests' (Json ([ordered]@{ leaveTypeId = 2; startTime = "$(D(61))T08:20:00"; endTime = "$(D(61))T18:10:00"; offCampus = 'YES'; departureTime = "$(D(61))T08:00:00"; plannedReturnTime = "$(D(61))T18:10:00"; reason = '缺去向' })) $st
    Check '离校未填去向被拒绝' ($bad2.code -ne 0) "$($bad2.code) $($bad2.message)"
    $bad3 = Api 'POST' '/api/requests' (Json ([ordered]@{ leaveTypeId = 2; startTime = "$(D(62))T18:00:00"; endTime = "$(D(62))T08:00:00"; offCampus = 'NO'; reason = '时间倒挂' })) $st
    Check '结束时间早于开始被拒绝' ($bad3.code -ne 0) "$($bad3.code) $($bad3.message)"

    $d10 = (Api 'GET' "/api/requests/$id10" $null $st).data
    Check '10 天申请从辅导员开始' ($d10.currentApproverRoleCode -eq 'COUNSELOR') "实际 $($d10.currentApproverRoleCode)"
    $d45 = (Api 'GET' "/api/requests/$id45" $null $st).data
    Check '45 天申请从辅导员开始（逐级）' ($d45.currentApproverRoleCode -eq 'COUNSELOR') "实际 $($d45.currentApproverRoleCode)"
    Check '45 天申请不是直接转休学' ($d45.status -eq 'PENDING') "实际 $($d45.status)"

    Write-Host "`n== 3. 权限隔离 ==" -ForegroundColor Cyan
    $other = Api 'POST' '/api/requests' (Json ([ordered]@{
        leaveTypeId = 2; startTime = "$(D(80))T09:00:00"; endTime = "$(D(81))T18:10:00"
        offCampus = 'NO'; reason = '越权续假'; parentId = $id3
    })) (Login '2024000009')
    Check '他人申请不能作为续假父单（403）' ($other.code -eq 403) "$($other.code) $($other.message)"

    Write-Host "`n== 4. 逐级审批 ==" -ForegroundColor Cyan
    $p = Api 'GET' '/api/requests/pending' $null $te
    $d3 = (Api 'GET' "/api/requests/$id3" $null $st).data
    Check '3 天申请当前停在辅导员' ($d3.currentApproverRoleCode -eq 'COUNSELOR') "实际 $($d3.currentApproverRoleCode)"
    $a = Api 'POST' "/api/requests/$id3/approve" (Json @{ action = 'APPROVE'; comment = '冒烟通过' }) $te
    Check '3 天申请辅导员通过' ($a.code -eq 0) "$($a.code) $($a.message)"
    $s3 = (Api 'GET' "/api/requests/$id3" $null $st).data
    Check '3 天申请通过后为 APPROVED 或已开始（单级）' ($s3.status -eq 'APPROVED' -or $s3.status -eq 'ON_LEAVE') "实际 $($s3.status)"

    $null = Api 'POST' "/api/requests/$id10/approve" (Json @{ action = 'APPROVE'; comment = '辅导员通过' }) $te
    $s10 = (Api 'GET' "/api/requests/$id10" $null $st).data
    Check '10 天申请辅导员通过后仍为审批中' ($s10.status -eq 'PENDING') "实际 $($s10.status)"
    Check '10 天申请推进到学院分管领导' ($s10.currentApproverRoleCode -eq 'COLLEGE_LEADER') "实际 $($s10.currentApproverRoleCode)"

    $ld = Login 'leader1'
    $null = Api 'POST' "/api/requests/$id10/approve" (Json @{ action = 'APPROVE'; comment = '院领导通过' }) $ld
    $s10b = (Api 'GET' "/api/requests/$id10" $null $st).data
    Check '院领导通过后推进到院长' ($s10b.currentApproverRoleCode -eq 'DEAN') "实际 $($s10b.currentApproverRoleCode)"

    $dn = Login 'dean1'
    $null = Api 'POST' "/api/requests/$id10/approve" (Json @{ action = 'APPROVE'; comment = '院长通过' }) $dn
    $s10c = (Api 'GET' "/api/requests/$id10" $null $st).data
    Check '院长（末级）通过后 10 天申请为 APPROVED' ($s10c.status -eq 'APPROVED') "实际 $($s10c.status)"

    Write-Host "`n== 5. 销假双阶段 ==" -ForegroundColor Cyan
    $blocked = Api 'POST' "/api/requests/$id10/check-in" (Json @{ actualReturnTime = $NOW_MINUS; note = '不离校' }) $st
    Check '不离校申请不能确认返校（业务码 409）' ($blocked.code -eq 409) "$($blocked.code) $($blocked.message)"
    $c = Api 'POST' "/api/requests/$id3/check-in" (Json @{ actualReturnTime = $NOW_MINUS; note = '冒烟返校' }) $st
    Check '学生确认返校' ($c.code -eq 0 -and $c.data.status -eq 'WAITING_COUNSELOR') "$($c.code) $($c.message)"
    $cp = Api 'GET' '/api/requests/check-in/pending' $null $te
    Check '辅导员销假待办可见' ($cp.data.total -ge 1) "total=$($cp.data.total)"
    $v = Api 'POST' "/api/requests/$id3/check-in/verify" (Json @{ result = 'RETURNED'; verifiedReturnTime = $NOW_MINUS; note = '冒烟核验' }) $te
    Check '辅导员核验完成销假' ($v.code -eq 0 -and $v.data.status -eq 'COMPLETED') "$($v.code) $($v.message)"

    Write-Host "`n== 6. 附件上传与受控下载 ==" -ForegroundColor Cyan
    $png = Join-Path $env:TEMP ("smoke_" + [guid]::NewGuid().ToString('N') + ".png")
    [System.IO.File]::WriteAllBytes($png, [byte[]](137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82,0,0,0,1,0,0,0,1,8,6,0,0,0,31,21,196,137))
    $up = curl.exe -s -X POST "$base/api/requests/$id10/attachments" -H "Authorization: Bearer $st" -F "file=@$png" 2>$null
    Check '学生可为本人申请上传附件' ($up -match '"code":0') "响应 $up"
    $attachmentId = ([regex]::Match($up, '"id":(\d+)')).Groups[1].Value

    $listJson = curl.exe -s "$base/api/requests/$id10/attachments" -H "Authorization: Bearer $st" 2>$null
    Check '附件清单包含刚上传的文件' ($listJson -match '"fileName"') "响应 $listJson"

    $outFile = Join-Path $env:TEMP "smoke_download.png"
    $dlCode = curl.exe -s -o $outFile -w "%{http_code}" "$base/api/attachments/$attachmentId" -H "Authorization: Bearer $st" 2>$null
    Check '本人可下载附件' ("$dlCode" -eq '200') "HTTP $dlCode"

    $s2 = Login '2024001002'
    $denyJson = curl.exe -s "$base/api/attachments/$attachmentId" -H "Authorization: Bearer $s2" 2>$null
    Check '他人下载附件被拒绝（业务码 403）' ($denyJson -match '"code":403') "响应 $denyJson"

    Remove-Item $png, $outFile -Force -ErrorAction SilentlyContinue

    Write-Host "`n== 7. 归档与撤销 ==" -ForegroundColor Cyan
    $ar = Api 'POST' "/api/requests/$id3/archive" '' $ad
    Check '管理员归档' ($ar.code -eq 0) "$($ar.code) $($ar.message)"

    $r1 = Api 'POST' '/api/requests' (LeaveBody "$(D(100))T08:20:00" "$(D(100))T18:10:00" 'NO' @{
        reason = '冒烟-撤销'
    }) $st
    Check '1 天申请提交成功' ($r1.code -eq 0) "$($r1.code) $($r1.message)"
    $rv = Api 'POST' "/api/requests/$($r1.data)/revoke" '' $st
    Check '请假开始前可撤销' ($rv.code -eq 0) "$($rv.code) $($rv.message)"

    Write-Host "`n== 8. 岗位查询、职责工作台与统计 ==" -ForegroundColor Cyan
    $at = Login 'attendance1'
    $df = Login 'dorm1'
    $mg = Login 'manager1'

    # 8.1 考勤：学院范围展开 + 专业/年级筛选
    $af = Api 'GET' '/api/duty/attendance/filters' $null $at
    Check '考勤筛选项返回专业与年级' ($af.code -eq 0 -and @($af.data.majors).Count -ge 1 -and @($af.data.grades).Count -ge 1) "$($af.code) majors=$(@($af.data.majors).Count) grades=$(@($af.data.grades).Count)"
    $ac = Api 'GET' '/api/duty/attendance/classes' $null $at
    $acItems = @($ac.data.items)
    Check '考勤班级总览返回在册/在假/待审' ($ac.code -eq 0 -and $acItems.Count -ge 1 -and $null -ne $acItems[0].studentCount -and $null -ne $acItems[0].onLeaveCount) "$($ac.code) items=$($acItems.Count)"
    $afMajor = @($af.data.majors)[0].majorId
    $acMajor = Api 'GET' "/api/duty/attendance/classes?majorId=$afMajor" $null $at
    Check '考勤按专业筛选生效' ($acMajor.code -eq 0 -and @($acMajor.data.items).Count -ge 1 -and @($acMajor.data.items).Count -le $acItems.Count) "筛选后 $(@($acMajor.data.items).Count) / 全部 $($acItems.Count)"
    $acDeny = Api 'GET' '/api/duty/attendance/classes' $null $st
    Check '学生访问考勤班级总览被拒绝' ($acDeny.code -eq 403) "$($acDeny.code) $($acDeny.message)"

    # 8.2 职责工作台：班级列表 + 名册（摘要恒为全班口径）
    $sc = Api 'GET' '/api/scope/classes' $null $te
    $scItems = @($sc.data.items)
    Check '辅导员职责班级非空' ($sc.code -eq 0 -and $scItems.Count -ge 1) "$($sc.code) items=$($scItems.Count)"
    $sid = $scItems[0].classId
    $roster = Api 'GET' "/api/scope/classes/$sid/students" $null $te
    $rs = $roster.data.summary
    Check '名册返回在册数且命中数等于行数' ($roster.code -eq 0 -and $rs.studentCount -ge 1 -and $rs.matched -eq @($roster.data.students).Count) "在册 $($rs.studentCount) 命中 $($rs.matched) 行 $(@($roster.data.students).Count)"
    $kwMiss = Api 'GET' "/api/scope/classes/$sid/students?keyword=zzz_no_such_student" $null $te
    Check '关键字无命中时在册口径不变' ($kwMiss.code -eq 0 -and $kwMiss.data.summary.studentCount -eq $rs.studentCount -and $kwMiss.data.summary.matched -eq 0) "在册 $($kwMiss.data.summary.studentCount) 命中 $($kwMiss.data.summary.matched)"
    $rosterDeny = Api 'GET' '/api/scope/classes/5/students' $null $te
    Check '越权班级名册返回 403' ($rosterDeny.code -eq 403) "$($rosterDeny.code) $($rosterDeny.message)"

    # 8.3 查寝：区/栋/层/房号四级定位（全校）
    $dfi = Api 'GET' '/api/duty/dorm/filters' $null $df
    Check '查寝筛选项返回区/栋/层' ($dfi.code -eq 0 -and @($dfi.data.areas).Count -ge 1 -and @($dfi.data.floors).Count -ge 1) "$($dfi.code) areas=$(@($dfi.data.areas).Count) floors=$(@($dfi.data.floors).Count)"
    $dr = Api 'GET' '/api/duty/dorm/rooms' $null $df
    $drRooms = @($dr.data.rooms)
    Check '查寝全校检索返回房间与楼层字段' ($dr.code -eq 0 -and $drRooms.Count -ge 1 -and $null -ne $drRooms[0].floorNo -and $null -ne $drRooms[0].area) "$($dr.code) rooms=$($drRooms.Count)"
    $floorTwo = Api 'GET' '/api/duty/dorm/rooms?floorNo=2' $null $df
    $f2 = @($floorTwo.data.rooms)
    $wrongFloor = @($f2 | Where-Object { $_.floorNo -ne 2 }).Count
    Check '按层筛选只返回该层房间' ($floorTwo.code -eq 0 -and $f2.Count -ge 1 -and $wrongFloor -eq 0) "房间 $($f2.Count) 错层 $wrongFloor"
    $missHit = Api 'GET' '/api/duty/dorm/rooms?keyword=zzz_no_such_room' $null $df
    Check '查寝关键字无命中返回空集' ($missHit.code -eq 0 -and @($missHit.data.rooms).Count -eq 0) "$($missHit.code) rooms=$(@($missHit.data.rooms).Count)"
    $dormDeny = Api 'GET' '/api/duty/dorm/rooms' $null $st
    Check '学生访问查寝视图被拒绝' ($dormDeny.code -eq 403) "$($dormDeny.code) $($dormDeny.message)"

    # 8.4 学院统计：班级锚点、明细、个人聚合
    $sg = Api 'GET' '/api/admin/stats' $null $mg
    $byClass = @($sg.data.byClass)
    Check '学院统计班级分布带 classId 锚点' ($sg.code -eq 0 -and $byClass.Count -ge 1 -and $null -ne $byClass[0].classId) "$($sg.code) rows=$($byClass.Count)"
    $kpi = $sg.data.kpi
    Check '统计 KPI 返回在册数与请假率' ($null -ne $kpi -and $kpi.studentCount -ge 1 -and $null -ne $kpi.leaveRate) "studentCount=$($kpi.studentCount) leaveRate=$($kpi.leaveRate)"
    $hasTimeliness = ($null -ne $kpi) -and ($kpi.PSObject.Properties.Name -contains 'avgApproveHours') -and ($kpi.PSObject.Properties.Name -contains 'onTimeRate')
    Check '统计 KPI 返回审批时效与销假及时率字段' $hasTimeliness "kpi=$($kpi | ConvertTo-Json -Compress)"
    $cid = $byClass[0].classId
    $sreq = Api 'GET' "/api/admin/stats/requests?classId=$cid" $null $mg
    $sreqItems = @($sreq.data.items)
    Check '统计明细可按班级下钻' ($sreq.code -eq 0 -and $sreqItems.Count -ge 1) "$($sreq.code) items=$($sreqItems.Count)"
    $fields = if ($sreqItems.Count -ge 1) { $sreqItems[0].PSObject.Properties.Name } else { @() }
    Check '统计明细不含请假原因/去向' ($fields -notcontains 'reason' -and $fields -notcontains 'destination') "字段 $($fields -join ',')"
    $stuId = if ($sreqItems.Count -ge 1) { $sreqItems[0].studentId } else { 0 }
    $sdet = Api 'GET' "/api/admin/stats/student?studentId=$stuId" $null $mg
    Check '个人聚合返回次数与总天数' ($sdet.code -eq 0 -and $null -ne $sdet.data.times -and $null -ne $sdet.data.totalDays) "$($sdet.code)"
    $statsDeny = Api 'GET' '/api/admin/stats' $null $st
    Check '学生访问学院统计被拒绝' ($statsDeny.code -eq 403) "$($statsDeny.code) $($statsDeny.message)"

    # 8.5 留痕：查寝检索与个人统计访问都应写入审计
    $audDorm = Api 'GET' '/api/admin/audit-logs?pageSize=20&action=DORM_ROSTER_VIEW' $null $ad
    Check '查寝检索写入 DORM_ROSTER_VIEW 审计' ($audDorm.code -eq 0 -and $audDorm.data.total -ge 1) "$($audDorm.code) total=$($audDorm.data.total)"
    $audStu = Api 'GET' '/api/admin/audit-logs?pageSize=20&action=STATS_STUDENT_VIEW' $null $ad
    Check '个人统计访问写入 STATS_STUDENT_VIEW 审计' ($audStu.code -eq 0 -and $audStu.data.total -ge 1) "$($audStu.code) total=$($audStu.data.total)"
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
