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
- `summarize --repo <path> --latest`：总结指定仓库最新一条采集记录，生成中文 Markdown 并通过内容指纹去重后写入知识库。
- `weekly --repo <path> [--days N]`：将指定时间范围内的多条采集记录与手动笔记编排为学习周报，默认最近 7 天。
- `note --content <文本> [--source <来源>]` 或 `note --file <UTF-8文件> [--source <来源>]`：将手动笔记写入 SQLite，无需 LLM Key。
- 手动笔记总结作为内部 Java 服务提供。

**规划中**

- 飞书云文档 MCP 同步。
- 按笔记 ID 总结、知识库查询等更多 CLI 子命令。

> **无需 LLM 配置即可体验**：`capture` 不依赖任何 LLM API Key。未配置密钥时，它仍能成功执行 Git 采集、写入本地 SQLite 并输出成功日志；该行为已完成端到端验证。

## 架构

```mermaid
flowchart LR
    A[Git 仓库] -->|post-commit hook / CLI| B[JGit 采集与 diff 统计]
    B --> C[(SQLite 采集记录)]
    D[手动输入] --> C
    B -.->|LlmSummaryService| F[Markdown 知识库]
    D -.->|LlmSummaryService| F
    B -->|weekly 周报编排| E[学习复盘 / 周报]
    D --> E
    E --> F
    F -.->|规划中| G[飞书云文档]
```

实线是当前可用链路，虚线表示服务已具备但自动编排尚未接入，或能力仍在规划中。`summarize` CLI 已接通“最新采集记录 → LLM 总结 → 自动写知识库”；`weekly` CLI 已接通“多条采集记录 + 手动笔记 → 周报 → 知识库”。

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

### PowerShell 快捷命令（给其他人）

仓库提供可复用的 PowerShell 脚本 `scripts/gitfolio-powershell.ps1`，不需要把绝对路径写进函数体。其他人按下面步骤即可使用同一套命令：

```powershell
# 1. 打开当前用户的 profile
notepad $PROFILE

# 2. 追加下面这行（把 <repo> 换成自己的 gitfolio 仓库路径）
. "<repo>\scripts\gitfolio-powershell.ps1"

# 3. 保存后重开 PowerShell，或立即加载
. $PROFILE
```

可用命令：

```text
gfc --repo .                  采集提交
gfs --repo . --latest         总结最新采集
gfn --content "笔记内容"       录入笔记
gfw --repo . --days 7         生成周报
gfwhere                       查看脚本解析出的项目根、jar、DB、知识库路径
gfbuild                       在项目根执行 ./mvnw.cmd clean package
gfprofile                     打印可粘贴的 profile 引入语句
gfh                           查看帮助
```

脚本通过 `$PSScriptRoot` 或 `$env:GITFOLIO_HOME` 自动定位项目根，不写死任何人的路径；API Key 仍通过 `GITFOLIO_LLM_API_KEY` 环境变量提供，脚本不保存密钥。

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

### 通过 CLI 总结最新提交

先采集，再总结：

```bash
java -jar target/gitfolio-0.1.0-SNAPSHOT.jar capture --repo .
java -jar target/gitfolio-0.1.0-SNAPSHOT.jar summarize --repo . --latest
```

`summarize` 会按规范化仓库路径读取最后写入的采集记录，输出总结主题、Markdown 正文和保存结果；内容 MD5 重复时不会重复写库或落盘。没有采集记录时会提示先执行 `capture`，缺少 `--repo`、`--latest` 或存在未知参数时返回参数错误（退出码 2）。

使用真实供应商前，在本机配置以下环境变量（占位符需替换，勿提交真实密钥）：

```bash
export GITFOLIO_LLM_BASE_URL="https://api.deepseek.com"
export GITFOLIO_LLM_API_KEY="<你的 API Key>"
export GITFOLIO_LLM_MODEL="deepseek-chat"
```

