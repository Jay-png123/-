# 目标数据库 DDL v1.3 隔离验证记录

| 项目 | 记录 |
|---|---|
| 验证日期 | 2026-12-08 |
| 验证对象 | 《目标数据库物理 DDL 草案 v1.3》（`目标数据库物理DDL草案_v1.3.md`，版本 1.3）SQL 代码块；对照《数据库设计说明书》v1.6 |
| 数据库 | MySQL 8.0.36（客户端与服务端版本一致） |
| 会话时区 | 本地会话 `+08:00`（Asia/Shanghai） |
| 临时 schema | `leave_ddl_review_v13_20261208_a7c2e9`（本轮唯一新建、专用空 schema，验证后已删除） |
| 哈希证据 | 原记载 `77915C27DA12564BCB4E453548E1CBA23FD236EDE10AEC075EB3D6C177333171`（提取后落盘中间文件哈希）；当前文件 SQL 代码块裁剪首尾空白后按 UTF-8 计算为 `89BA880FA316694B8D9AC534E092AD3F4DD97C5F6264CB57D37F179BD1587F9E`；核对依据与结论见第 6 节，两者计算对象与规范化口径不同，未声称等价 |
| 原始结构证据 | [SHOW CREATE TABLE 与 SHOW INDEX 输出](MySQL8.0.36_leave_ddl_review_v13_20261208_a7c2e9_SHOW_CREATE_AND_INDEX.txt) |

## 1. 验证范围与边界

- 本次仅在新建临时 schema 中执行 DDL v1.3 的 17 条 `CREATE TABLE` 语句；**未插入任何数据行**，未执行 `schema.sql`、`seed.sql`、`reset_database.sql`、V1/V2 迁移脚本。
- 本次连接前已只读核对服务端版本与会话当前库（初始 `DATABASE()` 为 `NULL`）；全程未 `USE` `leave_approval`，未查询或修改 `leave_approval` 及其他现有 schema。
- 本记录证明 v1.3 DDL 在该 MySQL 8.0.36 空临时 schema 上能够创建目标结构；**不证明**应用与该模型兼容、业务数据迁移正确、约束覆盖全部业务不变量、并发行为正确，也不表示任何项目或生产数据库已变更。

## 2. 实际执行命令（脱敏）

口令通过客户端环境变量 `MYSQL_PWD` 传入，未写入命令行、证据文件或仓库；以下命令均不含明文口令。

1. 只读核对版本与现有 schema 清单：
   ```
   mysql --host=localhost --port=3306 --user=root
     -e "SELECT VERSION(); SELECT DATABASE(); SHOW DATABASES;"
   ```
2. 确认临时库名不存在（存在则停止，不清理、不覆盖）：
   ```
   SELECT SCHEMA_NAME FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='<temp>';
   ```
3. 建临时库并仅执行 DDL v1.3 代码块（代码块本身不含 `CREATE DATABASE`/`USE`/`INSERT`/`UPDATE`/`DELETE`/`DROP`）：
   ```
   CREATE DATABASE <temp> DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
   USE <temp>;
   -- 随后执行 v1.3 代码块中的 17 条 CREATE TABLE
   ```
4. 结构核对查询（只读，面向 `information_schema`）：
   ```
   -- 表清单与行数
   SELECT TABLE_NAME, TABLE_ROWS FROM information_schema.TABLES WHERE TABLE_SCHEMA='<temp>' ORDER BY TABLE_NAME;
   -- 特殊字段类型/空值/默认值
   SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, DATA_TYPE, IS_NULLABLE, COLUMN_DEFAULT, EXTRA
   FROM information_schema.COLUMNS
   WHERE TABLE_SCHEMA='<temp>'
     AND ((TABLE_NAME='approval_rule' AND COLUMN_NAME IN ('min_days','max_days'))
       OR (TABLE_NAME='leave_request_revision' AND COLUMN_NAME IN ('duration_days','period_count')));
   -- 约束计数
   SELECT (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA='<temp>') AS table_count,
          (SELECT COUNT(DISTINCT INDEX_NAME) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA='<temp>') AS index_name_count,
          (SELECT COUNT(*) FROM information_schema.REFERENTIAL_CONSTRAINTS WHERE CONSTRAINT_SCHEMA='<temp>') AS fk_constraint_count,
          (SELECT COUNT(*) FROM information_schema.CHECK_CONSTRAINTS WHERE CONSTRAINT_SCHEMA='<temp>') AS check_count;
   -- 外键列关联数
   SELECT COUNT(*) FROM information_schema.KEY_COLUMN_USAGE
   WHERE TABLE_SCHEMA='<temp>' AND REFERENCED_TABLE_NAME IS NOT NULL;
   -- CHECK 子句（关联 TABLE_CONSTRAINTS 取表名）
   SELECT t.TABLE_NAME, c.CONSTRAINT_NAME, c.CHECK_CLAUSE
   FROM information_schema.CHECK_CONSTRAINTS c
   JOIN information_schema.TABLE_CONSTRAINTS t
     ON t.CONSTRAINT_SCHEMA=c.CONSTRAINT_SCHEMA AND t.CONSTRAINT_NAME=c.CONSTRAINT_NAME
   WHERE c.CONSTRAINT_SCHEMA='<temp>' ORDER BY t.TABLE_NAME, c.CONSTRAINT_NAME;
   ```
