# 本地运行说明（README）

> 毕业设计演示系统：《高校学生请假管理系统的设计与实现》。所有数据均为虚构。
> 当前基线：**目标数据库模型 DDL v1.3（23 表）**，独立演示库 `leave_approval_demo_v1`。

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

- `schema_demo_v1.sql`：创建 `leave_approval_demo_v1`，23 张表（含课程、宿舍、作息、选课等增补表）、34 条外键、31 个 CHECK 约束。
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

```powershell
$env:DEMO_DB_USERNAME = 'root'
$env:DEMO_DB_PASSWORD = '你的本机密码'
$env:DEMO_TOKEN_SECRET = '任意本地演示用随机串'
$env:DEMO_REASON_KEY_V1 = 'Base64 编码的 32 字节密钥'

cd 03_系统源码/backend
mvn -o package -Dmaven.test.skip=true
java -jar target/leave-approval-backend-0.1.0.jar --spring.profiles.active=demo
```

- 端口 `8080`。
- 未启用 `demo` profile 时，`ReasonCipherService` 不注册；提交申请会返回"原因加密未配置"，不会降级明文存储。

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

| 角色 | 账号 | 权限范围 |
|---|---|---|
| 学生 | `2024001001`（学号即账号） | 软件工程2401班 |
| 学生 | `2024001002` | 软件工程2402班 |
| 学生 | `2024002003` | 英语2401班（跨学院隔离验证） |
| 辅导员 | `teacher1` | 软件工程2401班 |
| 辅导员 | `teacher2` | 软件工程2402班 |
| 学院分管领导 | `leader1` | 信息工程学院 |
| 院长 | `dean1` | 信息工程学院 |
| 党政联席会 | `committee1` | 信息工程学院 |
| 任课教师 | `teacher3` | 本人承担课程（数据结构、计算机网络、英语听说） |
| 查寝人员 | `dorm1` | 1 号楼各房间 |
| 系统管理员 | `admin1` | 两个学院 |

> `2024002003` 带“首次登录必须修改密码”标记：登录后只能进入个人中心，改密成功前其余接口返回 428。

## 7. 一键冒烟验证

```powershell
cd 03_系统源码/deployment
powershell -ExecutionPolicy Bypass -File .\smoke.ps1 -StartServer
```

覆盖 14 项断言：登录、3 天/45 天分级路由、自然日天数、续假越权拒绝、辅导员待办、审批、
销假双阶段、销假待办、归档、撤销。全部通过时退出码为 0。

## 8. 已实现范围（v1 演示）

- 登录、角色与数据范围解析（`sys_user_role` / `user_class_scope` / `user_college_scope`，带生效区间）
- 学生提交申请：自然日含首尾计算、节数单列、原因 AES-256-GCM 加密存储、组织与假别快照
- 逐级审批链：按时长累加层级，生成 1..N 个节点，**前一级通过后才进入下一级**
  - 1–3 天：辅导员
  - 4–7 天：辅导员 → 学院分管领导
  - 8–14 天：辅导员 → 学院分管领导 → 院长
  - 15–42 天：辅导员 → 学院分管领导 → 院长 → 党政联席会
  - >42 天：同上四级，末级通过后转休学办理（`REFERRED`）
- 审批：角色 + 数据范围双重校验、条件更新防重复与并发、审批意见与时间留痕
- 撤销（请假开始前）、归档（已销假，仅管理员）
- 返校销假双阶段：学生确认 → 班级辅导员核验，乐观锁版本控制，事件与审计留痕
- 课表与宿舍：课程与固定课表时段、宿舍房间与学生住宿分配（项目增补表）
- 节数与课程自动计算：学生只填起止时间，系统按班级课表统计受影响的课程与节数，不再手工填报
- 任课教师视图：按日期查看自己课程当天请假的班级与名单
- 查寝视图：按楼栋—房间查看当晚谁请假不在寝（不显示原因与医疗材料）
- 管理端：待归档、账号与授权、假别、审批规则、统计与 CSV 导出、审计日志
- 审计日志：提交、审批、撤销、归档、销假关键动作

## 9. 已知限制与未实现

- 退回补充后的"修改重提"未实现（当前退回即终态，需重新提交新申请）
- 附件上传/下载、考勤与查寝核对、统计看板与导出：表结构已建，功能未实现
- 原因相似度提示：不做（涉及隐私与 AIGC 合规，已在需求中明确排除）
- 统计目前以表格呈现，未做图表可视化；账号只能改角色与范围，暂不支持新增账号
- 并发场景仅有单元级条件更新验证，未做真实多线程压测
- 演示口令与密钥均为本地虚构，禁止用于任何真实数据环境
