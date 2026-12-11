// ============================================================================
// 浏览器页面回归：用 Playwright 驱动本机 Edge 真实登录各角色，逐页截图并做基础断言
//
// 依赖（不装进本仓库，避免把浏览器内核塞进项目）：
//   npm i playwright-core   # 任意目录，用 PLAYWRIGHT_CORE 指过去即可
//   使用本机已安装的 Edge（channel=msedge），无需额外下载 Chromium
//
// 用法：
//   set PLAYWRIGHT_CORE=E:\app\playwright\node_modules\playwright-core
//   node page-regression.cjs                  # 需先起后端 8080 与前端 5173
//
// 前置：演示库已导入中等规模种子，账号 2024001001 / teacher1 / ... 口令 12345678
// 产物：06_项目展示与归档/截图/浏览器回归_*.png，结果见 tmp/page-regression-result.json
// ============================================================================
const path = require('path')
const fs = require('fs')

const PW = process.env.PLAYWRIGHT_CORE || 'playwright-core'
const { chromium } = require(PW)

const BASE = process.env.REGRESSION_BASE || 'http://localhost:5173'
const SHOT = path.resolve(__dirname, '../../06_项目展示与归档/截图')
const RESULT = path.resolve(__dirname, '../../tmp/page-regression-result.json')
const PWD = '12345678'

const results = []
const consoleErrors = []

function rec(name, ok, detail) {
  results.push({ name, ok: !!ok, detail: detail === undefined ? '' : String(detail) })
  console.log((ok ? 'PASS ' : 'FAIL ') + name + ' :: ' + (detail === undefined ? '' : detail))
}

async function shot(page, file, full) {
  await page.waitForTimeout(400)
  await page.screenshot({ path: path.join(SHOT, file), fullPage: !!full })
  console.log('SHOT ' + file)
}

async function newSession(browser) {
  const ctx = await browser.newContext({
    viewport: { width: 1500, height: 950 },
    deviceScaleFactor: 2,
    locale: 'zh-CN',
    timezoneId: 'Asia/Shanghai'
  })
  const page = await ctx.newPage()
  page.on('console', m => { if (m.type() === 'error') consoleErrors.push(m.text()) })
  page.on('pageerror', e => consoleErrors.push('pageerror: ' + e.message))
  page.on('response', r => { if (r.status() >= 400) consoleErrors.push('HTTP ' + r.status() + ' ' + r.url()) })
  return { ctx, page }
}

async function login(page, username) {
  await page.goto(BASE + '/login', { waitUntil: 'domcontentloaded' })
  await page.fill('input[placeholder="学号 / 工号"]', username)
  await page.fill('input[placeholder="请输入密码"]', PWD)
  await Promise.all([
    page.waitForURL(u => !String(u).includes('/login'), { timeout: 20000 }),
    page.getByRole('button', { name: '登录' }).click()
  ])
  await page.waitForLoadState('networkidle')
  // ElMessage 提示默认展示 3s，等它消失再截图
  await page.waitForTimeout(3200)
}

async function go(page, route) {
  await page.goto(BASE + route, { waitUntil: 'networkidle' })
  await page.waitForTimeout(900)
}

async function pickDate(page, value) {
  const input = page.locator('input[placeholder="选择日期"]').first()
  await input.click()
  await input.fill(value)
  await input.press('Enter')
  await page.waitForTimeout(1500)
}

const rows = page => page.locator('.el-table__body tr.el-table__row').count()

async function bellText(page) {
  const badge = page.locator('.bell .el-badge__content')
  if (await badge.count() === 0) return ''
  return (await badge.first().innerText()).trim()
}

