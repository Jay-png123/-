<#
.SYNOPSIS
    复现「不离校请假不应出现在逾期销假列表」的审计问题。

.DESCRIPTION
    场景：学生提交 offCampus=NO（不离校）的一天事假 → 教师审批通过 →
    人为把时段回拨到 5 天前、状态置为 ON_LEAVE → 查询 /requests/check-in/overdue。
    期望：该单 **不应** 出现在逾期列表中；对它调用 overdue-review 应返回 4xx。

    该脚本依赖直接改库模拟"历史遗留脏数据"，仅用于本地复现与回归验证。

.PARAMETER DbPassword
    本机 MySQL root 口令。不传则交互输入（与 start-demo.ps1 一致，不在脚本中留存明文口令）。

.PARAMETER MysqlExe
    mysql 客户端路径，默认取 start-demo.ps1 中登记的路径。

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File .\repro-no-offcampus.ps1 -DbPassword 123456
#>
[CmdletBinding()]
param(
    [string]$DbPassword,
    [string]$MysqlExe = 'D:\Mysql\mysql-8.0.36-winx64\bin\mysql.exe',
    [string]$Base = 'http://127.0.0.1:8080/api',
    [string]$DemoDb = 'leave_approval_demo_v1',
    [string]$StudentNo = '2024001001',
    [string]$TeacherNo = 'teacher1',
    [string]$DemoPassword = '12345678'
)

$ErrorActionPreference = 'Stop'

function Login($u) {
    $b = @{ username = $u; password = $DemoPassword } | ConvertTo-Json
    (Invoke-RestMethod -Method Post -Uri "$Base/auth/login" -ContentType 'application/json; charset=utf-8' `
        -Body ([Text.Encoding]::UTF8.GetBytes($b))).data
}
function Auth($t) { @{ Authorization = "Bearer $t" } }

if (-not $DbPassword) {
    $DbPassword = Read-Host '请输入本机 MySQL root 口令'
}

$s = Login $StudentNo
$t = Login $TeacherNo

$body = @{
    leaveTypeId = 2
    startTime   = (Get-Date).ToString('yyyy-MM-dd') + 'T08:20:00'
    endTime     = (Get-Date).ToString('yyyy-MM-dd') + 'T18:10:00'
    offCampus   = 'NO'
    reason      = '审计复现：不离校一天事假'
} | ConvertTo-Json

$r = Invoke-RestMethod -Method Post -Uri "$Base/requests" -Headers (Auth $s.token) `
    -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($body))
$id = [long]$r.data

Invoke-RestMethod -Method Post -Uri "$Base/requests/$id/approve" -Headers (Auth $t.token) `
    -ContentType 'application/json; charset=utf-8' `
    -Body ([Text.Encoding]::UTF8.GetBytes((@{ action = 'APPROVE'; comment = '同意' } | ConvertTo-Json))) | Out-Null

Write-Output "id=$id approved"

# 回拨时段并置为在假状态，模拟历史遗留脏数据
& $MysqlExe -uroot "-p$DbPassword" -e "USE $DemoDb; UPDATE leave_request_revision SET start_time=DATE_SUB(NOW(), INTERVAL 5 DAY), end_time=DATE_SUB(NOW(), INTERVAL 4 DAY) WHERE request_id=$id AND revision_no=1; UPDATE leave_request SET status='ON_LEAVE' WHERE id=$id;" 2>&1 |
    Where-Object { $_ -notmatch 'Using a password' }

$over = Invoke-RestMethod -Method Get -Uri "$Base/requests/check-in/overdue?page=1&pageSize=20" -Headers (Auth $t.token)
$row = @($over.data.items) | Where-Object { $_.requestId -eq $id }
Write-Output ("overdue contains NO leave: " + [bool]$row + " total=" + $over.data.total)

$vr = @{
    result             = 'RETURNED'
    verifiedReturnTime = (Get-Date).AddDays(-4).ToString('yyyy-MM-ddTHH:mm:ss')
    note               = '审计复现'
} | ConvertTo-Json

try {
    Invoke-RestMethod -Method Post -Uri "$Base/requests/$id/check-in/overdue-review" -Headers (Auth $t.token) `
        -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($vr)) | Out-Null
    Write-Output 'overdue review unexpectedly succeeded'
} catch {
    $resp = $_.Exception.Response
    $sr = New-Object IO.StreamReader($resp.GetResponseStream())
    Write-Output ("overdue review status=" + [int]$resp.StatusCode + " body=" + $sr.ReadToEnd())
}
