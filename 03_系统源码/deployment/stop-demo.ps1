# 停止由 start-demo.ps1 启动的前后端进程
$deployDir = $PSScriptRoot
foreach ($name in @('.run-backend.pid', '.run-frontend.pid')) {
    $file = Join-Path $deployDir $name
    if (-not (Test-Path $file)) { continue }
    $pidValue = (Get-Content $file -Raw).Trim()
    if (-not $pidValue) { continue }
    try {
        Stop-Process -Id ([int]$pidValue) -Force -ErrorAction Stop
        Write-Host "已停止进程 $pidValue（$name）"
    } catch {
        Write-Host "进程 $pidValue 已不存在（$name）" -ForegroundColor DarkGray
    }
    Remove-Item $file -Force -ErrorAction SilentlyContinue
}
