# AGENTS.md — gitfolio 项目协作规范

> 本文件是本项目的最高协作约定。所有 Agent 与开发者的行为以本文件为准，不跨项目复用规则。

## 1. 项目身份

- **项目名**：gitfolio
- **一句话**：本地优先的个人学习复盘 Agent，采集 Git 变更 + 手动输入，经 LLM 总结后写入 SQLite 与 Markdown 知识库。
- **技术栈**：Java 17、Spring Boot 3.2+、MyBatis-Plus 3.5.x、SQLite（sqlite-jdbc 3.41+）、JGit 6.x、JUnit 5。
- **构建工具**：Maven 3.10.2，统一通过 Maven Wrapper（`./mvnw`，Windows 用 `mvnw.cmd`）启动，无需本机预装 Maven；版本由 `.mvn/wrapper/maven-wrapper.properties` 固定。本地仓库路径由开发者本机 `settings.xml` / `MAVEN_ARGS` 决定，**不写入仓库**（ADR-0008）。
- **形态**：CLI 为主 + 可选轻量 Web，禁止前端框架与桌面 GUI。

## 2. 目录结构约束

```
gitfolio/
├── src/main/java/com/gitfolio/
│   ├── controller/   # 仅参数接收与响应组装，禁止业务逻辑
│   ├── service/      # 业务逻辑唯一归属地
│   ├── repository/   # MyBatis-Plus Mapper，禁止写死 SQL
│   ├── model/        # 实体 / DTO / VO
│   ├── config/       # MyBatis-Plus、数据源、全局异常出口等配置类
│   ├── exception/    # 错误码与业务异常（ADR-0007）
│   └── GitfolioApplication.java  # 启动入口，禁止写业务逻辑
├── src/main/resources/
│   ├── application.yml           # 通用配置（占位符引用环境变量）
│   ├── application-local.yml     # 本地私密配置，必须加入 .gitignore
│   └── sql/                      # 建表脚本
├── src/test/java/                # JUnit 5 测试，目录与 main 镜像
├── docs/adr/                     # 架构决策记录，格式 0001-标题.md
├── data/                         # SQLite 与 Markdown 知识库输出，路径必须可配置
├── hooks/                        # Git hook 脚本模板
├── .github/
│   ├── ISSUE_TEMPLATE/           # bug_report.md / feature_request.md
│   ├── pull_request_template.md  # PR 模板
│   └── workflows/ci.yml          # GitHub Actions（监听 main + master）
├── .mvn/
│   ├── jvm.config                # Maven JVM 参数（GJF 所需 --add-exports，ADR-0008）
│   └── wrapper/maven-wrapper.properties  # 固定 Maven 3.10.2
├── .gitattributes                # 锁定 mvnw(LF) / mvnw.cmd(CRLF)
├── mvnw / mvnw.cmd               # Maven Wrapper 入口，无需本机 Maven
├── README.md / CONTRIBUTING.md   # 开源门面与开发指南
└── lombok.config                 # Lombok 生成代码加 @Generated
```

- 禁止在 Main 或 Controller 中写业务逻辑；业务逻辑只放 service 层。
- 仓库内禁止写入本机绝对路径；环境差异一律由不入库的本机配置或环境变量吸收（第 7 节红牌、ADR-0008）。

## 3. 编码硬约束

- 所有 SQL 必须参数化：MyBatis 用 `#{}`，**禁止 `${}` 拼接用户输入**。
- 禁止硬编码 API Key、数据库路径、飞书凭证；一律走环境变量或 `application-local.yml`（该文件不入库）。
- 涉及 SQLite 写操作的方法必须加 `@Transactional`。
- 所有异常必须经**全局异常出口**统一处理，禁止在 Controller 中 try-catch 后吞掉：CLI 阶段用 `ExitCodeExceptionMapper` + `ApplicationFailedEvent`（ADR-0007）；**引入 Web 层后**再补 `@RestControllerAdvice`。
- MyBatis-Plus 分页必须显式指定 `DbType.SQLITE`，否则 count 查询不兼容。
- 单元测试覆盖率不低于 60%，核心 Service 必须有测试。

## 4. 提交规范

- Conventional Commits：`feat` / `fix` / `refactor` / `docs` / `test` / `chore` / `style` / `ci`。
- 每次提交只做一件事，禁止混合重构与功能。

## 5. 依赖白名单

- 只允许引入 `pom.xml` 中已声明的依赖；**新增依赖必须先在 `docs/adr/` 写 ADR 记录理由**，再改 pom。
- 现有白名单（详见 ADR-0002、ADR-0006）：spring-boot-starter / spring-boot-starter-test / mybatis-plus-spring-boot3-starter / sqlite-jdbc / org.eclipse.jgit / org.projectlombok:lombok（仅 model 层 `@Data`，版本由 parent BOM 管理）。
- 构建插件（JaCoCo 见 ADR-0005、Spotless 见 ADR-0008）不属于 dependencies 白名单，但同样须**先写 ADR 再改 pom**，并显式钉死版本。
- Spring AI MCP Server Starter 暂缓引入，作为后续可选项（见 ADR-0001）。
- 禁止引入前端框架或桌面 GUI 库。

## 6. 验收命令

```bash
./mvnw clean compile      # 构建（含 Spotless 格式检查，见 ADR-0008）
./mvnw clean test         # 测试（CI 使用此命令）
./mvnw clean verify       # 完整验收：测试 + JaCoCo 覆盖率门禁
./mvnw spring-boot:run    # 运行（或 java -jar target/*.jar）
```

- 统一使用 `./mvnw`（Windows 用 `mvnw.cmd`），版本由 `.mvn/wrapper/maven-wrapper.properties` 固定为 3.10.2，不依赖本机 Maven。
- 本地仓库路径由开发者本机 `settings.xml` 或不入库的 `MAVEN_ARGS` 决定；仓库内禁止写入绝对路径（第 7 节红牌）。
- 本机如需提速可自行配置镜像，但 `distributionUrl` 与仓库内任何地址都不得指向本机专属镜像（ADR-0008）。

## 7. 红牌条款（Agent 违反即停止输出）

- 🚩 硬编码密钥或绝对路径。
- 🚩 在 Controller/Command 层直接写 SQL 或业务逻辑。
- 🚩 未经 ADR 新增依赖。
- 🚩 跳过测试直接提交。
