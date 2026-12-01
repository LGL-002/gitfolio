# AGENTS.md — gitfolio 项目协作规范

> 本文件是本项目的最高协作约定。所有 Agent 与开发者的行为以本文件为准，不跨项目复用规则。

## 1. 项目身份

- **项目名**：gitfolio
- **一句话**：本地优先的个人学习复盘 Agent，采集 Git 变更 + 手动输入，经 LLM 总结后写入 SQLite 与 Markdown 知识库。
- **技术栈**：Java 17、Spring Boot 3.2+、MyBatis-Plus 3.5.x、SQLite（sqlite-jdbc 3.41+）、JGit 6.x、JUnit 5。
- **构建工具**：Maven（统一使用 `E:\develop\.maven\repo` 作为本地仓库，通过 `.mvn/maven.config` 固定）。
- **形态**：CLI 为主 + 可选轻量 Web，禁止前端框架与桌面 GUI。

## 2. 目录结构约束

```
gitfolio/
├── src/main/java/com/gitfolio/
│   ├── controller/   # 仅参数接收与响应组装，禁止业务逻辑
│   ├── service/      # 业务逻辑唯一归属地
│   ├── repository/   # MyBatis-Plus Mapper，禁止写死 SQL
│   ├── model/        # 实体 / DTO / VO
│   ├── config/       # MyBatis-Plus、数据源等配置类
│   └── GitfolioApplication.java  # 启动入口，禁止写业务逻辑
├── src/main/resources/
│   ├── application.yml           # 通用配置（占位符引用环境变量）
│   ├── application-local.yml     # 本地私密配置，必须加入 .gitignore
│   └── sql/                      # 建表脚本
├── src/test/java/                # JUnit 5 测试，目录与 main 镜像
├── docs/adr/                     # 架构决策记录，格式 0001-标题.md
├── data/                         # SQLite 与 Markdown 知识库输出，路径必须可配置
├── hooks/                        # Git hook 脚本模板
└── .mvn/maven.config             # 固定本地仓库路径
```

- 禁止在 Main 或 Controller 中写业务逻辑；业务逻辑只放 service 层。

## 3. 编码硬约束

- 所有 SQL 必须参数化：MyBatis 用 `#{}`，**禁止 `${}` 拼接用户输入**。
- 禁止硬编码 API Key、数据库路径、飞书凭证；一律走环境变量或 `application-local.yml`（该文件不入库）。
- 涉及 SQLite 写操作的方法必须加 `@Transactional`。
- 所有异常必须经全局异常处理器（`@RestControllerAdvice`）统一返回，禁止在 Controller 中 try-catch 后吞掉。
- MyBatis-Plus 分页必须显式指定 `DbType.SQLITE`，否则 count 查询不兼容。
- 单元测试覆盖率不低于 60%，核心 Service 必须有测试。

## 4. 提交规范

- Conventional Commits：`feat` / `fix` / `refactor` / `docs` / `test` / `chore`。
- 每次提交只做一件事，禁止混合重构与功能。

## 5. 依赖白名单

- 只允许引入 `pom.xml` 中已声明的依赖；**新增依赖必须先在 `docs/adr/` 写 ADR 记录理由**，再改 pom。
- 现有白名单（详见 ADR-0002、ADR-0006）：spring-boot-starter / spring-boot-starter-test / mybatis-plus-spring-boot3-starter / sqlite-jdbc / org.eclipse.jgit / org.projectlombok:lombok（仅 model 层 `@Data`，版本由 parent BOM 管理）。
- Spring AI MCP Server Starter 暂缓引入，作为后续可选项（见 ADR-0001）。
- 禁止引入前端框架或桌面 GUI 库。

## 6. 验收命令

```bash
mvn clean compile        # 构建
mvn test                 # 测试
mvn spring-boot:run      # 运行（或 java -jar target/*.jar）
```

本机 Maven 可执行文件：`E:\develop\Java\maven\apache-maven-3.10.2\bin\mvn.cmd`（需 `JAVA_HOME=E:\develop\Java\versions\Java_17`）。本地仓库由 `.mvn/maven.config` 固定为 `E:/develop/.maven/repo`。

## 7. 红牌条款（Agent 违反即停止输出）

- 🚩 硬编码密钥或绝对路径。
- 🚩 在 Controller/Command 层直接写 SQL 或业务逻辑。
- 🚩 未经 ADR 新增依赖。
- 🚩 跳过测试直接提交。
