# AI-智多星

面向学员的 AI 学习平台：学习路线、刷题、错题本、AI 模拟面试，以及配套的管理后台。

设计文档见 [docs/](docs/)：需求、功能模块、整体架构、数据库、API 接口设计，以及数据库和 API 规范。

## 目录结构

```text
apps/
  api/          后端：Java 21 + Spring Boot 3.5 + MyBatis-Plus + Flyway
  web-app/      学员前台：Vue 3 + TypeScript + Vite + Element Plus
  web-admin/    管理后台：同上
packages/
  shared/       前端共享：请求封装（统一响应、错误处理、令牌注入）与接口类型
deploy/
  docker-compose.dev.yml   本地开发中间件：PostgreSQL 17、Redis 7、RabbitMQ 4
  env/.env.example         环境变量模板
docs/           需求与设计文档
prototype/      页面原型
scripts/sql/    建表脚本（与 Flyway 迁移 V1 一致）
```

## 环境要求

| 工具    | 版本                                               |
| ------- | -------------------------------------------------- |
| JDK     | 21                                                 |
| Maven   | 3.9.14（用仓库自带的 `./mvnw`，无需单独安装）      |
| Node.js | 22（见 `.nvmrc`）                                  |
| pnpm    | 11.10.0（见根 `package.json` 的 `packageManager`） |
| Docker  | 含 Compose v2                                      |

## 本地启动

以下命令都在仓库根目录执行，除非另有说明。

**1. 准备环境变量**

```bash
cp deploy/env/.env.example deploy/env/.env
```

然后修改 `deploy/env/.env` 里的密码，包括初始超级管理员的账号和密码。这个文件已被 git 忽略，不要提交。

**2. 启动中间件**

```bash
docker compose --env-file deploy/env/.env -f deploy/docker-compose.dev.yml up -d
```

| 服务       | 宿主机地址                                          |
| ---------- | --------------------------------------------------- |
| PostgreSQL | `localhost:5433`                                    |
| Redis      | `localhost:6380`                                    |
| RabbitMQ   | `localhost:5673`，管理界面 <http://localhost:15673> |

端口刻意避开默认值，避免与本机其他项目冲突，可以在 `.env` 中修改。

**3. 启动后端**

```bash
cd apps/api
./mvnw spring-boot:run
```

- 使用 `dev` 配置，从 `deploy/env/.env` 读取连接信息。
- 首次启动时 Flyway 会自动执行迁移：建表并写入初始化数据，再按环境变量创建初始超级管理员。
- 服务地址为 <http://localhost:8080>，健康检查是 <http://localhost:8080/api/health>。
- 接口文档（仅非生产环境）：<http://localhost:8080/api/docs/swagger-ui.html>

**4. 启动前端**

```bash
pnpm install
pnpm dev:app      # 学员前台 http://localhost:5173
pnpm dev:admin    # 管理后台 http://localhost:5174
```

Vite 开发服务器会把 `/api` 代理到 `http://localhost:8080`。管理后台目前只有布局框架：打开首页进入数据看板，各菜单页面为空页面；登录页暂未接入接口。

## 常用命令

| 场景                       | 命令                                                                              |
| -------------------------- | --------------------------------------------------------------------------------- |
| 后端测试 + 格式检查 + 打包 | `cd apps/api && ./mvnw verify`（集成测试用 Testcontainers，需要 Docker 在运行）   |
| 后端自动格式化             | `cd apps/api && ./mvnw spotless:apply`                                            |
| 前端 Lint                  | `pnpm lint`                                                                       |
| 前端格式化 / 检查          | `pnpm format` / `pnpm format:check`                                               |
| 前端类型检查               | `pnpm typecheck`                                                                  |
| 前端构建                   | `pnpm build`                                                                      |
| 停止中间件                 | `docker compose --env-file deploy/env/.env -f deploy/docker-compose.dev.yml down` |

## 配置与环境

- 后端配置分为三个环境：`dev`、`test`（自动化测试，中间件由 Testcontainers 提供）、`prod`（生产，关闭接口文档）。`./mvnw spring-boot:run` 默认用 `dev`；在 IDE 中启动时设置 `SPRING_PROFILES_ACTIVE=dev`；部署时必须显式设置 `SPRING_PROFILES_ACTIVE=prod`。
- 连接信息和密钥只通过环境变量注入，仓库里只提交不含真实值的模板 `deploy/env/.env.example`。
