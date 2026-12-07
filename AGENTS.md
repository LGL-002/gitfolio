# AGENTS.md — gitfolio 开源协作公约

> 本文件是 gitfolio 的最高协作约定，适用于**所有贡献者与 AI Agent**（含 Coding Agent、代码审查助手）。行为以本文件为准，不跨项目复用规则。
> **接手项目的第一步是完整读取本文件**，再按 `README.md` 的 Quick Start 动手；AI 工具应把本公约作为上下文优先加载。
> 本公约只约束工程行为，**不含任何特定开发者的本机环境或绝对路径假设**；环境差异一律由不入库的本地配置或环境变量吸收。

## 1. 项目身份

- **项目名**：gitfolio
- **一句话**：本地优先的个人学习复盘 Agent，采集 Git 变更 + 手动输入，经 LLM 总结后写入 SQLite 与 Markdown 知识库。
- **技术栈**：Java 17、Spring Boot 3.2+、MyBatis-Plus 3.5.x、SQLite（sqlite-jdbc 3.41+）、JGit 6.x、Jackson 2.x、JUnit 5。
- **构建工具**：Maven 3.10.2，统一通过 Maven Wrapper（`./mvnw`，Windows 用 `mvnw.cmd`）启动，无需预装 Maven；版本由 `.mvn/wrapper/maven-wrapper.properties` 固定。本地仓库路径由开发者本地环境的 `settings.xml` / `MAVEN_ARGS` 决定，**不写入仓库**（ADR-0008）。
- **形态**：CLI 为主 + 可选轻量 Web，禁止前端框架与桌面 GUI。
- **当前能力边界**：Git 采集 → SQLite / Markdown 已可用；**OpenAI 兼容 LLM 总结服务已实现**，可通过 `summarize --repo <path> --latest` 总结最新采集记录，或通过 `weekly --repo <path> [--days N]` 将多条采集记录与手动笔记编排为学习周报并写入知识库。手动笔记可通过 `note --content <文本>` 或 `note --file <UTF-8文件>` 写入（来源可选，默认 `cli`），手动笔记总结仍为内部 Java Service。`capture` 命令不依赖任何 LLM API Key，零配置即可成功执行并写入本地库（已端到端实测）。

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
├── mvnw / mvnw.cmd               # Maven Wrapper 入口，无需预装 Maven
├── README.md / CONTRIBUTING.md   # 开源门面与开发指南
└── lombok.config                 # Lombok 生成代码加 @Generated
```

- 禁止在 Main 或 Controller 中写业务逻辑；业务逻辑只放 service 层。
- 仓库内禁止写入任何绝对路径；环境差异一律由不入库的本地配置或环境变量吸收（第 7 节红牌、ADR-0008）。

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
- **例外（工具链基线）**：引入 Spotless 时的全量格式化提交 `style: 统一代码格式` 不受上条限制——它会一次性触碰全部 Java 源文件，属于格式化基线对齐，不是功能改动。该笔由贡献者在 `./mvnw spotless:apply` 后单独提交；此后新增代码仍须逐笔保持"一次一事"（ADR-0008）。
- 提交前必须通过第 6 节的本地验证，禁止跳过测试直接提交（第 7 节红牌）。

## 5. 依赖白名单

- 只允许引入 `pom.xml` 中已声明的依赖；**新增依赖必须先在 `docs/adr/` 写 ADR 记录理由**，再改 pom。
- 现有白名单（详见 ADR-0002、ADR-0006、ADR-0009）：spring-boot-starter / spring-boot-starter-json / spring-boot-starter-test / mybatis-plus-spring-boot3-starter / sqlite-jdbc / org.eclipse.jgit / org.projectlombok:lombok（仅 model 层 `@Data`，版本由 parent BOM 管理）。
- 构建插件（JaCoCo 见 ADR-0005、Spotless 见 ADR-0008）不属于 dependencies 白名单，但同样须**先写 ADR 再改 pom**，并显式钉死版本。
- Spring AI MCP Server Starter 暂缓引入，作为后续可选项（见 ADR-0001）。
- 禁止引入前端框架或桌面 GUI 库。

## 6. 验收命令

Java 构建与测试全部通过 Maven Wrapper 执行，**不使用裸 `mvn`**；Shell 测试直接运行：

```bash
./mvnw clean compile      # 构建（Spotless check 绑定 compile，格式不合规即失败，ADR-0008）
./mvnw clean test         # 测试（CI 使用此命令；同样经过 compile，故带格式门禁）
./mvnw clean verify       # 完整验收：测试 + JaCoCo 60% 覆盖率门禁
./mvnw spotless:apply     # 本地一键格式化（提交 style: 基线前执行）
./mvnw spring-boot:run    # 运行（或 java -jar target/*.jar）
sh hooks/tests/post-commit-test.sh  # Hook 自动化测试（CI 同步执行）
```

- 统一使用 `./mvnw`（Windows 用 `mvnw.cmd`），版本由 `.mvn/wrapper/maven-wrapper.properties` 固定为 3.10.2，**不依赖开发者预装 Maven**；裸 `mvn` 不得写入文档或脚本。
- 本地仓库路径由开发者本地环境的 `settings.xml` 或不入库的 `MAVEN_ARGS` 决定；仓库内禁止写入绝对路径（第 7 节红牌）。
- 首次构建较慢时可在本地 `~/.m2/settings.xml` 配置镜像加速（详见 `README.md`），但 `distributionUrl` 与仓库内任何地址都不得写死镜像（ADR-0008）——镜像属于本机配置，不是项目约定。

## 7. 红牌条款（Agent 违反即停止输出）

- 🚩 硬编码密钥或绝对路径。
- 🚩 在 Controller/Command 层直接写 SQL 或业务逻辑。
- 🚩 未经 ADR 新增依赖。
- 🚩 跳过测试直接提交。

## 8. 变更审计（强制）

每次任务只要**产生了文件写入**（代码、配置、脚本、文档、迁移脚本都算），结束前必须向
[`docs/AI_CHANGELOG.md`](docs/AI_CHANGELOG.md) 追加一条记录；纯只读分析可记录为「无文件改动」。
本机制只约束本仓库，不跨项目复用其他项目的审计约定。

固定格式（字段不可省略）：

```
### #编号 · YYYY-MM-DD · 一句话标题
- 你的要求：
- 改动：
- 影响范围：
- 如何验证：
- 遗留：
```

规则：

- 一条任务一条记录，**不改写历史条目**；发现写错就追加一条更正记录。
- 编号连续递增，标题写用户能看懂的话，不要只写类名。
- 「改动」须列到文件级，并说明对运行时行为的影响（有影响 / 无影响）。
- 「如何验证」须是可执行命令或明确操作步骤，不能写「已验证」。
- 涉及代码的改动，「如何验证」至少包含第 6 节的对应验收命令。
- 记录是交付的一部分：**没写审计日志，任务不算完成**。