5. 逐表导出 `SHOW CREATE TABLE` 与 `SHOW INDEX`，存入上述原始证据文件。

## 3. 核对结果

### 3.1 表与数据行

- 临时 schema 内共 **17 张表**，与 DDL v1.3 范围一致；`information_schema.TABLES` 中 `TABLE_ROWS` 均为 **0**（本次未写入任何数据行）。
- 17 张表：`org_college`、`org_class`、`sys_user`、`sys_role`、`sys_user_role`、`user_college_scope`、`user_class_scope`、`leave_type`、`approval_rule`、`leave_request`、`leave_request_revision`、`approval_step`、`attachment`、`attachment_access_log`、`return_record`、`return_record_event`、`audit_log`。

### 3.2 四个重点字段核对

| 表.字段 | 说明书 v1.6 口径 | 库内实际类型/空值 | CHECK | 结论 |
|---|---|---|---|---|
| `approval_rule.min_days` | `INT UNSIGNED`，非空，整数自然日下界（说明书 `:363`） | `int unsigned`，`NO`，`COLUMN_DEFAULT=NULL`；DDL 未声明 `DEFAULT` | `chk_approval_rule_min_days`: `min_days >= 0` | 一致 |
| `approval_rule.max_days` | `INT UNSIGNED`，可空，空表示无上界（说明书 `:365`） | `int unsigned`，`YES`，`COLUMN_DEFAULT=NULL`；DDL 未声明 `DEFAULT` | `chk_approval_rule_max_days`: `max_days IS NULL OR max_days > min_days` | 一致 |
| `leave_request_revision.duration_days` | `INT UNSIGNED`，非空，至少为 1 的正整数自然日（说明书 `:417`） | `int unsigned`，`NO`，`COLUMN_DEFAULT=NULL`；DDL 未声明 `DEFAULT` | `chk_revision_duration`: `duration_days >= 1` | 一致 |
| `leave_request_revision.period_count` | `INT UNSIGNED`，非空，可为 0 的非负整数申报值，不参与路由（说明书 `:419`） | `int unsigned`，`NO`，`COLUMN_DEFAULT=NULL`；DDL 未声明 `DEFAULT` | 无独立下限 CHECK；非负由 `INT UNSIGNED` 类型约束保证，取值允许 0 | 一致 |

> `COLUMN_DEFAULT=NULL` 是元数据查询结果，不表示 `NOT NULL` 字段可默认写入 NULL；这四列的 DDL 均未显式声明 `DEFAULT`。其中 `max_days` 可空，空值表示无上界。

### 3.3 主键、索引、外键、CHECK 计数

| 指标 | 数量 | 说明 |
|---|---:|---|
| 表 | 17 | 与目标范围一致 |
| 主键（PRIMARY） | 17 | 每表 1 个，`information_schema.STATISTICS` 中 `PRIMARY` 行 17 |
| 索引名称（去重 `INDEX_NAME`） | 54 | 含主键、唯一索引、普通索引；不等于显式普通索引数 |
| 索引-列条目（`STATISTICS` 行数） | 131 | 复合索引按列展开后的条目数 |
| 外键约束（`REFERENTIAL_CONSTRAINTS`） | 34 | 与 v1.2 历史记录的约束条数口径一致 |
| 外键列关联（`KEY_COLUMN_USAGE` 带引用列） | 37 | 复合外键按列展开后的关联数；不等于约束条数 |
| CHECK 约束 | 31 | 按表分布见 3.4 |

### 3.4 CHECK 约束分表分布

| 表 | CHECK 数 |
|---|---:|
| approval_rule | 5 |
| approval_step | 4 |
| attachment | 3 |
| attachment_access_log | 2 |
| audit_log | 1 |
| leave_request | 3 |
| leave_request_revision | 3 |
| leave_type | 2 |
| org_class | 1 |
| org_college | 1 |
| return_record | 1 |
| sys_role | 1 |
| sys_user | 1 |
| sys_user_role | 1 |
| user_class_scope | 1 |
| user_college_scope | 1 |
| **合计** | **31** |

### 3.5 文档一致性结论

- v1.3 相对 v1.2 的改动集中在：`approval_rule.min_days/max_days` 改为整数自然日、`leave_request_revision.duration_days` 改为正整数、新增 `period_count` 非负整数。上述改动字段与说明书 v1.6 字段字典（`:363、:365、:417、:419`）一致，库内实际类型与约束如 3.2 节。
- 未在 v1.3 改动的其余表与字段继承自 v1.2；v1.2 曾在历史隔离记录中完成 17/17 表静态字段比对（见 `DDL隔离验证记录_2026-12-08.md`）。本次未对其余表重新逐列重跑静态字典比对。
- 本次建表过程未返回语法错误；未发现 DDL 代码块与说明书 v1.6 在上述重点字段上的冲突。

## 4. 清理与现有库核对

