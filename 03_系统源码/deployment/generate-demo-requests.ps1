<#
  演示申请夹具：在当前会话后端上生成一批覆盖多假别、多状态的请假申请，
  让学院统计页（KPI / 环图 / 排名 / 待办）在答辩时有样本。

  用法：
    powershell -ExecutionPolicy Bypass -File .\generate-demo-requests.ps1
    powershell -ExecutionPolicy Bypass -File .\generate-demo-requests.ps1 -Base http://127.0.0.1:8080

  约束（与后端口径一致，脚本据此设计，不要绕过）：
    1. 后端禁止开始日期早于今天，因此样本的开始时间均为今天及之后；
       本脚本无法回填“过去 30 天”的历史趋势，历史多天起伏需种子 / SQL 夹具。
    2. 审批动作由辅导员 teacher1 执行，仅其本班学生可被审批；跨班会返回 403，
       脚本会把该条记入失败明细，不中断其余样本。
    3. 病假（leaveTypeId=1）需先上传诊断证明，否则首审被 400 拦截；脚本对病假先传附件。
    4. 重复运行会重复造单；演示库重置（start-demo.ps1 -ResetData）后再跑本脚本。

  状态覆盖：PENDING(待办) / APPROVED / COMPLETED / REJECTED / RETURNED / REVOKED；
  假别覆盖：病假 / 事假 / 公假 / 其他。
#>
param(
    [string]$Base = 'http://127.0.0.1:8080/api',
    [string]$Password = '12345678'
)

$ErrorActionPreference = 'Stop'
$log = Join-Path $PSScriptRoot 'generate-demo-requests-log.json'
$fixture = Join-Path $PSScriptRoot 'simulate-fixture.png'
$results = New-Object System.Collections.Generic.List[object]

function Login($username) {
    $body = @{ username = $username; password = $Password } | ConvertTo-Json
    $resp = Invoke-RestMethod -Method Post -Uri "$Base/auth/login" -ContentType 'application/json' -Body $body
    return $resp.data
}
function Headers($token) { @{ Authorization = "Bearer $token" } }
function Record($plan, $ok, $detail) {
    $results.Add([pscustomobject]@{
        student = $plan.username; type = $plan.typeName; target = $plan.target; ok = [bool]$ok; detail = $detail
    })
    $tag = if ($ok) { 'PASS' } else { 'FAIL' }
    Write-Host "$tag $($plan.username) [$($plan.typeName) -> $($plan.target)] :: $detail"
}
function ReadErr($err) {
    try {
        $resp = $err.Exception.Response
        if ($null -eq $resp) { return $err.Exception.Message }
        $reader = New-Object IO.StreamReader($resp.GetResponseStream())
        return $reader.ReadToEnd()
    } catch { return $err.Exception.Message }
}
function DayStamp($offsetDays, $hour, $minute) {
    $d = (Get-Date).Date.AddDays($offsetDays)
    return $d.ToString("yyyy-MM-dd") + "T{0:00}:{1:00}:00" -f $hour, $minute
}

# 样本方案：offset=距今天数；len=跨几天；target=目标状态；attachment=病假是否先传附件
$plans = @(
    # 待办 PENDING（提交后停在审批中，2–3 条供审批中心待办）
    @{ username='2024011001'; typeId=2; typeName='事假';   offset=2; len=1; target='PENDING';   attachment=$false; reason='家中有事，需回家处理，已与班委请假。'; destination='家中' },
    @{ username='2024011002'; typeId=3; typeName='公假';   offset=3; len=1; target='PENDING';   attachment=$false; reason='参加校级学科竞赛集训，统一公假。';       destination='校竞赛中心' },
    @{ username='2024011005'; typeId=4; typeName='其他';   offset=1; len=1; target='PENDING';   attachment=$false; reason='办理个人证件相关手续，时间充裕后补说明。';   destination='政务大厅' },
    # 已批准 APPROVED（辅导员一级通过，未来开始）
    @{ username='2024011006'; typeId=1; typeName='病假';   offset=2; len=1; target='APPROVED';  attachment=$true;  reason='感冒发热，校医院建议休息一天，诊断证明见附件。'; destination='家中' },
    @{ username='2024011007'; typeId=2; typeName='事假';   offset=4; len=2; target='APPROVED';  attachment=$false; reason='陪同家属就医，需两天往返。';                     destination='市第一医院' },
    @{ username='2024011008'; typeId=3; typeName='公假';   offset=5; len=1; target='APPROVED';  attachment=$false; reason='代表学院参加校外交流活动。';                 destination='外校交流中心' },
    # 已销假 COMPLETED（通过 → 学生确认返校 → 辅导员核验，当天走完）
    @{ username='2024011009'; typeId=1; typeName='病假';   offset=0; len=1; target='COMPLETED'; attachment=$true;  reason='肠胃不适，居家休养，诊断证明见附件。';       destination='家中' },
    @{ username='2024011010'; typeId=2; typeName='事假';   offset=0; len=1; target='COMPLETED'; attachment=$false; reason='家中临时事务，当日处理完毕已返校。';         destination='家中' },
    @{ username='2024011011'; typeId=4; typeName='其他';   offset=0; len=1; target='COMPLETED'; attachment=$false; reason='办理户籍相关证明，当日返校销假。';           destination='派出所' },
    # 已驳回 REJECTED
    @{ username='2024011012'; typeId=2; typeName='事假';   offset=1; len=1; target='REJECTED';  attachment=$false; reason='事由说明不充分，缺少必要佐证。';             destination='—' },
    @{ username='2024011013'; typeId=3; typeName='公假';   offset=2; len=1; target='REJECTED';  attachment=$false; reason='公假依据不足，未附活动通知。';               destination='—' },
    # 退回补充 RETURNED
    @{ username='2024011014'; typeId=2; typeName='事假';   offset=1; len=1; target='RETURNED';  attachment=$false; reason='去向与返校时间待补充后重新提交。';           destination='—' },
    @{ username='2024011015'; typeId=3; typeName='公假';   offset=3; len=1; target='RETURNED';  attachment=$false; reason='活动安排与课程冲突，需补充说明。';           destination='—' },
    # 已撤销 REVOKED（学生本人提交后撤销）
    @{ username='2024011016'; typeId=2; typeName='事假';   offset=2; len=1; target='REVOKED';  attachment=$false; reason='计划变更，本人撤销申请。';                   destination='—' },
    @{ username='2024011017'; typeId=4; typeName='其他';   offset=1; len=1; target='REVOKED';  attachment=$false; reason='手续未办成，撤回申请。';                     destination='—' }
)