然后重新执行上面的 `summarize` 命令，确认输出 Markdown、退出码为 0，并检查 `data/knowledge/` 与 SQLite 的 `knowledge_doc` 表。若提示 `LLM_CONFIG_INVALID`，按详情中的环境变量名称补齐配置后重试，无需重新采集。该服务会把提交信息或手动笔记发送到所配置的供应商，请仅输入愿意外发的内容；采集记录提示词不会包含本地仓库绝对路径。`capture` 仍保持零 LLM 配置运行。

技术取舍见 [ADR-0009](docs/adr/0009-LLM总结服务.md)。

### 录入手动笔记

```bash
# 短笔记：来源默认 cli
java -jar target/gitfolio-0.1.0-SNAPSHOT.jar note --content "今天学习了 PostGIS 空间索引" --source study

# 多行笔记：读取 UTF-8 文件
java -jar target/gitfolio-0.1.0-SNAPSHOT.jar note --file notes/spatial-index.md
```

两种输入方式互斥。内容最多 12000 字符、来源最多 100 字符；空内容或参数错误返回退出码 2。命令只写 SQLite，不调用 LLM，也不隐式生成总结。保存后可执行 `weekly --repo .`，将对应时间范围内的笔记纳入周报。技术取舍见 [ADR-0011](docs/adr/0011-手动笔记CLI.md)。

### 生成学习周报

```bash
# 汇总当前仓库最近 7 天的采集记录与手动笔记
java -jar target/gitfolio-0.1.0-SNAPSHOT.jar weekly --repo .

# 自定义时间范围（1～365 天）
java -jar target/gitfolio-0.1.0-SNAPSHOT.jar weekly --repo . --days 14
```

周报输出“本周摘要 / 关键进展 / 问题与风险 / 下周计划”，并写入知识库。`--repo` 仅用于筛选 Git 采集记录；手动笔记没有仓库归属，会汇总同一时间范围内的全部笔记。没有可用数据时不会调用 LLM。技术取舍见 [ADR-0010](docs/adr/0010-学习周报编排.md)。

**提交去重口径**：同一 `commit_hash`（忽略大小写）只计一次，保留时间最早的一条；不在 HEAD 历史的旧哈希与 squash 产生的不同哈希提交均按真实记录保留，不按提交信息做内容指纹合并。去重只作用于周报统计与提示词，不删改数据库记录，详见 [ADR-0013](docs/adr/0013-周报提交去重口径.md)。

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
./mvnw clean verify     # 完整验收：Spotless 格式门禁 + 单元/集成测试 + JaCoCo 60% 覆盖率门禁（CI 执行此命令）
sh hooks/tests/post-commit-test.sh        # Hook 自动化测试（CI 同步执行）
bash hooks/tests/cli-e2e-test.sh          # capture/summarize 真实 CLI 去重 E2E（本地 mock LLM，无费用）
bash hooks/tests/llm-failure-e2e-test.sh  # LLM 故障矩阵 E2E：退出码/脱敏/不写库（本地 mock LLM，无费用）
```

两条 E2E 均需先构建出 jar（`clean verify` 会产出），只监听回环地址、使用占位 Key，不访问外网。`clean test` 仍可用于快速迭代，但覆盖率门禁只在 `verify` 触发。CI 成功时会在 Actions Artifacts 归档 `jacoco-report`（HTML + XML）与 `surefire-reports`。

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
- [ADR-0010：学习周报编排](docs/adr/0010-学习周报编排.md)
- [ADR-0011：手动笔记 CLI](docs/adr/0011-手动笔记CLI.md)
- [ADR-0012：手动笔记脏数据与生命周期治理](docs/adr/0012-手动笔记治理.md)
- [ADR-0013：周报提交去重口径](docs/adr/0013-周报提交去重口径.md)

## 路线图

1. 打通 Markdown 知识库与飞书云文档同步。
2. 开放按笔记 ID 总结、知识库查询等更多 CLI 子命令。
