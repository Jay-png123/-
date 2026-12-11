# 数据库迁移说明（当前状态）

## 当前基线

- 新建演示库：`schema_demo_v1.sql` + `seed_demo_v1.sql`，共 **26 张表**（含 `org_major` 专业主数据、课程/宿舍/通知/提醒 outbox）。
- 不建议再使用 `schema.sql` / `seed.sql`：它们是旧的 12/13 表历史基线，文件头已标注“仅作版本留档”，与当前实体不兼容。

## 迁移文件状态

| 文件 | 状态 | 说明 |
|---|---|---|
| `V1__checkin_return_record.sql` | **历史/停用** | 针对旧 `leave_approval` 的 6 列 `return_record`；在 `schema.sql`（已含双阶段列）或 25 表 demo 上执行会因重复列/键不存在失败，且未补齐 `student_note`/`created_by`/`operator_role_code`。不要在 demo 库执行。 |
| `V2__return_record_version_and_class_index.sql` | **历史/停用** | 依赖 V1 的旧基线，`version` 在当前 schema 中已存在；`head_teacher_id` 索引与当前 `user_class_scope` 授权模型不匹配。 |
| `V3__notifications_and_return_reminders.sql` | **当前可用** | 只新增 `notification`、`return_reminder`，`CREATE TABLE IF NOT EXISTS`，可在已初始化的 23/25 表演示库上重复执行。 |
| `V4__building_scope_effective_to.sql` | **当前可用** | 给 `user_building_scope` 增加 `effective_to`，支持调岗/到期失效；只新增列，可在已初始化库执行一次。 |
| `V5__leave_request_archive_audit.sql` | **当前可用** | 给 `leave_request` 增加 `archived_at` / `archived_by`，归档时写入；只新增列。 |
| `V6__sys_user_token_version.sql` | **当前可用** | 给 `sys_user` 增加 `token_version`；改密后自增，旧令牌立即失效。 |
| `V10__org_major.sql` | **当前可用（一次性）** | 新建 `org_major`（专业主数据）并给 `org_class` 加 `major_id`，对齐 DDL v1.4 的复合外键与索引。**前置**：① 库中每个学院至少一个专业，脚本按“学院 1=软件工程、学院 2=英语”人工映射回填，多专业学院必须逐班改映射后再执行收紧语句；② `ADD COLUMN`/`ADD CONSTRAINT` 不可重复执行，已在 `schema_demo_v1.sql` 中包含，新环境不要重复跑。 |
| `V11__dorm_location.sql` | **当前可用（一次性）** | 给 `dorm_room` 加 `area` / `floor_no` 并回填，支撑“区→栋→层→房号”定位。**前置**：`room_no` 必须是纯数字流水（脚本用 `FLOOR((room_no-1)/4)+1` 推楼层）；若房号形如 `202a`，楼层需按房号规则单独回填，不能直接用本脚本。同样不可重复执行。**注意**：`seed_mid_v1.sql` / `seed_demo_v1.sql` 已改为 `A区 10栋 202a` 这类房号并显式写入 `area` / `floor_no`，新环境直接初始化即可，不要再用本脚本回填。 |

## 新环境/旧环境

- **新环境**：直接执行 `schema_demo_v1.sql` + `seed_demo_v1.sql`，不需要 V1/V2；V3/V10/V11 的结构已包含在 schema 中。
- **已初始化但缺通知表的演示库**：执行 V3。
- **已有 25 表演示库（2026-12-11 之前初始化）**：依次执行 V10、V11 并把 `migrations/README.md` 的本表登记改为已执行；执行前先备份 `org_class`、`dorm_room`。
- **旧 12/13 表库升级**：目前没有受支持的自动升级路径；需先备份、人工盘点旧 `return_record` 数据并重写迁移，不能直接跑 V1/V2。论文/答辩中不得声称“旧库已可自动迁移”。

## 约束

- 迁移脚本不使用 Flyway/Liquibase 历史表，执行需人工登记；生产环境建议引入 Flyway 并固定版本号。
- 破坏性操作只在 `reset_database.sql`，且仅限本地演示。
