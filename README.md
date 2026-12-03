# gitfolio

**本地优先的个人学习复盘 Agent**：采集 Git 提交变更，写入本地 SQLite，并通过 LLM 总结与 Markdown 知识库沉淀学习记录。

## 当前能力

**已实现**

- `capture --repo <path>`：使用 JGit 采集提交，统计变更文件数与增删行。
- 增量去重：按仓库路径与提交哈希断点续采，重复执行不会重复写库。
- SQLite 自动建表与持久化，数据默认保存在本地 `data/` 目录。
- 数据库路径、知识库目录均可通过环境变量配置。
- post-commit hook 模板、CLI 全局异常出口（统一错误信息与退出码）。
- Markdown 知识库落盘与手动输入作为内部 Java 服务提供，暂未开放独立 CLI 子命令。
- OpenAI 兼容 LLM 总结服务：可将采集记录或手动笔记总结为中文 Markdown，并通过内容指纹去重后写入知识库。

**规划中**

- 将多条采集记录与手动笔记编排为周报和学习复盘。
- 飞书云文档 MCP 同步。
- 为 LLM 总结与知识库操作开放独立 CLI 子命令。

> **无需 LLM 配置即可体验**：`capture` 不依赖任何 LLM API Key。未配置密钥时，它仍能成功执行 Git 采集、写入本地 SQLite 并输出成功日志；该行为已完成端到端验证。

## 架构

```mermaid
flowchart LR
    A[Git 仓库] -->|post-commit hook / CLI| B[JGit 采集与 diff 统计]
    B --> C[(SQLite 采集记录)]
    D[手动输入] --> C
    B -.->|LlmSummaryService| F[Markdown 知识库]
    D -.->|LlmSummaryService| F
    B -.->|规划中| E[学习复盘 / 周报]
    D -.-> E
    E -.-> F
    F -.->|规划中| G[飞书云文档]
```

实线是当前可用链路，虚线表示服务已具备但自动编排尚未接入，或能力仍在规划中。`LlmSummaryService` 已能完成“LLM 总结 → 自动写知识库”，当前通过 Java Service 调用；周报编排与 CLI 入口仍在规划中。

## Quick Start

前置条件：**JDK 17+**。无需预装 Maven，仓库自带 Maven Wrapper。

**1. 克隆仓库**（将 `<仓库地址>` 替换为实际地址）

```bash
git clone <仓库地址> gitfolio
cd gitfolio
```

**2. 构建**

```bash
./mvnw clean package
```

Windows 使用 `mvnw.cmd clean package`。

> 国内用户建议在 `~/.m2/settings.xml` 中配置阿里云镜像以加速首次构建。镜像只属于本机配置，请勿写入仓库文件。

**3. 运行 demo：采集当前仓库**

```bash
java -jar target/gitfolio-0.1.0-SNAPSHOT.jar capture --repo .
```

首次运行会自动创建 `data/gitfolio.db` 并建表，**不需要配置任何 LLM API Key**。第二次运行会输出“无新增提交，跳过。”，可用于验证增量去重。

## 配置

所有配置均可通过环境变量覆盖，默认值见 `src/main/resources/application.yml`。

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `GITFOLIO_DB_PATH` | `./data/gitfolio.db` | SQLite 数据库文件路径 |
| `GITFOLIO_KNOWLEDGE_DIR` | `./data/knowledge` | Markdown 知识库输出目录 |
| `GITFOLIO_LLM_BASE_URL` | 空 | OpenAI 兼容 API 根地址，如 `https://api.deepseek.com`；`capture` 不需要 |
| `GITFOLIO_LLM_API_KEY` | 空 | LLM API 密钥；`capture` 不需要 |
| `GITFOLIO_LLM_MODEL` | 空 | 模型名称，如 `deepseek-chat`；`capture` 不需要 |
| `GITFOLIO_LLM_CONNECT_TIMEOUT` | `10s` | 连接超时 |
| `GITFOLIO_LLM_REQUEST_TIMEOUT` | `60s` | 单次请求超时 |
| `GITFOLIO_LLM_MAX_INPUT_CHARS` | `12000` | 单次总结输入长度上限 |

