# 停止由 start-demo.ps1 启动的前后端进程（递归终止整棵进程树，避免前端 npm/node 子进程残留）
$deployDir = $PSScriptRoot

function Stop-ProcessTree {
    param([int]$RootId)
    # 先收集所有后代（按父子关系递归），再从叶子向上终止
    $children = @{}
    foreach ($p in Get-CimInstance Win32_Process) {
        if ($p.ParentProcessId) {
            $children[$p.ParentProcessId] = @($children[$p.ParentProcessId]) + $p.ProcessId
        }
    }
    $stack = New-Object System.Collections.Generic.Stack[int]
    $stack.Push($RootId)
    $tree = New-Object System.Collections.Generic.List[int]
    while ($stack.Count) {
        $cur = $stack.Pop()
        $tree.Add($cur)
        if ($children.ContainsKey($cur)) { foreach ($c in $children[$cur]) { $stack.Push($c) } }
    }
    # 从子到父终止
    for ($i = $tree.Count - 1; $i -ge 0; $i--) {
        try {
            Stop-Process -Id $tree[$i] -Force -ErrorAction Stop
        } catch { }
    }
}

foreach ($name in @('.run-backend.pid', '.run-frontend.pid')) {
    $file = Join-Path $deployDir $name
    if (-not (Test-Path $file)) { continue }
    $pidValue = (Get-Content $file -Raw).Trim()
    if (-not $pidValue) { continue }
    try {
        Stop-ProcessTree -RootId ([int]$pidValue)
        Write-Host "已停止进程树 $pidValue（$name）"
    } catch {
        Write-Host "进程 $pidValue 已不存在（$name）" -ForegroundColor DarkGray
    }
    Remove-Item $file -Force -ErrorAction SilentlyContinue
}

# 兜底：按端口清理可能残留的后端(8080)/前端(5173)监听进程
foreach ($port in @(8080, 5173)) {
    $conns = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
    foreach ($c in $conns) {
        try {
            Stop-Process -Id $c.OwningProcess -Force -ErrorAction Stop
            Write-Host "已清理端口 $port 残留进程 $($c.OwningProcess)"
        } catch { }
    }
}
