$ErrorActionPreference = 'Stop'
# 默认打 8080；可用环境变量指向临时实例（例如先在新 jar 上验证再切换）
$base = if ($env:SMOKE_BASE) { "$($env:SMOKE_BASE)/api" } else { 'http://127.0.0.1:8080/api' }
$log = Join-Path $PSScriptRoot 'simulate-leave-log.json'
$results = New-Object System.Collections.Generic.List[object]

function Login($username) {
    $body = @{ username = $username; password = '12345678' } | ConvertTo-Json
    (Invoke-RestMethod -Method Post -Uri "$base/auth/login" -ContentType 'application/json' -Body $body).data
}
function AuthHeaders($token) { @{ Authorization = "Bearer $token" } }
function Record($name, $ok, $detail) {
    $results.Add([pscustomobject]@{ name = $name; ok = [bool]$ok; detail = $detail })
    $tag = if ($ok) { 'PASS' } else { 'FAIL' }
    Write-Host "$tag $name :: $detail"
}
function GetErrorBody($err) {
    try {
        $resp = $err.Exception.Response
        if ($null -eq $resp) { return @{ http = $null; body = $err.Exception.Message } }
        $reader = New-Object IO.StreamReader($resp.GetResponseStream())
        $text = $reader.ReadToEnd()
        return @{ http = [int]$resp.StatusCode; body = $text }
    } catch { return @{ http = $null; body = $err.Exception.Message } }
}