私密配置可放入 `application-local.yml`，该文件已被 `.gitignore` 忽略。不要提交密钥、数据库文件或本地运行产物。

## LLM 总结服务

`LlmSummaryService` 已提供两个内部 Java 入口：

- `summarizeCapture(CaptureRecord)`：总结一条 Git 采集记录。
- `summarizeManualNote(ManualNote)`：总结一条手动笔记。

调用后会生成包含“摘要 / 关键要点 / 后续建议”的中文 Markdown，并写入 `knowledge_doc` 表及知识库目录；内容 MD5 重复时返回 `saved=false`，不重复落盘。

配置 `GITFOLIO_LLM_BASE_URL`、`GITFOLIO_LLM_API_KEY`、`GITFOLIO_LLM_MODEL` 后即可由 Java 服务调用。该服务会把提交信息或手动笔记发送到所配置的供应商，请仅输入愿意外发的内容；采集记录提示词不会包含本地仓库绝对路径。本期尚未新增 `summarize` CLI 命令，`capture` 仍保持零 LLM 配置运行。

技术取舍见 [ADR-0009](docs/adr/0009-LLM总结服务.md)。

## Git Hook（可选）

在本仓库根目录执行一次：

```bash
git config core.hooksPath hooks
./mvnw clean package
```

启用后，提交会自动触发采集。未打包时 hook 会跳过，不会打断提交；跨仓库使用方式见 [ADR-0004](docs/adr/0004-GitHook采集机制.md)。

## 开发与协作

**开始任何修改前，请先完整阅读 [AGENTS.md](AGENTS.md)——它是本项目的开源协作公约。** 其中定义了目录约束、编码硬约束、提交规范、依赖白名单、验收命令与红牌条款。

**给新开发者与 AI Agent 的特别提示**：让 AI 工具优先读取 `AGENTS.md`，再开始生成或修改代码。这是熟悉项目架构、避免违反工程约束最快、最可靠的方式。

本地验证：

```bash
./mvnw clean test       # 必须：Spotless 格式门禁 + 单元/集成测试
./mvnw clean verify     # 完整验收：测试 + JaCoCo 60% 覆盖率门禁
sh hooks/tests/post-commit-test.sh  # 可选：Hook 自动化测试（CI 同步执行）
```

分支命名、Conventional Commits 与 PR 检查清单见 [CONTRIBUTING.md](CONTRIBUTING.md)。

## 目录结构

```text
gitfolio/
├── src/main/java/com/gitfolio/   # controller / service / repository / model / config / exception
├── src/main/resources/           # application.yml 与 sql/schema.sql
├── src/test/java/                # JUnit 5 测试
├── docs/adr/                     # 架构决策记录
├── hooks/post-commit             # Git hook 模板
├── hooks/tests/post-commit-test.sh # Hook Shell 自动化测试
├── .github/workflows/ci.yml      # GitHub Actions
├── data/                         # 本地运行产物（不入库）
├── mvnw / mvnw.cmd               # Maven Wrapper，无需预装 Maven
└── pom.xml                       # 依赖与构建配置
```

## 设计决策

关键决策记录位于 [`docs/adr/`](docs/adr/)：

- [ADR-0001：MCP 选型](docs/adr/0001-MCP选型.md)
- [ADR-0004：Git Hook 采集机制](docs/adr/0004-GitHook采集机制.md)
- [ADR-0007：CLI 全局异常处理](docs/adr/0007-CLI全局异常处理.md)
- [ADR-0008：工程标准化与 DevEx 资产](docs/adr/0008-工程标准化与DevEx资产.md)
- [ADR-0009：OpenAI 兼容 LLM 总结服务](docs/adr/0009-LLM总结服务.md)

## 路线图

1. 将多条采集记录与手动输入合成为周报和学习复盘。
2. 打通 Markdown 知识库与飞书云文档同步。
3. 为 LLM 总结与知识库操作开放独立 CLI 子命令。