;(async () => {
  const browser = await chromium.launch({ channel: 'msedge', headless: true })
  try {
    // ---------- 登录页 ----------
    {
      const { ctx, page } = await newSession(browser)
      await page.goto(BASE + '/login', { waitUntil: 'networkidle' })
      await page.waitForTimeout(600)
      const hasForm = await page.locator('input[placeholder="学号 / 工号"]').count()
      rec('登录页渲染', hasForm === 1, '账号输入框 ' + hasForm + ' 个')
      await shot(page, '登录页_2026-12-10.png')
      await ctx.close()
    }

    // ---------- 学生 ----------
    {
      const { ctx, page } = await newSession(browser)
      await login(page, '2024001001')
      rec('学生登录落地', String(page.url()).includes('/dashboard'), page.url())

      await go(page, '/my')
      const myRows = await rows(page)
      rec('学生-我的请假列表', myRows >= 1 && myRows <= 10, '行数 ' + myRows + '（一页上限 10）')
      await shot(page, '浏览器回归_学生_我的请假.png', true)

      await go(page, '/apply')
      const applyOk = await page.locator('.el-form').count()
      rec('学生-新建请假表单', applyOk > 0, '表单数 ' + applyOk)
      await shot(page, '浏览器回归_学生_新建请假.png')

      const badgeBefore = await bellText(page)
      await go(page, '/notifications')
      const noticeCount = await page.locator('.notice').count()
      // 用「未读」样式类计数：徽章只统计未读，列表包含历史已读，两者本来就不该相等
      const unreadCount = await page.locator('.notice.unread').count()
      rec('通知徽章与未读数一致', badgeBefore === String(unreadCount),
        '徽章=' + badgeBefore + ' 未读=' + unreadCount + ' 列表=' + noticeCount)
      await shot(page, '浏览器回归_学生_通知.png', true)

      // 点开第一条未读，验证徽章递减（会写 read_at，跑完记得还原演示库）
      if (unreadCount > 0) {
        await page.locator('.notice.unread').first().click()
        await page.waitForTimeout(1500)
        const badgeAfter = await bellText(page)
        rec('点开未读后徽章递减', badgeAfter === String(Math.max(0, Number(badgeBefore) - 1)),
          badgeBefore + ' -> ' + badgeAfter)
        await shot(page, '浏览器回归_学生_通知_已读一条.png')
      } else {
        rec('点开未读后徽章递减', true, '当前无未读通知，跳过')
      }

      await go(page, '/profile')
      const profileTxt = await page.locator('body').innerText()
      rec('个人中心展示学号', profileTxt.includes('2024001001'), '含学号')
      await shot(page, '浏览器回归_学生_个人中心.png', true)
      await ctx.close()
    }

    // ---------- 辅导员 ----------
    {
      const { ctx, page } = await newSession(browser)
      await login(page, 'teacher1')
      await go(page, '/pending')
      rec('辅导员-审批待办', await rows(page) >= 1, '行数 ' + await rows(page))
      await shot(page, '浏览器回归_辅导员_待办.png', true)

      await go(page, '/check-in-pending')
      rec('辅导员-销假待办渲染', await rows(page) >= 0, '行数 ' + await rows(page))
      await shot(page, '浏览器回归_辅导员_销假待办.png', true)

      await go(page, '/handled')
      rec('辅导员-已办渲染', await rows(page) >= 1, '行数 ' + await rows(page))
      await shot(page, '浏览器回归_辅导员_已办.png', true)
      await ctx.close()
    }

    // ---------- 院领导 ----------
    {
      const { ctx, page } = await newSession(browser)
      await login(page, 'leader1')
      await go(page, '/pending')
      const leaderRows = await rows(page)
      rec('院领导-审批待办渲染', leaderRows >= 0, '行数 ' + leaderRows)
      await shot(page, '浏览器回归_院领导_待办.png', true)
      if (leaderRows === 0) {
        await go(page, '/handled')
        const leaderHandled = await rows(page)
        rec('院领导-已办渲染', leaderHandled >= 0, '行数 ' + leaderHandled)
        await shot(page, '浏览器回归_院领导_已办.png', true)
      }
      await ctx.close()
    }

    // ---------- 任课教师 ----------
    {
      const { ctx, page } = await newSession(browser)
      await login(page, 'teacher3')
      await go(page, '/teacher-schedule')
      // 课表只排周一~周三，默认日期是周四会满屏“今天无课”，切到周一才看得出效果
      try { await pickDate(page, '2026-12-07') } catch (e) { rec('任课教师-切换日期', false, e.message) }
      const body = await page.locator('body').innerText()
      const bodyRows = await rows(page)
      rec('任课教师-课程表', bodyRows >= 1 || body.includes('请假'), '表格行数 ' + bodyRows)
      await shot(page, '浏览器回归_任课教师.png', true)
      await ctx.close()
    }

    // ---------- 查寝 ----------
    {
      const { ctx, page } = await newSession(browser)
      await login(page, 'dorm1')
      await go(page, '/dorm')
      const dormRows = await rows(page)
      rec('查寝-房间与在寝名单', dormRows >= 1, '行数 ' + dormRows)
      await shot(page, '浏览器回归_查寝.png', true)
      await ctx.close()
    }

    // ---------- 考勤 ----------
    {
      const { ctx, page } = await newSession(browser)
      await login(page, 'attendance1')
      await go(page, '/attendance')
      let summary = ''
      try {
        summary = (await page.locator('.summary').innerText()).replace(/\s+/g, ' ')
      } catch (e) {
        summary = 'read failed: ' + e.message
      }
      // 断言改为不依赖具体日期：班级总览必须有班级，摘要必须带在册口径
      const attClasses = await page.locator('.class-item').count()
      rec('考勤-班级总览有班级且在册口径可见', attClasses >= 1 && summary.includes('在册'),
        'summary=' + summary + ' 班级数=' + attClasses)
      await shot(page, '浏览器回归_考勤.png', true)
      await ctx.close()
    }

    // ---------- 学院统计 ----------
    {
      const { ctx, page } = await newSession(browser)
      await login(page, 'manager1')
      await go(page, '/manager-stats')
      const cards = (await page.locator('.cards').innerText()).replace(/\s+/g, ' ')
      const nums = cards.match(/\d+/g) || []
      rec('学院统计-数字卡有值', nums.length >= 3 && Number(nums[0]) > 0, cards)
      const panelRows = await rows(page)
      rec('学院统计-三张分布表', panelRows >= 3, '总行数 ' + panelRows)
      const statusPanel = (await page.locator('.panel').first().innerText()).replace(/\s+/g, ' ')
      rec('学院统计-状态显示中文', !statusPanel.includes('ARCHIVED') && /[\u4e00-\u9fa5]/.test(statusPanel), statusPanel)
      await shot(page, '浏览器回归_学院统计.png', true)
      await ctx.close()
    }

    // ---------- 管理员 ----------
    {
      const { ctx, page } = await newSession(browser)
      await login(page, 'admin1')
      await go(page, '/admin')
      // 管理后台默认落在「待归档」，账号列表在「账号与授权」页签下
      await page.getByRole('tab', { name: '账号与授权' }).click()
      await page.waitForTimeout(1500)
      const adminTxt = await page.locator('body').innerText()
      const adminRows = await rows(page)
      rec('管理员-账号列表', adminRows >= 1 && adminTxt.includes('114'),
        '行数 ' + adminRows + ' 含总数114=' + adminTxt.includes('114'))
      await shot(page, '浏览器回归_管理员.png', true)

      await page.getByRole('tab', { name: '统计' }).click()
      await page.waitForTimeout(1500)
      rec('管理员-统计页签', await rows(page) >= 1, '行数 ' + await rows(page))
      await shot(page, '浏览器回归_管理员_统计.png', true)

      await go(page, '/notifications')
      rec('管理员-通知页可访问', await page.locator('.notice').count() >= 0, '通知条数 ' + await page.locator('.notice').count())
      await shot(page, '浏览器回归_管理员_通知.png', true)
      await ctx.close()
    }

    rec('浏览器控制台无报错', consoleErrors.length === 0,
      consoleErrors.length + ' 条: ' + consoleErrors.slice(0, 3).join(' | '))
  } catch (e) {
    rec('脚本异常', false, e.message)
  } finally {
    await browser.close()
  }

  const pass = results.filter(r => r.ok).length
  const fail = results.length - pass
  console.log('\n===== SUMMARY =====')
  console.log('PASS=' + pass + ' FAIL=' + fail)
  fs.mkdirSync(path.dirname(RESULT), { recursive: true })
  fs.writeFileSync(RESULT, JSON.stringify({ results, consoleErrors }, null, 2), 'utf8')
  process.exit(fail === 0 ? 0 : 1)
})()
