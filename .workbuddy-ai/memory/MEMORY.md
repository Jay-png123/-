# 项目长期约定

## 信息呈现

- **信息价值三问**：一段文字/一个数字是否 (1) 提供别处没有的信息 (2) 随状态变化 (3) 此刻可行动。三问皆否 → 删，而不是改写成另一句废话。
- **合并布局前先列职责清单**：被删部件往往兼任多项职责（如左侧组织树 = 展示层级 + 提供选择），合并后必须逐项确认新归属，漏掉的那项会变成"用户找不到入口"。
- **"展开"≠"选择"**：浏览类动作（展开/收起）与定位类动作（跳到某个对象）必须拆成两个控件。
- **默认态要能一眼扫完**：默认展开到分支层而非叶子层，避免第一个分支吃掉首屏。
- 同一列内多处操作用 `margin-left: auto` 右对齐成列；数字列左对齐成列，档案类弱信息右对齐贴列尾。
- **横向对比是教师履职信息，不推给学生**：学生端只给自己的记录；"我在班里排第几""多少人比我少"会变成比较压力，也是评价越位。教师端也不要给裸均值/百分位，要给"信号 + 一句人话理由 + 全班位置（并列第 N / 共 M 人）"。
- **比较类口径必须写清分母**：同班均值不含本人、只取有记录的同学；小样本（<5 人）回退绝对阈值并在理由里说明；换月份后禁止继续写"本月/上月"，用实际月份做表头。

## 字号（v4 阶梯，theme.css）

页面标题 23 → 内容标题 15 → 正文 15 → 辅助 13.5 → 标签 13；表格正文 14 / 表头 13。
不要再在页面里写小于 12px 的字号。

## 用户偏好

- **范围/层级筛选用普通下拉**（学院 ▾ 专业 ▾ 班级 ▾ 并排一排，逐级联动、可清空），**不要树形选择器**（下拉里展开层级树）；层级浏览交给表格内的层级树 + 面包屑。
- 同一排的筛选控件优先挤在一行不换行；操作类按钮（展开/刷新）放位置条右侧，不占筛选行。

## 技术要点

- **前端 dev server**：vite 只监听 IPv6 `::1`，用 `http://localhost:5173` 访问（`127.0.0.1` 连不上）。
- **后端 CORS 只放行 `http://localhost:5173`**：vite proxy 的 `changeOrigin` 只改 Host 不改 Origin，换端口会 403。
- **演示库**：`leave_approval_demo_v1`（标准，teacher1 有 2 个班）/ `leave_approval_demo_large`（120 班 2400 人，**没有 teacher1**）。切换靠 `DEMO_DB_NAME` 环境变量 + 重启后端。
- **后端启动**：`java -jar deployment/.running/leave-approval-backend.jar --spring.profiles.active=demo`，需要 `DEMO_DB_USERNAME/ DEMO_DB_PASSWORD / DEMO_TOKEN_SECRET / DEMO_REASON_KEY_V1`。
- **Element Plus 下拉**：选项是 `.el-select-dropdown__item`；自定义选项排版要用 `popper-class` + `:global()`（popper 是 teleport 到 body 的，scoped 选不中）。
- **Playwright 截图脚本**要放在 `C:/Users/Administrator/AppData/Local/Temp/pwshot` 才能 resolve `playwright-core`；用 `channel: 'msedge'`。
