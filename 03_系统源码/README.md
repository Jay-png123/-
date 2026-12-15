# 本地运行说明（README）

> 毕业设计演示系统：《高校学生请假管理系统的设计与实现》。所有数据均为虚构。
> 当前基线：**目标数据库模型 DDL v1.3 + 通知/提醒增补（25 表）**，独立演示库 `leave_approval_demo_v1`。

## 1. 技术栈

- 前端：Vue 3 + Vite + Element Plus + Pinia + Vue Router + Axios
- 后端：Java 17 + Spring Boot 3.3.5 + Spring Security + MyBatis-Plus + MySQL 8
- 数据库：MySQL 8.0.36，演示库 `leave_approval_demo_v1`

## 2. 环境要求

| 组件 | 版本 | 说明 |
|---|---|---|
| JDK | 17 | 已验证 17.0.20.1 |
| Maven | 3.9.x | 本机全局未安装，可用免安装版解压后调用 `mvn.cmd`（建议后续补 Maven Wrapper） |
| Node.js | 22 / npm 10 | 已验证 v22.23.2 |
| MySQL | 8.0.x | 已验证 8.0.36，服务名 `MySQL80` |

## 3. 数据库初始化（首次）

> ⚠️ `schema_demo_v1.sql` 只用于**新建**独立演示库；对已存在的库重复执行会因表已存在而报错。
> 旧库 `leave_approval`（12 表历史基线）**保持不动**，本系统不再连接它。

```bash
mysql -uroot -p --default-character-set=utf8mb4 < 03_系统源码/database/schema_demo_v1.sql
mysql -uroot -p --default-character-set=utf8mb4 < 03_系统源码/database/seed_demo_v1.sql
```

- `schema_demo_v1.sql`：创建 `leave_approval_demo_v1`，25 张表（含课程、宿舍、作息、选课、通知与提醒 outbox 等增补表）、外键与 CHECK 约束。
- `seed_demo_v1.sql`：虚构组织、角色、账号、数据范围、假别、审批规则。

## 4. 启动后端（demo profile）

**推荐：一键启动**（自动检查演示库、构建后端、拉起前后端，并写入进程号便于停止）

```powershell
cd 03_系统源码/deployment
powershell -ExecutionPolicy Bypass -File .\start-demo.ps1

# 答辩/截图前想要干净的演示数据：
powershell -ExecutionPolicy Bypass -File .\start-demo.ps1 -ResetData

# 停止
powershell -ExecutionPolicy Bypass -File .\stop-demo.ps1
```

下面是手动分步方式，便于排查问题。


原因加密与数据源凭据全部走环境变量，仓库内不保存密钥。**同一个演示库必须始终使用同一把
`DEMO_REASON_KEY_V1`**，否则历史申请的原因将无法解密（列表仍可用，原因显示为空）。
一键启动脚本会生成两个被 `.gitignore` 忽略的本地文件：`.demo-key`（原因加密）和
`.demo-token`（令牌签名密钥）；手动启动时不要复用仓库里的固定串。

```powershell
$env:DEMO_DB_USERNAME = 'root'
$env:DEMO_DB_PASSWORD = '你的本机密码'
$env:DEMO_TOKEN_SECRET = '至少 32 位的本地随机串'
$env:DEMO_REASON_KEY_V1 = 'Base64 编码的 32 字节密钥'

cd 03_系统源码/backend
mvn -o package -Dmaven.test.skip=true
java -jar target/leave-approval-backend-0.1.0.jar --spring.profiles.active=demo
```

- 端口 `8080`。
- 原因加密 Bean 在所有 profile 注册；`app.reason.key-v1` 缺失或非法时**启动失败**，不再出现“能启动但不能提交”的半可用状态。

> 在含中文的路径下，`mvn spring-boot:run` 可能因 classpath 编码问题报 `ClassNotFoundException`，
> 请改用 `mvn package` + `java -jar`（本 README 采用后者）。

## 5. 启动前端

```bash
cd 03_系统源码/frontend
npm install
npm run dev
```

默认 `5173`，`/api` 已代理到 `http://localhost:8080`。

## 6. 演示账号（虚构，默认密码均为 `12345678`）

当前演示库默认使用**大规模种子** `seed_mass_v1.sql`（1000 名学生 / 34 个班 / 1500 条申请 / 172 间宿舍），
账号与下表一致；如需小规模数据，用 `start-demo.ps1 -ResetData -Seed mid`。

