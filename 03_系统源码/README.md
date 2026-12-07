# 本地运行说明（README）

> 毕业设计演示系统：《高校学生请假管理系统的设计与实现》。所有数据均为虚构。

## 1. 技术栈

- 前端：Vue 3 + Vite + Element Plus + Pinia + Vue Router + Axios
- 后端：Java 17 + Spring Boot 3.3.5 + Spring Security + MyBatis-Plus + MySQL 8
- 数据库：MySQL 8.0.36，库名 `leave_approval`

## 2. 环境要求

| 组件 | 版本 | 本机已核实 |
|---|---|---|
| JDK | 17 | 已安装 17.0.20.1 |
| Maven | 3.9.9 | 本机全局未装；使用仓库内 Maven 或本地缓存版本 |
| Node.js | 22 / npm 10 | 已安装 v22.23.2 |
| MySQL | 8.0.x | 已安装 8.0.36，服务 MySQL80 运行中 |

## 3. 数据库初始化

```bash
# 连接本机 MySQL（root 密码按本机实际填写）
mysql -uroot -p < 03_系统源码/database/schema.sql
mysql -uroot -p < 03_系统源码/database/seed.sql
```

- `schema.sql`：建库、建表、索引。
- `seed.sql`：虚构演示账号、假别、演示审批规则。

## 4. 后端启动

```bash
cd 03_系统源码/backend
mvn spring-boot:run
# 或直接用 Java（classpath 由 IDE/Maven 生成）
```

- 默认端口 `8080`。
- 数据库连接配置见 `src/main/resources/application.yml`；本机 root 密码为 `123456`（仅演示），不要提交真实密码。

## 5. 前端启动

```bash
cd 03_系统源码/frontend
npm install
npm run dev
```

- 默认端口 `5173`，已配置 `/api` 代理到 `http://localhost:8080`。
- 生产构建：`npm run build`，产物在 `dist/`。

## 6. 演示账号（虚构）

| 角色 | 账号 | 密码 |
|---|---|---|
| 学生 | student1 | student1 |
| 审批教师 | teacher1 | teacher1 |
| 系统管理员 | admin1 | admin1 |

## 7. 已实现范围（P0 基线）

- 登录、令牌鉴权、角色识别。
- 学生提交申请、查看本人申请与审批步骤、撤销、销假登记。
- 教师查看待办、通过 / 驳回 / 退回补充并记录意见。
- 已销假申请归档。
- 假别字典查询。

## 8. 待完善 / 待确认

- 审批级数与顺序【待确认 Q4】，当前为单节点演示规则。
- 附件上传与鉴权下载、续假子单页面、考勤/查寝/管理员看板、导出（P1）。
- 原因相似度提示（P2）。
- 详见 `01_项目管理/进度计划与待确认清单.md`。