try {
    $counselor = Login 'teacher1'
    if (-not $counselor.token) { throw '辅导员 teacher1 登录失败' }

    foreach ($plan in $plans) {
        try {
            $student = Login $plan.username
            if (-not $student.token) { Record $plan $false '学生登录失败'; continue }

            $start = DayStamp $plan.offset 8 20
            $end = DayStamp ($plan.offset + $plan.len) 18 10
            $submitBody = @{
                leaveTypeId    = $plan.typeId
                startTime      = $start
                endTime        = $end
                offCampus      = 'YES'
                destination    = $plan.destination
                reason         = $plan.reason
            } | ConvertTo-Json

            $submitted = Invoke-RestMethod -Method Post -Uri "$Base/requests" -Headers (Headers $student.token) -ContentType 'application/json' -Body $submitBody
            $id = [long]$submitted.data
            if (-not $id -or $submitted.code -ne 0) { Record $plan $false "提交未返回单号: $($submitted | ConvertTo-Json -Compress)"; continue }

            if ($plan.attachment) {
                $upRaw = curl.exe -s -X POST "$Base/requests/$id/attachments" -H "Authorization: Bearer $($student.token)" -F "file=@$fixture"
                $up = $upRaw | ConvertFrom-Json
                if ($up.code -ne 0) { Record $plan $false "附件上传失败: $upRaw"; continue }
            }

            switch ($plan.target) {
                'PENDING' {
                    Record $plan $true "id=$id 待审批"
                }
                'APPROVED' {
                    Invoke-RestMethod -Method Post -Uri "$Base/requests/$id/approve" -Headers (Headers $counselor.token) -ContentType 'application/json' -Body '{"action":"APPROVE","comment":"核验通过，同意请假。"}' | Out-Null
                    Record $plan $true "id=$id 已批准"
                }
                'COMPLETED' {
                    Invoke-RestMethod -Method Post -Uri "$Base/requests/$id/approve" -Headers (Headers $counselor.token) -ContentType 'application/json' -Body '{"action":"APPROVE","comment":"核验通过，同意请假。"}' | Out-Null
                    $returnAt = DayStamp 0 17 0
                    Invoke-RestMethod -Method Post -Uri "$Base/requests/$id/check-in" -Headers (Headers $student.token) -ContentType 'application/json' -Body (@{ actualReturnTime=$returnAt; note='已返校。' } | ConvertTo-Json) | Out-Null
                    Invoke-RestMethod -Method Post -Uri "$Base/requests/$id/check-in/verify" -Headers (Headers $counselor.token) -ContentType 'application/json' -Body (@{ result='RETURNED'; verifiedReturnTime=$returnAt; note='返校情况属实。' } | ConvertTo-Json) | Out-Null
                    Record $plan $true "id=$id 已销假"
                }
                'REJECTED' {
                    Invoke-RestMethod -Method Post -Uri "$Base/requests/$id/approve" -Headers (Headers $counselor.token) -ContentType 'application/json' -Body '{"action":"REJECT","comment":"佐证不足，不予批准。"}' | Out-Null
                    Record $plan $true "id=$id 已驳回"
                }
                'RETURNED' {
                    Invoke-RestMethod -Method Post -Uri "$Base/requests/$id/approve" -Headers (Headers $counselor.token) -ContentType 'application/json' -Body '{"action":"RETURN","comment":"请补充材料后重新提交。"}' | Out-Null
                    Record $plan $true "id=$id 退回补充"
                }
                'REVOKED' {
                    Invoke-RestMethod -Method Post -Uri "$Base/requests/$id/revoke" -Headers (Headers $student.token) | Out-Null
                    Record $plan $true "id=$id 已撤销"
                }
            }
        } catch {
            Record $plan $false (ReadErr $_)
        }
    }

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