- 验证结束后仅 `DROP DATABASE` 本轮创建的临时 schema；删除后再次查询 `information_schema.SCHEMATA`，该临时库名已不存在。
- 清理后剩余 schema 清单（仅列名，未查询任何业务库内容）：`anime_recommendation`、`guoman_anime`、`information_schema`、`leave_approval`、`mysql`、`performance_schema`、`sys`，与本次验证前清单一致；未新建或删除任何现有 schema。
- 未连接、未查询、未修改 `leave_approval`；未运行 `schema.sql`、`seed.sql`、`reset_database.sql`、V1/V2 迁移；未修改源码、需求、数据库设计或 DDL 文档；未提交代码。

## 5. 未验证范围（不得视为已通过）

- 未做应用兼容验证：后端实体/Mapper/服务与该目标模型能否对接，未在本次验证中检查。
- 未插入任何测试数据，因此未验证 CHECK 枚举/区间的实际拦截行为、外键级联限制、唯一索引冲突表现，也未做并发或事务行为验证。
- 目标生产 MySQL 实例版本未知；CHECK 在低版本上的实际执行能力未核实。
- 未复核索引在真实数据规模下的执行计划；加密方案（密文/nonce/密钥版本）的算法与密钥托管不在本次结构验证范围内。
- 其他开发/测试/演示环境是否执行过 V1/V2、表结构与数据版本，本次未连接、未知。
- DB-Q 中已暂缓的业务口径（会签、代理、休学回写、提醒、逾期核实等）不因本次建表成功而视为已解决。

## 6. 哈希证据核对（2026-12-08 补充）

### 6.1 两个哈希各自的计算对象

| 哈希 | 计算对象 | 编码 / 换行 / 规范化 | 字节与字符长度 | 复算结果 |
|---|---|---|---|---|
| `77915C27DA12564BCB4E453548E1CBA23FD236EDE10AEC075EB3D6C177333171` | 本轮执行前由 fenced 代码块提取、落盘保存的中间文件（会话工作区临时产物，未纳入项目证据目录） | UTF-8 无 BOM（首字节 `2D 2D 20`，无 `EF BB BF`）；内部行为 LF，文件末尾被写入步骤追加了一个 CRLF；未做首尾空白裁剪 | 22259 字节，文本长度 21937 字符 | 对该落盘文件直接 `Get-FileHash -Algorithm SHA256` 复算，与记载值一致 |
| `89BA880FA316694B8D9AC534E092AD3F4DD97C5F6264CB57D37F179BD1587F9E` | 当前 `目标数据库物理DDL草案_v1.3.md` 中唯一 SQL fenced block，裁剪首尾空白（Trim）后的字节 | UTF-8 无 BOM，LF 换行；首尾空白被移除 | 22256 字节 | 按此口径在内存中复算，与该值一致 |

### 6.2 差异定位（依据留存产物与本会话命令记录）

- 提取步骤（依据本会话留存命令记录）：用正则 `(?s)```sql\r?\n(.*?)```` 取代码块，再以 PowerShell 7 `Set-Content -Encoding utf8` 落盘；落盘文件即上表的中间文件。原始提取脚本未作为独立文件留存于项目目录。
- 文本比对：落盘中间文件与当前代码块 LF 规范化文本在较短长度内逐字符一致（首个差异索引 `-1`）；中间文件比代码块 LF 文本多 2 个字节，尾部为 `;` + LF + CR + LF，代码块尾部为 `;` + LF。即差异来自写入时追加的末尾 CRLF，以及两个哈希分别采用「保留块内首尾换行」与「Trim 去首尾空白」两种口径。
- 编码两侧均为 UTF-8 无 BOM；未发现 BOM、编码转换或内部 SQL 语句被改动的痕迹。
- 其他规范化变体复算结果（仅供排除，不作为证据基准）：代码块 LF 不裁剪 `320B1A37A760B64F0EFECBE6F954898414A2FFAFA6EFFCE0B23CEFD554733869`；代码块 CRLF `038875927F85B5E1A84FFCA6773A2A29F5D48FADD0EA282935199E77AA08297A`；整份 Markdown 文件 `5CC9ACAF288AC0BABF2C84B4BE62D577B538801CB31919E2C1C794E74C84ECDB`，均不匹配上述两个参考哈希。

### 6.3 结论与保留事项

- 两个哈希不是对同一字节序列计算的：`77915…` 是提取落盘中间文件的哈希，`89BA…` 是当前 Markdown 代码块 Trim 后字节的哈希；现有留存材料不足以判定二者等价，也不能用 `77915…` 单独证明执行输入与当前文件逐字节相同。
- 可确认的部分：内部 SQL 文本在提取产物与当前代码块之间未检出字符差异；本次核对未连接数据库、未重跑 DDL、未修改业务代码或 DDL 内容。
- 无法追溯的部分：生成参考值 `89BA…` 的原始工具/命令未在仓库命令日志中留存；本记录是按「Trim + UTF-8 无 BOM + LF」口径独立复算得到同一哈希，不能替代对原始生成流程的审计。中间文件位于会话工作区，会话结束后可能不保留；项目证据目录中未保存该提取输入。
