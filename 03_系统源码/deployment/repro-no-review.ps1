<#
.SYNOPSIS
    复现「逾期销假核验不应命中不离校请假单」的审计问题。

.DESCRIPTION
    直接读取逾期销假列表，检查 requestId=11 的单据是否被错误纳入；
    随后尝试对它调用 /requests/{id}/check-in/overdue-review，
    期望返回 4xx（而非 200）。

    该脚本只读接口、不改库，可反复执行。

.PARAMETER Base
    后端 API 根地址，默认本地 8080。

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File .\repro-no-review.ps1
#>
[CmdletBinding()]
param(
    [string]$Base = 'http://127.0.0.1:8080/api',
    [string]$TeacherNo = 'teacher1',
    [string]$DemoPassword = '12345678',
    [int]$TargetRequestId = 11
)

$ErrorActionPreference = 'Stop'

function Login($u) {
    $b = @{ username = $u; password = $DemoPassword } | ConvertTo-Json
    (Invoke-RestMethod -Method Post -Uri "$Base/auth/login" -ContentType 'application/json; charset=utf-8' `
        -Body ([Text.Encoding]::UTF8.GetBytes($b))).data
}

$t = Login $TeacherNo
$h = @{ Authorization = "Bearer $($t.token)" }

$over = Invoke-RestMethod -Method Get -Uri "$Base/requests/check-in/overdue?page=1&pageSize=20" -Headers $h
$row = @($over.data.items) | Where-Object { $_.requestId -eq $TargetRequestId }
Write-Output ("overdue contains NO leave: " + [bool]$row + "; total=" + $over.data.total)

$vr = @{
    result             = 'RETURNED'
    verifiedReturnTime = (Get-Date).AddDays(-4).ToString('yyyy-MM-ddTHH:mm:ss')
    note               = '审计复现'
} | ConvertTo-Json

try {
    Invoke-RestMethod -Method Post -Uri "$Base/requests/$TargetRequestId/check-in/overdue-review" -Headers $h `
        -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($vr)) | Out-Null
    Write-Output 'overdue review unexpectedly succeeded'
} catch {
    $resp = $_.Exception.Response
    $sr = New-Object IO.StreamReader($resp.GetResponseStream())
    Write-Output ("status=" + [int]$resp.StatusCode + " body=" + $sr.ReadToEnd())
}
