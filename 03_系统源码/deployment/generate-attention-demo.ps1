<#
  关注提示演示样本（可选，不属于系统功能）。

  默认演示库里的请假记录是"每人一次"的均匀样本，所以「请假分析」里的关注提示
  永远是 0 人——规则没触发，不是页面没做完。本脚本给一名学生补 4 条已批准的
  当天事假（08:20–18:10，系统按 0.5 天计），全部落在周一或周五，用来演示关注提示到底长什么样：
    高频请假（4 次，高于同班均值）+ 周末搭桥（4 次都贴着周一/周五）+ 碎片化请假（4 次都是半天）+ 假别集中（全是事假）
  → 该生会被标为「建议核实」，并在抽屉里逐条给出理由。

  用法（先确保后端 8080 在跑）：
    powershell -ExecutionPolicy Bypass -File .\generate-attention-demo.ps1 -DryRun   # 只看要建哪几天
    powershell -ExecutionPolicy Bypass -File .\generate-attention-demo.ps1            # 真正写入
    powershell -ExecutionPolicy Bypass -File .\generate-attention-demo.ps1 -Username 2024011004

  注意：
    1. 只写演示库 leave_approval_demo_v1；脚本重复执行会跳过已存在的同日申请。
    2. 请假开始日期必须晚于今天（后端禁止补历史），演示前请确认这些日期仍在
       你要展示的月份里；跨月时页面切到对应月份即可。
    3. 若要撤销，按脚本最后打印的单号在「管理后台 → 归档」或直接重置演示库处理。
#>
param(
    [string]$Base = 'http://127.0.0.1:8080/api',
    [string]$Username = '2024011004',
    [string]$Password = '12345678',
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

function Login($name) {
    $body = @{ username = $name; password = $Password } | ConvertTo-Json
    (Invoke-RestMethod -Method Post -Uri "$Base/auth/login" -ContentType 'application/json' -Body $body).data
}
function Headers($token) { @{ Authorization = "Bearer $token" } }

# 下一个周几（1=周一 … 7=周日）；返回 date
function NextWeekday([datetime]$from, [int]$dow) {
    $delta = ($dow - [int]$from.DayOfWeek + 7) % 7
    if ($delta -eq 0) { $delta = 7 }
    $from.Date.AddDays($delta)
}

$today = (Get-Date).Date
$mon = NextWeekday $today 1
$fri = NextWeekday $today 5
$dates = @($mon, $fri, $mon.AddDays(7), $fri.AddDays(7))

Write-Host "目标学生：$Username" -ForegroundColor Cyan
Write-Host "计划请假：$(($dates | ForEach-Object { $_.ToString('yyyy-MM-dd (ddd)') }) -join '、')" -ForegroundColor Cyan
if ($DryRun) {
    Write-Host 'DryRun：未写入任何数据。' -ForegroundColor Yellow
    exit 0
}

$student = Login $Username
if (-not $student.token) { throw "学生 $Username 登录失败" }
$counselor = Login 'teacher1'
if (-not $counselor.token) { throw '辅导员 teacher1 登录失败（本脚本假定该生由 teacher1 带班）' }

# 已有申请按开始日期去重，避免重复执行叠加记录
$mine = (Invoke-RestMethod -Method Get -Uri "$Base/requests/mine?page=1&pageSize=100" -Headers (Headers $student.token)).data
$existing = @{}
foreach ($item in @($mine.items)) {
    if ($item.startTime) { $existing[([datetime]$item.startTime).ToString('yyyy-MM-dd')] = $true }
}

$created = New-Object System.Collections.Generic.List[object]
foreach ($date in $dates) {
    $day = $date.ToString('yyyy-MM-dd')
    if ($existing.ContainsKey($day)) {
        Write-Host "跳过 $day（已有申请）" -ForegroundColor DarkGray
        continue
    }
    $start = "$day`T08:20:00"
    $end = "$day`T18:10:00"
    $body = @{
        leaveTypeId = 2
        startTime   = $start
        endTime     = $end
        offCampus   = 'YES'
        destination = '家中'
        reason      = '家中有事需要本人回去处理，当天可返回学校。'
    } | ConvertTo-Json
    try {
        $submitted = Invoke-RestMethod -Method Post -Uri "$Base/requests" -Headers (Headers $student.token) -ContentType 'application/json' -Body $body
        $id = [long]$submitted.data
        Invoke-RestMethod -Method Post -Uri "$Base/requests/$id/approve" -Headers (Headers $counselor.token) `
            -ContentType 'application/json' -Body '{"action":"APPROVE","comment":"演示样本：核验通过，同意请假。"}' | Out-Null
        $detail = (Invoke-RestMethod -Method Get -Uri "$Base/requests/$id" -Headers (Headers $counselor.token)).data
        $created.Add([pscustomobject]@{ id = $id; day = $day; status = $detail.status })
        Write-Host "PASS $day id=$id status=$($detail.status)" -ForegroundColor Green
    } catch {
        Write-Host "FAIL $day $($_.Exception.Message)" -ForegroundColor Red
    }
}

Write-Host "`n完成 $($created.Count) 条。打开教师端「请假分析」，切到 $($dates[0].ToString('yyyy-MM')) 即可看到该生被标为「建议核实」。" -ForegroundColor Cyan
if ($created.Count) {
    Write-Host ("单号：" + (($created | ForEach-Object { $_.id }) -join '、'))
    Write-Host '撤销提示：演示库重置（start-demo.ps1 -ResetData）会同时清掉其它手工数据，请谨慎使用。' -ForegroundColor DarkGray
}
