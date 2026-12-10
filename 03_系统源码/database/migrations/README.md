# 数据库迁移说明（当前状态）

## 当前基线

- 新建演示库：`schema_demo_v1.sql` + `seed_demo_v1.sql`，共 **25 张表**（含课程/宿舍/通知/提醒 outbox）。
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

## 新环境/旧环境

- **新环境**：直接执行 `schema_demo_v1.sql` + `seed_demo_v1.sql`，不需要 V1/V2；V3 的表已包含在 schema 中。
- **已初始化但缺通知表的演示库**：执行 V3。
- **旧 12/13 表库升级**：目前没有受支持的自动升级路径；需先备份、人工盘点旧 `return_record` 数据并重写迁移，不能直接跑 V1/V2。论文/答辩中不得声称“旧库已可自动迁移”。

## 约束

- 迁移脚本不使用 Flyway/Liquibase 历史表，执行需人工登记；生产环境建议引入 Flyway 并固定版本号。
- 破坏性操作只在 `reset_database.sql`，且仅限本地演示。