| 角色 | 账号 | 权限范围 |
|---|---|---|
| 学生 | `2024000001` ~ `2024001000`（学号即账号） | 各自所属班级 |
| 学生（示例） | `2024000004` | 用于演示通知与在假记录 |
| 辅导员 | `counselor1` ~ `counselor34` | 分别带 1 个班（`counselor1` = 1 班） |
| 学院分管领导 | `leader1`（信息工程学院）/ `leader2`（外国语学院） | 学院级，最大下钻到专业 |
| 院长 | `dean1` / `dean2` | 学院级，可下钻到学生个人 |
| 党政联席会 | `committee1` | 两个学院（校级审批） |
| 任课教师 | `teacher1` ~ `teacher6` | 本人承担课程 |
| 查寝人员 | `dorm1`（A 区 10/11 栋）/ `dorm2`（B 区 12/13 栋） | 按楼栋范围 |
| 考勤人员 | `attendance1`（信息工程学院）/ `attendance2`（外国语学院） | 学院内班级，只读状态/时间，无分析指标与导出 |
| 学院管理人员 | `manager1` / `manager2` | 对应授权学院（统计/导出） |
| 系统管理员 | `admin1` | 归档兜底（常规由系统自动归档）、账号/角色/组织/规则维护、审计日志（不参与业务名册与统计） |

> 账号与种子必须一致：改种子（`-Seed mid`）后上表的学生/辅导员数量会变化，但固定账号
> （`leader1`、`dean1`、`committee1`、`admin1`、`dorm1`、`attendance1`、`manager1`）仍然可用。

## 7. 一键冒烟验证

```powershell
cd 03_系统源码/deployment
powershell -ExecutionPolicy Bypass -File .\smoke.ps1 -StartServer
```

覆盖 26 项断言：登录、3/10/45 天逐级路由、自然日天数、续假越权拒绝、辅导员待办、审批、
销假双阶段、销假待办、附件预览/下载与越权拒绝、归档、撤销。全部通过时退出码为 0。

## 8. 已实现范围（v1 演示）

- 登录、角色与数据范围解析（`sys_user_role` / `user_class_scope` / `user_college_scope`，带生效区间）
- 令牌安全：HMAC 签名、12 小时过期、登录失败限流、改密后 `token_version` 自增使旧令牌立即失效
- 学生提交申请：自然日含首尾计算、节数单列、原因 AES-256-GCM 加密存储、组织与假别快照
- 逐级审批链：按时长累加层级，生成 1..N 个节点，**前一级通过后才进入下一级**
  - 1–3 天：辅导员
  - 4–7 天：辅导员 → 学院分管领导
  - 8–14 天：辅导员 → 学院分管领导 → 院长
  - 15–42 天：辅导员 → 学院分管领导 → 院长 → 党政联席会
  - >42 天：同上四级，末级通过后转教务处线下办理（`REFERRED`，服务层固定判定，不依赖规则表）
- 审批：角色 + 数据范围双重校验、条件更新防重复与并发、审批意见与时间留痕
- 撤销（请假开始前）、归档（终态单据满 `leave.archive.auto-days` 天由系统自动归档；管理员可"立即归档全部"或单条提前归档）
- 返校销假双阶段：学生确认 → 班级辅导员核验，乐观锁版本控制，事件与审计留痕
- 课表与宿舍：课程与固定课表时段、宿舍房间与学生住宿分配（项目增补表）
- 节数与课程自动计算：学生只填起止时间，系统按班级课表统计受影响的课程与节数，不再手工填报
- 任课教师视图：按日期查看自己课程当天请假的班级与名单
- 查寝视图：按楼栋—楼层折叠查看当晚谁请假不在寝，默认只列"有人请假"的房间（不显示原因与医疗材料）
- 考勤视图：月度台账按学院 → 专业 → 班级 → 学生四级下钻，支持按姓名/学号直接定位到人；只给状态、时间与计数（不显示原因/附件，也不给请假率、人均天数、关注信号、同班排名与导出）
- 学院统计：`MANAGER` 按授权学院查看统计与导出，区间支持近一周/近一月/本学期/自定义，并给出与上一等长周期的环比；管理员已退出统计与导出（403），避免用运维账号带走全校请假数据
- 管理端：待归档（最小字段：单号/学生/班级/假别/时段/时长；含已销假/已驳回/已转介，保留期 30 天后系统自动归卷）、账号与授权、假别、审批规则、审计日志
- 附件：上传、清单、受控下载、**在线预览**；医疗附件仅本人/当前节点规则授权可见，管理员不可见
- 站内通知：提交/审批/驳回/退回/销假/归档/续假延长/逾期提醒；红点与通知列表
- 返校销假：学生确认 → 辅导员核验；返校三日提醒 outbox、逾期人工核实登记
- 审批规则：区间重叠校验；管理员修改角色/范围/规则留审计
- 审计日志：提交、审批、撤销、归档、销假、附件预览/下载关键动作

## 9. 已知限制与未实现

- `ATTENDANCE`（考勤）与 `MANAGER`（学院管理）角色、按学院统计已接入；更细的考勤/超期核实流程仍可继续完善
- 短信/邮件/微信等外部通知渠道不做，只做站内通知
- 附件仅做扩展名 + 文件头魔数校验；可通过 `app.upload.scan-command` 配置外部扫描器（0=安全、1=风险），本机演示默认未配置
- 调课/补课/停课、复杂看板、账号新增、真实统一身份认证不做
- 演示口令与密钥均为本地虚构，禁止用于任何真实数据环境