try {
    $student = Login '2024001001'
    $counselor = Login 'teacher1'
    $leader = Login 'leader1'
    $admin = Login 'admin1'
    Record 'login four roles' ($student.token -and $counselor.token -and $leader.token -and $admin.token) 'student/counselor/leader/admin tokens returned'

    $submitBody = @{
        leaveTypeId = 1
        leaveDate = '2026-12-01'
        periodSlot = 'MORNING'
        offCampus = 'YES'
        departureTime = '2026-12-01T08:20:00'
        plannedReturnTime = '2026-12-01T12:00:00'
        destination = 'First Municipal Hospital'
        reason = 'Acute gastroenteritis; hospital observation; diagnosis attached.'
    } | ConvertTo-Json
    $submitted = Invoke-RestMethod -Method Post -Uri "$base/requests" -Headers (AuthHeaders $student.token) -ContentType 'application/json' -Body $submitBody
    $id = [long]$submitted.data
    Record 'submit half-day sick leave (off campus)' ($submitted.code -eq 0 -and $id -gt 0) "id=$id"

    $uploadRaw = curl.exe -s -X POST "$base/requests/$id/attachments" -H "Authorization: Bearer $($student.token)" -F "file=@$PSScriptRoot\simulate-fixture.png"
    $upload = $uploadRaw | ConvertFrom-Json
    $attId = if ($upload.data) { $upload.data.id } else { $null }
    Record 'upload diagnosis attachment' ($upload.code -eq 0 -and $attId) "attachmentId=$attId"

    $detail1 = Invoke-RestMethod -Method Get -Uri "$base/requests/$id" -Headers (AuthHeaders $student.token)
    $steps1 = Invoke-RestMethod -Method Get -Uri "$base/requests/$id/steps" -Headers (AuthHeaders $student.token)
    $stepItems1 = @($steps1.data)
    $roles1 = @($stepItems1 | ForEach-Object { $_.approverRoleCodeSnapshot })
    Record 'half-day route is single level (counselor)' ($stepItems1.Count -eq 1 -and $roles1[0] -eq 'COUNSELOR') "steps=$($stepItems1.Count), roles=$($roles1 -join ',')"
    Record 'status and days after submit' ($detail1.data.status -eq 'PENDING' -and $detail1.data.days -eq 1) "status=$($detail1.data.status), days=$($detail1.data.days)"
    Record 'fixed slot times applied' ($detail1.data.startTime -like '*T08:20*' -and $detail1.data.endTime -like '*T12:00*') "start=$($detail1.data.startTime), end=$($detail1.data.endTime)"
    Record 'off-campus fields stored' ($detail1.data.offCampus -eq 'YES' -and $detail1.data.destination -eq 'First Municipal Hospital') "offCampus=$($detail1.data.offCampus), dest=$($detail1.data.destination)"

    $cPending = Invoke-RestMethod -Method Get -Uri "$base/requests/pending?page=1&pageSize=20" -Headers (AuthHeaders $counselor.token)
    Record 'counselor pending contains request' (@($cPending.data | Where-Object { $_.id -eq $id }).Count -eq 1) "pending count=$(@($cPending.data).Count)"

    try {
        Invoke-RestMethod -Method Post -Uri "$base/requests/$id/approve" -Headers (AuthHeaders $student.token) -ContentType 'application/json' -Body '{"action":"APPROVE","comment":"student cannot approve"}' | Out-Null
        Record 'student cannot approve' $false 'student approval was not rejected'
    } catch {
        $e = GetErrorBody $_
        Record 'student cannot approve' ($e.body -match '"code":403') "http=$($e.http), body=$($e.body)"
    }

    $approve1 = Invoke-RestMethod -Method Post -Uri "$base/requests/$id/approve" -Headers (AuthHeaders $counselor.token) -ContentType 'application/json' -Body '{"action":"APPROVE","comment":"Verified; approved."}'
    $detail2 = Invoke-RestMethod -Method Get -Uri "$base/requests/$id" -Headers (AuthHeaders $counselor.token)
    Record 'counselor approval yields APPROVED (single level)' ($approve1.code -eq 0 -and $detail2.data.status -eq 'APPROVED') "status=$($detail2.data.status)"

    $lPending = Invoke-RestMethod -Method Get -Uri "$base/requests/pending?page=1&pageSize=20" -Headers (AuthHeaders $leader.token)
    Record 'leader is not in the route' (@($lPending.data | Where-Object { $_.id -eq $id }).Count -eq 0) "leader pending count=$(@($lPending.data).Count)"

    # 固定班次下每单只走辅导员一级，院领导不在路由内：另起一单在「审批中」状态下验证会被拒绝
    $routeBody = @{
        leaveTypeId = 2
        leaveDate = '2026-12-18'
        periodSlot = 'MORNING'
        offCampus = 'NO'
        reason = 'Route membership check.'
    } | ConvertTo-Json
    $routeReq = Invoke-RestMethod -Method Post -Uri "$base/requests" -Headers (AuthHeaders $student.token) -ContentType 'application/json' -Body $routeBody
    $routeId = [long]$routeReq.data
    try {
        Invoke-RestMethod -Method Post -Uri "$base/requests/$routeId/approve" -Headers (AuthHeaders $leader.token) -ContentType 'application/json' -Body '{"action":"APPROVE","comment":"not in route"}' | Out-Null
        Record 'leader outside route cannot approve' $false 'leader approval was not rejected'
    } catch {
        $e = GetErrorBody $_
        Record 'leader outside route cannot approve' ($e.body -match '"code":403') "http=$($e.http), body=$($e.body)"
    }

    $notices = Invoke-RestMethod -Method Get -Uri "$base/notifications?page=1&pageSize=50" -Headers (AuthHeaders $student.token)
    $noticeTypes = @($notices.data.items | ForEach-Object { $_.type })
    Record 'student receives approval notification' ($noticeTypes -contains 'LEAVE_APPROVE') "notice types=$($noticeTypes -join ',')"

    $check = Invoke-RestMethod -Method Post -Uri "$base/requests/$id/check-in" -Headers (AuthHeaders $student.token) -ContentType 'application/json' -Body '{"actualReturnTime":"2026-12-01T11:40:00","note":"Returned; recovered."}'
    Record 'student confirms return' ($check.code -eq 0) "checkIn=$($check.data | ConvertTo-Json -Compress)"

    $cCheck = Invoke-RestMethod -Method Get -Uri "$base/requests/check-in/pending?page=1&pageSize=20" -Headers (AuthHeaders $counselor.token)
    Record 'counselor check-in pending' (@($cCheck.data.items | Where-Object { $_.id -eq $id -or $_.requestId -eq $id }).Count -ge 1) "pending total=$($cCheck.data.total)"

    $verify = Invoke-RestMethod -Method Post -Uri "$base/requests/$id/check-in/verify" -Headers (AuthHeaders $counselor.token) -ContentType 'application/json' -Body '{"result":"RETURNED","verifiedReturnTime":"2026-12-01T11:40:00","note":"Return verified."}'
    $detail4 = Invoke-RestMethod -Method Get -Uri "$base/requests/$id" -Headers (AuthHeaders $student.token)
    Record 'counselor verification completes return' ($verify.code -eq 0 -and $detail4.data.status -eq 'COMPLETED') "status=$($detail4.data.status)"

    $preview = Invoke-WebRequest -Method Get -Uri "$base/attachments/$attId/preview" -Headers (AuthHeaders $student.token) -UseBasicParsing
    Record 'student can preview attachment' ($preview.StatusCode -eq 200 -and $preview.Headers['Content-Type'] -match 'image') "http=$($preview.StatusCode), type=$($preview.Headers['Content-Type'])"

    try {
        Invoke-WebRequest -Method Get -Uri "$base/requests/$id" -Headers (AuthHeaders $admin.token) -UseBasicParsing | Out-Null
        Record 'admin cannot open request detail' $false 'admin detail was not rejected'
    } catch {
        $e = GetErrorBody $_
        Record 'admin cannot open request detail' ($e.body -match '"code":403') "http=$($e.http), body=$($e.body)"
    }

    try {
        Invoke-WebRequest -Method Get -Uri "$base/attachments/$attId/preview" -Headers (AuthHeaders $admin.token) -UseBasicParsing | Out-Null
        Record 'admin cannot preview medical attachment' $false 'admin preview was not rejected'
    } catch {
        $e = GetErrorBody $_
        Record 'admin cannot preview medical attachment' ($e.body -match '"code":403') "http=$($e.http), body=$($e.body)"
    }

    $archive = Invoke-RestMethod -Method Post -Uri "$base/requests/$id/archive" -Headers (AuthHeaders $admin.token)
    Record 'admin archives request' ($archive.code -eq 0) "archive=$($archive.code)"

    $sickNoAttachment = @{
        leaveTypeId = 1
        leaveDate = '2026-11-20'
        periodSlot = 'MORNING'
        offCampus = 'NO'
        reason = 'Sick leave without diagnosis attachment.'
    } | ConvertTo-Json
    $noAtt = Invoke-RestMethod -Method Post -Uri "$base/requests" -Headers (AuthHeaders $student.token) -ContentType 'application/json' -Body $sickNoAttachment
    $noAttId = [long]$noAtt.data
    Record 'sick leave can be created before proof upload' ($noAtt.code -eq 0 -and $noAttId -gt 0) "id=$noAttId (upload happens after create)"

    try {
        Invoke-RestMethod -Method Post -Uri "$base/requests/$noAttId/approve" -Headers (AuthHeaders $counselor.token) -ContentType 'application/json' -Body '{"action":"APPROVE","comment":"should be blocked"}' | Out-Null
        Record 'first approval blocked without diagnosis' $false 'counselor approved a sick leave without attachment'
    } catch {
        $e = GetErrorBody $_
        Record 'first approval blocked without diagnosis' ($e.body -match '"code":400') "http=$($e.http), body=$($e.body)"
    }

    $noAttUploadRaw = curl.exe -s -X POST "$base/requests/$noAttId/attachments" -H "Authorization: Bearer $($student.token)" -F "file=@$PSScriptRoot\simulate-fixture.png"
    $noAttUpload = $noAttUploadRaw | ConvertFrom-Json
    $noAttApprove = Invoke-RestMethod -Method Post -Uri "$base/requests/$noAttId/approve" -Headers (AuthHeaders $counselor.token) -ContentType 'application/json' -Body '{"action":"APPROVE","comment":"proof uploaded; approved."}'
    Record 'approval passes after proof upload' ($noAttUpload.code -eq 0 -and $noAttApprove.code -eq 0) "upload=$($noAttUpload.code), approve=$($noAttApprove.code)"

    $results | ConvertTo-Json -Depth 5 | Set-Content -Path $log -Encoding utf8
    Write-Host "`n===== SUMMARY ====="
    Write-Host ("PASS={0} FAIL={1}" -f (@($results | Where-Object { $_.ok }).Count), (@($results | Where-Object { -not $_.ok }).Count))
    Write-Host "log=$log"
} catch {
    Write-Host "FATAL: $($_.Exception.Message)"
    Write-Host $_.ScriptStackTrace
    $results | ConvertTo-Json -Depth 5 | Set-Content -Path $log -Encoding utf8
    exit 1
}





