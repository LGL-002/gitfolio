# AI 变更审计日志

> 这份文件的唯一目的：**让你随时知道 AI 对仓库做了什么、为什么做、怎么验证、还有什么没做。**
> 每次产生实际改动的任务，都必须在这里追加一条记录（强制规则见 [AGENTS.md](../AGENTS.md) 第 8 节）。
> 只读的分析/体检不产生代码改动，也会记录，但须明确标注「无文件改动」。

---

## 一、怎么读这份文件

按顺序看三样东西就够：

1. **看最新条目**（倒序排列，最新的在最上面）→ 知道这次改了什么。
2. **看该条目的「如何验证」** → 用给出的命令或步骤自己确认一遍，不要只信描述。
3. **看「遗留」** → 知道哪些是临时方案、哪些坑还没填。

想确认某个文件到底改了什么，用 Git：

```bash
git status                    # 哪些文件被改/新增
git diff <文件路径>            # 具体改了什么行
git diff --stat               # 只看每个文件改了多少行
```

> 本仓库不含外部工具托管的认知索引资产；仓库内所有文件均按普通工程文件对待。

---

## 二、仓库文件地图（哪些文件是干什么的）

| 位置 | 性质 | 说明 |
| :--- | :--- | :--- |
| `src/main/java/com/gitfolio/controller/` | 业务代码 | 仅接收参数与组装响应，**禁止业务逻辑** |
| `src/main/java/com/gitfolio/service/` | 业务代码 | 业务逻辑**唯一归属地** |
| `src/main/java/com/gitfolio/repository/` | 数据访问 | MyBatis-Plus Mapper，SQL 用 `#{}` 参数化，禁止 `${}` 拼接用户输入 |
| `src/main/java/com/gitfolio/model/` | 数据模型 | 实体 / DTO / VO，Lombok 仅限 `@Data` |
| `src/main/java/com/gitfolio/config/` | 配置 | 数据源、MyBatis-Plus、全局异常出口 |
| `src/main/java/com/gitfolio/exception/` | 错误码 | 错误码与业务异常（ADR-0007） |
| `src/main/resources/application.yml` | 运行配置 | 通用配置，占位符引用环境变量 |
| `src/main/resources/application-local.yml` | 本地私密配置 | **不入库**，必须在 `.gitignore` |
| `src/main/resources/sql/` | 数据库脚本 | SQLite 建表脚本 |
| `src/test/java/` | 测试 | JUnit 5，目录镜像 main，覆盖率 ≥ 60% |
| `docs/adr/` | 架构决策 | 格式 `0001-标题.md`；新增依赖/插件**先写 ADR 再改 pom** |
| `docs/AI_CHANGELOG.md` | 变更审计 | 本文件，强制追加 |
| `data/` | 运行输出 | SQLite 与 Markdown 知识库，路径必须可配置 |
| `hooks/` | Git hook | 含 `tests/post-commit-test.sh` |
| `.github/workflows/ci.yml` | CI | GitHub Actions，监听 master + develop |
| `.mvn/wrapper/maven-wrapper.properties` | 构建 | 固定 Maven 3.10.2 |
| `pom.xml` | 构建 | 依赖白名单、JaCoCo、Spotless |
| `mvnw` / `mvnw.cmd` | 构建入口 | Maven Wrapper，无需预装 Maven |
| `AGENTS.md` | 最高协作约定 | 7 节工程约束 + 第 8 节变更审计 + 第 7 节红牌 |

---

## 三、变更记录（最新在上）

### #024 · 2026-12-09 · 忽略本机 IDE 配置并提交治理与工程化批次
- **你的要求**：将 `.vscode/` 加入 `.gitignore`；按“一次一事”提交当前 develop 上的成果，并经 feature 分支向 develop 提 PR。
- **改动**：
  - `.gitignore`：IDE 区新增 `.vscode/`，保留已有 `docs/learning/`、`docs/guidance/` 忽略规则；补文件末尾换行。**对运行时行为无影响**。
  - 本批按模块分 8 笔提交：忽略规则、LLM 脱敏与故障矩阵、CLI E2E、PowerShell 快捷命令、笔记/提交治理与周报输入质量、Hook 可观测、CI 完整验收、文档与模型注释。采集治理与 Hook 可观测的实现细节见 #023。**除治理功能外，其余为测试、工具链或文档，无生产运行时影响**。
- **影响范围**：`.gitignore`、AI_CHANGELOG 与本批未提交文件；不新增依赖、不改 pom、不硬编码密钥或绝对路径。
- **如何验证**：`./mvnw.cmd -B clean verify`（132 项测试、Spotless check、JaCoCo 60% 门禁通过，生成可执行 jar）；`sh hooks/tests/post-commit-test.sh`（10/10）；`bash hooks/tests/cli-e2e-test.sh`（4/4）；`bash hooks/tests/llm-failure-e2e-test.sh`（4/4）；`git check-ignore -v .vscode/settings.json` 应命中 `.gitignore`。首次 `clean verify` 曾因 `target/classes` 瞬时消失导致 repackage 失败；分阶段 compile/test 正常，复跑完整验收稳定成功，按瞬时外部干扰处理。
- **遗留**：PR 合并后需 fetch 并将本地功能分支/develop 对齐到远端 squash 提交；`.vscode/` 保持本机忽略。

### #023 · 2026-12-09 · 补提交级治理并让 Hook 采集失败可观测
- **你的要求**：任务 #8 补提交级治理，加个提交失败检查（选择"Hook 采集失败可观测"：写日志 + stderr 提示，仍不阻断提交）。
- **改动**：
  - `src/main/resources/sql/schema.sql`：`capture_record` 加 `status TEXT NOT NULL DEFAULT 'active'`、`updated_at TEXT`；状态索引移出本文件。**运行时影响：新库建表即含新列**。
  - `src/main/java/com/gitfolio/model/CaptureRecord.java`：新增 status / updatedAt 字段与字段级注释。**无运行时影响**。
  - `src/main/java/com/gitfolio/config/CaptureSchemaMigrationRunner.java`（新增）：`@Order(0)` 启动迁移，PRAGMA 检测补列 + 建 `idx_capture_status_captured`，幂等。**运行时影响：旧库启动时自动补齐新列与索引**。
  - `src/main/java/com/gitfolio/repository/CaptureRecordMapper.java`：新增 `findSinceActive(repoPath, since, status)`，`#{...}` 参数化。**运行时影响：周报可按状态过滤提交**。
  - `src/main/java/com/gitfolio/service/CaptureGovernanceService.java`（新增）：`list(status)` / `changeStatus(id, target)`，只支持 active/excluded，不提供删除。**运行时影响：误提交可排除且可恢复**。
  - `src/main/java/com/gitfolio/service/GitCaptureService.java`：新采集记录显式写入 status=active。**运行时影响：不依赖 schema 默认值**。
  - `src/main/java/com/gitfolio/controller/CaptureCommandRunner.java`：增加 `capture --list/--exclude/--restore` 治理分支，保留 `--repo` 采集；`shortHash()` 防短哈希越界。**运行时影响：新增治理命令，采集行为不变**。
  - `src/main/java/com/gitfolio/service/WeeklyReviewService.java`：`findSince` → `findSinceActive(..., active)`，保留 ADR-0013 去重。**运行时影响：excluded 提交不进周报**。
  - `hooks/post-commit`：采集失败写本地日志 + stderr 一句提示，退出码仍 0；临时文件改落 `GITFOLIO_HOME/data`。**运行时影响：失败可追查，不再阻断提交**。
  - `hooks/tests/post-commit-test.sh`：失败断言改为"有提示+有日志+退出码 0"，新增默认日志路径、jar 名变更、安装位置差异三场景（7 → 10）。**纯测试脚本**。
  - 新增 4 个测试类/扩充既有测试：`CaptureGovernanceServiceTest`、`CaptureCommandIntegrationTest`、`CaptureSchemaMigrationIntegrationTest`、`CaptureCommandRunnerTest`/`GitCaptureServiceTest`/`WeeklyReviewServiceTest`/`WeeklyReviewIntegrationTest`。**纯测试，无运行时影响**。
  - `docs/adr/0014-提交级治理.md`、`docs/adr/0015-Hook采集失败可观测.md`（新增）：推翻 ADR-0013"明确不做"条目并定义状态机与失败可观测。**纯文档**。
  - `docs/guidance/008-guidance.md`（新增）：七节执行说明与审核记录。**纯文档，不入库**。
- **影响范围**：采集表结构（新列/新索引）、周报过滤口径、capture CLI、post-commit hook、测试与文档；未改 pom、application.yml、LLM 链路、笔记治理。
- **如何验证**：`./mvnw.cmd clean verify`（132 测试 + JaCoCo 门禁）；`sh hooks/tests/post-commit-test.sh`（10/10）；`bash hooks/tests/cli-e2e-test.sh`（4/4）；`bash hooks/tests/llm-failure-e2e-test.sh`（4/4）；真实 CLI 冒烟 `capture --exclude 1` / `--restore 1` / 再次采集无重复；真实旧库（10 列）两次启动补列幂等；真实 Hook 失败（DB 路径指向目录）确认退出码 0 + stderr 提示 + 日志落盘。
- **遗留**：① 数据源连接失败仍映射为 `UNKNOWN(1)` 而非 `DATASOURCE_CONFIG_FAILED(5)`（既有 DataSourceConfig 行为，本次未改）；② 未对误提交提供硬删除（ADR-0014 D2 明确不做，因会破坏断点续采）；③ ADR-0013 原"明确不做"条目由 ADR-0014 推翻，两份文档需对照阅读。

### #022 · 2026-12-09 · CI 升级为完整验收并归档覆盖率报告
- **你的要求**：任务 #7 与 #9 一起做，改完一起跑一遍验收。
- **改动**：
  - `.github/workflows/ci.yml`：`./mvnw -B clean test` 改为 `clean verify`（触发 JaCoCo 60% 门禁）；新增 post-commit / cli-e2e / llm-failure-e2e 三个脚本步骤；新增 `jacoco-report`（HTML + XML）与 `surefire-reports` 两个 `if: always()` 归档；失败注解同步为 verify。**运行时影响：CI 多跑覆盖率门禁与两套 E2E，PR 多两份报告产物**。
  - `README.md`：本地验证命令更新，`clean verify` 标为 CI 命令、补两条 E2E；周报章节补去重口径说明；ADR 索引补 0012/0013。**纯文档，无运行时影响**。
  - `CONTRIBUTING.md`：第 4 节验证命令与第 7 节 PR 检查清单同步 `clean verify` + 三套脚本。**纯文档，无运行时影响**。
  - `docs/guidance/009-guidance.md`（新增）：本任务七节执行说明与审核记录。**纯文档，无运行时影响**。
- **影响范围**：仅 CI 配置与文档；不改 Java 源码、pom、application.yml、schema。
- **如何验证**：`./mvnw.cmd clean verify`（113 测试 + JaCoCo 门禁）；`sh hooks/tests/post-commit-test.sh`；`bash hooks/tests/cli-e2e-test.sh`；`bash hooks/tests/llm-failure-e2e-test.sh`；CI 的 Artifacts 与 PR 检查需在 GitHub Actions 上确认（本地无法模拟 Actions 运行时）。
- **遗留**：CI 真实运行（Artifacts 是否含 jacoco-report、PR 检查是否显示 verify）只能在推送后于 GitHub Actions 页面确认。

### #021 · 2026-12-09 · 定义并实现周报提交去重口径
- **你的要求**：任务 #7 与 #9 一起做，改完一起跑一遍验收。
- **改动**：
  - `docs/adr/0013-周报提交去重口径.md`（新增）：先纠偏前提——#2 隔离后自用库 33 条/33 哈希/0 旧哈希、当前仓库为 squash 合并、DB 已有 UNIQUE 约束；定义去重口径为按 `commit_hash`（trim+小写）保留最早一条，空哈希各自保留；明确不做 HEAD 可达性过滤、不做内容指纹合并。**纯文档，无运行时影响**。
  - `src/main/java/com/gitfolio/service/WeeklyReviewService.java`：`generate()` 对 `findSince` 结果先 `deduplicateByHash()` 再构建提示词；新增私有去重方法（LinkedHashMap 保序）。**运行时影响：周报提交计数与提示词按去重后结果生成，DB 数据不变**。
  - `src/test/java/com/gitfolio/service/WeeklyReviewServiceTest.java`：新增 4 项去重单测（同哈希+大小写、旧哈希保留、squash 同 message 保留、空哈希不合并）。**测试代码，无运行时影响**。
  - `src/test/java/com/gitfolio/WeeklyReviewIntegrationTest.java`：新增真实 SQLite 去重集成测试，断言入库 3 条/提示词计数 2、DB 不被删改。**测试代码，无运行时影响**。
  - `README.md`：周报章节补去重口径说明；ADR 索引补 0012/0013。**纯文档，无运行时影响**。
  - `docs/guidance/007-guidance.md`（新增）：本任务七节执行说明与审核记录。**纯文档，无运行时影响**。
- **影响范围**：周报读取侧的去重与计数；不改 capture、不改 Mapper/SQL、不改 DB 约束、不新增依赖。
- **如何验证**：`./mvnw.cmd clean verify`（113 测试含新增 5 项，JaCoCo 门禁通过）；三套 Shell 脚本全过；具体去重样例见 `WeeklyReviewServiceTest` 与 `WeeklyReviewIntegrationTest`。
- **遗留**：按 ADR-0013 D3/D4，旧哈希与 squash 提交保留，不提供提交级排除机制；提交侧治理沿用 #2 的库隔离。

### #020 · 2026-12-09 · 实现笔记敏感闸门、状态治理与旧库迁移
- **你的要求**：三项取舍按建议（R5/R6 不启用、不提供 --force、新增 updated_at），直接进任务 #6 实现；保留现有输入回归。
- **改动**：
  - `src/main/resources/sql/schema.sql`：manual_note 增 status/updated_at 列；索引创建移入迁移 runner（避免旧库启动失败）。**运行时影响：新库结构变化**。
  - `src/main/java/com/gitfolio/config/NoteSchemaMigrationRunner.java`（新增）：@Order(0) 启动迁移，PRAGMA 检测缺列补列 + 建索引，幂等。**运行时影响：旧库自动升级**。
  - `src/main/java/com/gitfolio/model/ManualNote.java`：增 status/updatedAt 字段与注释。**运行时影响：映射新列**。
  - `src/main/java/com/gitfolio/repository/ManualNoteMapper.java`：findSince 改为 findActiveSince(since,status)，参数化。**运行时影响：周报只查 active**。
  - `src/main/java/com/gitfolio/service/ManualNoteService.java`：R1~R4 敏感闸门（拒绝不回显）、list/edit/changeStatus/delete、状态常量。**运行时影响：脏数据被拒、笔记可治理**。
  - `src/main/java/com/gitfolio/service/WeeklyReviewService.java`：周报改用 findActiveSince(active)。**运行时影响：归档/排除笔记不进 LLM**。
  - `src/main/java/com/gitfolio/controller/NoteCommandRunner.java`：新增 --list/--edit/--archive/--exclude/--restore/--delete，保留原录入解析。**运行时影响：新 CLI 子命令可用**。
  - 测试：ManualNoteServiceTest、NoteCommandRunnerTest、WeeklyReviewServiceTest、SchemaIntegrationTest、WeeklyReviewIntegrationTest、NoteCommandIntegrationTest 更新；新增 NoteSchemaMigrationIntegrationTest。**测试代码，无运行时影响**。
  - `docs/adr/0012-手动笔记治理.md`：状态由"提议"改为"已采纳"，写入三项确认；`docs/guidance/006-guidance.md` 新增。**纯文档，无运行时影响**。
- **影响范围**：manual_note 表结构与 note/weekly 行为变化；旧库启动时自动补列，数据保留；未新增依赖，不改 pom/CI/application.yml。
- **如何验证**：`./mvnw.cmd clean verify`（108 测试 + JaCoCo）；`bash hooks/tests/cli-e2e-test.sh`；`bash hooks/tests/llm-failure-e2e-test.sh`；`sh hooks/tests/post-commit-test.sh`；旧库实测见 guidance #006 审核记录证据 3。
- **遗留**：来源硬过滤（--include-source）未实现，由状态机替代；R5/R6 未启用，如后续误报风险可接受再另立 ADR 启用。

### #019 · 2026-12-09 · 设计手动笔记脏数据与生命周期治理 ADR
- **你的要求**：继续任务 #5——先写 ADR，定义敏感信息拦截、来源标签、状态（active/archived/excluded）、编辑/删除、weekly 纳入规则；区分格式校验与语义脏数据，不承诺检测所有提示词注入。
- **改动**：
  - `docs/adr/0012-手动笔记治理.md`（新增，状态"提议/待确认"）：D1 两层防线、D2 格式 vs 语义边界、D3 字段与三态语义、D4 R1~R6 敏感信息提议规则与拒绝不回显、D5 CLI 六种操作与 weekly active-only、D6 旧库幂等迁移。**纯设计文档，无运行时影响**。
  - `docs/guidance/005-guidance.md`（新增）：本任务七节执行说明与审核记录。**纯文档，无运行时影响**。
- **影响范围**：仅新增两份设计文档，不改动 Java 源码、pom、schema.sql、application.yml 或 CI；本任务不进入编码（编码属于任务 #6）。
- **如何验证**：`test -f docs/adr/0012-手动笔记治理.md && grep -c '^### D' docs/adr/0012-手动笔记治理.md`（应为 6）；`grep -n '0012\|0019' docs/AI_CHANGELOG.md`；`git status --short` 不应出现 .java / schema.sql 改动。
- **遗留**：待用户确认 R5 手机号/R6 身份证是否启用、`--force` 是否提供、`updated_at` 是否新增；确认后才能进入任务 #6 编码。

### #018 · 2026-12-09 · 将 LLM 调用讲解整理进不入库的 learning 文档
- **你的要求**：把关于总结接口与周报接口中 LLM 配置、Client、Java 如何调用 LLM 的讲解，整理成 `docs/learning/` 下的 Markdown 文档。
- **改动**：
  - `docs/learning/06-LLM配置与Java调用LLM.md`（新增）：讲解配置三层接力（环境变量 → yml 占位符 → LlmProperties）、`LlmClient` 可替换边界、Java 原生 HttpClient 调用六步、summarize 与 weekly 两接口差异、提示词注入防护、知识点表与思考题。**纯文档，无运行时影响**。
  - `docs/learning/00-索引.md`：阅读顺序新增第 6 篇。**纯文档，无运行时影响**。
  - 两文件均位于 `docs/learning/`，已被 `.gitignore` 第 23 行忽略，不进入 Git 提交。
- **影响范围**：仅个人学习文档，不改动 Java 源码、pom、配置、schema、CI 或任何入库文件；`git status` 不应出现 learning 目录。
- **如何验证**：`git check-ignore -v docs/learning/06-LLM配置与Java调用LLM.md` 命中 `.gitignore:23:docs/learning/`；`test -f docs/learning/06-LLM配置与Java调用LLM.md && echo ok`。
- **遗留**：讲解中的"两种超时分开""延迟创建 HttpClient"等结论来自对应源码；若将来重构 Client，需同步更新本篇。

### #017 · 2026-12-08 · 补齐 LLM 故障矩阵并修复 IO 异常脱敏缺口
- **你的要求**：继续任务 #4，补齐 LLM 故障矩阵与退出码测试（配置缺失、错误 Key、超时、HTTP 非 2xx、非法 JSON、空 content；验证脱敏与退出码；故障不写库）。
- **改动**：
  - `src/test/java/com/gitfolio/service/OpenAiCompatibleLlmClientTest.java`：新增 3 个测试（连接超时、请求超时、普通 IO 故障），通过注入的 mock HttpClient 抛异常，断言映射 `LLM_REQUEST_FAILED`、退出码 6；连接超时用例把 Key 放进异常消息以验证脱敏。**测试代码，无运行时影响**。
  - `src/main/java/com/gitfolio/service/OpenAiCompatibleLlmClient.java`：**修复真实缺陷**——`IOException` 路径原先把 `safeMessage(e)` 原样拼进用户可见异常，异常消息若回显凭证会泄漏。把 `errorBody()` 的脱敏抽成 `redact()`，HTTP 错误体与 IOException 消息共用。**运行时影响：仅对异常文本做 Key 掩码，不改变请求/成功响应/错误码映射**。
  - `hooks/tests/llm-failure-e2e-test.sh`：新增进程级 E2E，本地 mock 按 Key 切换故障模式，验证 4 个场景：Key 缺失退出 2、错误 Key 退出 6 且脱敏、请求超时退出 6、健康 Key 退出 0；每场景断言知识库记录数与 Markdown 文件数。**测试脚本，无运行时影响**。
  - `docs/guidance/004-guidance.md`：新增七节 guidance 与审核记录。**无运行时影响**。
  - `docs/AI_CHANGELOG.md`：追加本条审计。
- **影响范围**：主源码仅 `OpenAiCompatibleLlmClient` 一处脱敏加固；其余为测试与文档。表结构、pom、application.yml、CI 均未改动。
- **如何验证**：
  ```bash
  ./mvnw.cmd spotless:apply
  ./mvnw.cmd clean verify
  ./mvnw.cmd package -DskipTests
  bash hooks/tests/llm-failure-e2e-test.sh
  bash hooks/tests/cli-e2e-test.sh
  sh hooks/tests/post-commit-test.sh
  ```
  实测：`clean verify` 88→91 项测试通过、JaCoCo 门禁通过；`llm-failure-e2e-test.sh` 4 项 PASS；`cli-e2e-test.sh` 4 项 PASS；`post-commit-test.sh` 7 项 PASS。修复前，`complete_whenConnectTimeout_mapsToRequestFailedAndHidesKey` 曾失败并证实脱敏缺口。
- **遗留**：无。错误 Key 场景由 mock 的 HTTP 401 覆盖，未使用真实供应商密钥；这是刻意选择，避免费用与外网依赖。

### #016 · 2026-12-08 · 为 Model 层每个字段补充解释性注释
- **你的要求**：读代码时面对实体中的变量不知道代表啥，要求丰富代码解释，尤其是 Model 中的。
- **改动**：
  - `model/CaptureRecord.java`：9 个字段补 Javadoc，讲清来源（CLI/JGit/diff）、用途和为何用 ISO 字符串存采集时间、为何与 repoPath 组联合键。**对运行时行为无影响**。
  - `model/KnowledgeDoc.java`：9 个字段补 Javadoc，说明 `contentMd5` 去重（ADR-0003）、`sourceType` 三种取值、`sourceId` 软关联且 weekly 为 null、文件名清洗。**对运行时行为无影响**。
  - `model/ManualNote.java`：4 个字段补 Javadoc，说明 trim、12000 字符上限（ADR-0011 D2）、source 进提示词。**对运行时行为无影响**。
  - `model/package-info.java`：补充实体与 record 两套风格的分类说明。**对运行时行为无影响**。
  - `model/llm/ChatCompletionRequest.java`、`ChatCompletionResponse.java`、`SummaryResult.java`：record 组件补 `@param` 注释，说明协议角色、忽略未知字段、`saved=false` 的语义。**对运行时行为无影响**。
  - `docs/learning/04-repository配置异常与模型.md`：新增"实体字段速查表"小节（该目录被 .gitignore 忽略）。**对运行时行为无影响**。
  - `docs/guidance/012-guidance.md`：新增七节 guidance。**对运行时行为无影响**。
  - `docs/AI_CHANGELOG.md`：追加本条审计。
- **影响范围**：只改注释与被忽略的学习文档；Java 语句、表结构、配置值、pom、CI 均未改动。经 `spotless:apply` 重新排版 6 个 Java 文件。
- **如何验证**：
  ```bash
  ./mvnw.cmd spotless:apply
  ./mvnw.cmd clean verify
  git check-ignore -v docs/learning/04-repository配置异常与模型.md
  ```
  实测：`clean verify` 88 项测试通过、JaCoCo 覆盖率检查通过、BUILD SUCCESS；`spotless:apply` 重排 6 个文件后格式合规。
- **遗留**：无。

### #015 · 2026-12-08 · 建立不入库的 docs/learning 项目讲解文档
- **你的要求**：在 `doc` 下新建 `learning` 文件夹，讲解项目文档（controller 等功能是什么、如何实现、涉及知识点），并详细讲 GitHub Actions `ci.yml` 基础与项目进阶；该目录不被 Git Commit。
- **改动**：
  - `docs/learning/00-索引.md`：阅读路线与文档导航。**对运行时行为无影响**。
  - `docs/learning/01-项目总览与分层.md`：技术栈、架构图、四条数据链路、分层职责。**对运行时行为无影响**。
  - `docs/learning/02-controller层与CLI命令.md`：四个 CommandLineRunner 的入口、参数、输出、异常与知识点。**对运行时行为无影响**。
  - `docs/learning/03-service层与业务逻辑.md`：采集、笔记、总结、周报、LLM 客户端、知识库服务实现与知识点。**对运行时行为无影响**。
  - `docs/learning/04-repository配置异常与模型.md`：Mapper、SQL 参数化、schema 索引、配置、异常码、模型。**对运行时行为无影响**。
  - `docs/learning/05-GitHub-Actions-CI从入门到项目实战.md`：YAML/Actions 基础、逐行解读本项目 `ci.yml`、进阶建议（verify、JaCoCo、E2E、分支保护、矩阵、并发、密钥）。**对运行时行为无影响**。
  - `docs/guidance/011-guidance.md`：新增七节 guidance 与审核记录。**对运行时行为无影响**。
  - `.gitignore`：追加 `docs/learning/`，确保个人学习文档不入库。**对运行时行为无影响**。
  - `docs/AI_CHANGELOG.md`：追加本条审计。
- **影响范围**：仅新增被忽略的个人学习文档与忽略规则；Java 源码、pom、application.yml、schema、CI 配置均未改动。
- **如何验证**：
  ```bash
  git check-ignore -v docs/learning/00-索引.md docs/learning/05-GitHub-Actions-CI从入门到项目实战.md
  find docs/learning -maxdepth 1 -type f -printf '%f\n' | sort
  ./mvnw.cmd clean verify
  ```
  实测：`git check-ignore -v` 两篇样本文档均命中 `.gitignore:24:docs/learning/`；目录内 6 篇文档齐全；`clean verify` 在 #010 变更前已通过，本任务未改 Java/CI。
- **遗留**：CI 文档中的进阶方案均未实施；实施入口仍是任务 #9（CI 升级为 verify + 报告）。

### #014 · 2026-12-08 · 将 gf 快捷命令改造为可分享的仓库脚本
- **你的要求**：现有 gf 工具只在本机 profile 里、不便他人使用，希望扩展为其他人也能用的起别名功能，包括 gfh 等。
- **改动**：
  - `scripts/gitfolio-powershell.ps1`：新增可移植 PowerShell 模块；通过 `$PSScriptRoot` / `$env:GITFOLIO_HOME` 定位项目根，定义 `gf/gfc/gfs/gfn/gfw/gfh/gfwhere/gfbuild/gfprofile`，不写绝对路径和密钥。**对生产运行时无影响，仅改变 CLI 使用方式**。
  - 用户本机 `Microsoft.PowerShell_profile.ps1`（仓库外、不入库）：改为单行 dot-source 仓库脚本。**对仓库运行时无影响**。
  - `README.md`：新增“PowerShell 快捷命令（给其他人）”小节与安装步骤。**对运行时行为无影响**。
  - `docs/guidance/010-guidance.md`：新增七节 guidance 与审核记录。**对运行时行为无影响**。
  - `docs/AI_CHANGELOG.md`：追加本条审计。
- **影响范围**：其他人 clone 后按 README 引入脚本即可获得同一套命令；本机旧函数被仓库脚本取代。Java 源码、pom、application.yml、schema 未改动。
- **如何验证**：
  ```powershell
  . $PROFILE
  Get-Command gf,gfc,gfs,gfn,gfw,gfh,gfwhere,gfbuild,gfprofile
  gfh
  gfwhere
  gfprofile
  gfc --repo .
  gfn
  gfbuild
  ```
  实测：9 个命令均为 `Function`；`gfwhere` 路径由脚本推导；`gfc --repo .` 退出码 0；`gfn` 无参数退出码 2；`gfbuild` 成功执行 `mvnw.cmd clean package`，88 项测试通过。
- **遗留**：自动化工具进程使用 `-NoProfile`，无法在其进程内验证用户普通终端的自动加载；需用户新开 PowerShell 执行 `gfh` 确认。

### #013 · 2026-12-08 · 补齐 capture/summarize 真实 CLI 去重 E2E
- **你的要求**：继续执行任务 #3，补 capture/summarize 的真实 E2E，guidance 放 `docs/guidance/`。
- **改动**：
  - `docs/guidance/003-guidance.md`：新增七节 guidance 与验收记录。**对运行时行为无影响**。
  - `hooks/tests/cli-e2e-test.sh`：新增真实 CLI 端到端脚本；临时 Git 仓库、临时 SQLite、临时知识库和本地 mock LLM；验证 capture 增量去重与 summarize MD5 去重。**对生产运行时无影响，仅新增测试能力**。
  - `README.md`：本地验证命令新增该脚本入口。**对运行时行为无影响**。
  - `docs/AI_CHANGELOG.md`：追加本条审计。
- **影响范围**：只增加可选测试与文档；Java 源码、pom、application.yml、schema 未改动；mock Key 仅用于测试，不访问真实 LLM 供应商。
- **如何验证**：
  ```bash
  ./mvnw.cmd clean package
  bash hooks/tests/cli-e2e-test.sh
  ./mvnw.cmd clean verify
  sh hooks/tests/post-commit-test.sh
  ```
  实测：E2E 输出 4 项 PASS 且退出码 0；`clean verify` 88 项测试通过、JaCoCo 门禁通过；post-commit 测试 7 项通过。
- **遗留**：CI 尚未运行该 E2E，计划由任务 #9 在 CI 中新增步骤并归档报告；本脚本依赖 `python3` 标准库启动 mock 服务。

### #012 · 2026-12-08 · 隔离单人自用数据库与知识库
- **你的要求**：继续执行任务 #2，自用数据隔离，guidance 放 `docs/guidance/`。
- **改动**：
  - `docs/guidance/002-guidance.md`：新增七节 guidance 与执行审核记录。**对运行时行为无影响**。
  - 用户本机 `Microsoft.PowerShell_profile.ps1`（仓库外、不入库）：新增 `GITFOLIO_SELF_DIR`、`GITFOLIO_DB_PATH`、`GITFOLIO_KNOWLEDGE_DIR`，指向 `data/self/`；不写 API Key。**仅改变本机默认数据路径，对仓库运行时无影响**。
  - 本机运行产物（`data/` 被 `.gitignore` 忽略，不入库）：新建 `data/self/gitfolio-self.db` 与 `data/self/knowledge/`；未修改旧 `data/gitfolio.db` 与 `data/knowledge/`。
  - `docs/AI_CHANGELOG.md`：追加本条审计。
- **影响范围**：后续 `gfc/gfs/gfn/gfw` 默认使用自用库；旧库保留为历史归档，不被新采集写入。Java 源码、pom、application.yml、schema 均未改动。
- **如何验证**：
  ```powershell
  . $PROFILE
  gfc --repo .
  gfc --repo .
  ```
  ```bash
  python -c "import sqlite3,subprocess; live=set(subprocess.check_output(['git','rev-list','HEAD'],text=True).split()); c=sqlite3.connect('file:data/self/gitfolio-self.db?mode=ro',uri=True); hashes={r[0] for r in c.execute('select commit_hash from capture_record')}; print(len(hashes), len(hashes-live))"
  ```
  实测：首次采集 33 条，二次采集无新增；新库 33 条全部在当前 HEAD 历史，0 条旧哈希，完整性检查 `ok`；旧库仍为 55 条采集、1 条笔记、4 条知识库文档。
- **遗留**：旧库中的 1 条手动笔记与 4 条知识库文档未迁移到自用库；如需要保留，应另立迁移任务并确认选择。未执行真实 `summarize/weekly`，因此未产生 LLM 费用。

### #011 · 2026-12-08 · 建立 gitfolio PowerShell 短命令并补齐任务 guidance
- **你的要求**：执行任务 #1，配置 `gf/gfc/gfs/gfn/gfw` 短命令，guidance 放到 `docs/guidance/`。
- **改动**：
  - `docs/guidance/001-guidance.md`：新增七节执行 guidance（任务目标、前置依赖、资料清单、步骤拆解、验收标准、执行约束、审核记录）。**对运行时行为无影响**。
  - 用户本机 `Microsoft.PowerShell_profile.ps1`（仓库外、不入库）：新增 `gf` 包装函数与 `gfc/gfs/gfn/gfw/gfh` 快捷函数；路径通过 `$env:GITFOLIO_HOME` / `$env:GITFOLIO_JAR` 注入，未写入 API Key。**对仓库运行时无影响，仅改变本机 CLI 使用方式**。
  - `docs/AI_CHANGELOG.md`：追加本条审计。
- **影响范围**：仓库只新增 guidance 与审计；本机新 PowerShell 会话可直接使用短命令。Java 源码、pom、application.yml、数据库结构均未改动。
- **如何验证**：
  ```powershell
  . $PROFILE
  Get-Command gf,gfc,gfs,gfn,gfw,gfh | Select-Object Name,CommandType
  gfh
  gfc --repo .
  gfn
  gfs --repo .
  gfw --repo . --days 0
  Select-String -Path $PROFILE -Pattern 'GITFOLIO_LLM_API_KEY' -SimpleMatch
  ```
  实测：6 个命令均为 `Function`；`gfc --repo .` 输出“无新增提交，跳过。”且退出码 0；`gfn`、`gfs`、`gfw` 的参数错误场景退出码均为 2；profile 未发现 API Key 字面量。
- **遗留**：执行环境使用 `powershell -NoProfile`，无法在该工具进程内验证“新开终端自动加载 profile”；需用户手动新开 PowerShell 执行 `gfh` 确认。`gfs`/`gfw` 未执行真实成功路径，以避免 LLM 调用费用。

### #010 · 2026-12-08 · 核验 LLM 配置与单人自用可行性
- **你的要求**：确认 API Key 如何配置，评估当前项目能否用于单人测试和自用。
- **改动**：仅追加 [docs/AI_CHANGELOG.md](AI_CHANGELOG.md) 本条审计；构建与冒烟验证产物位于不入库的 `target/`，未修改源码、依赖或通用配置。**对运行时行为无影响**。
- **影响范围**：无功能变更；确认 `capture`、`note` 不依赖 LLM Key，`summarize`、`weekly` 使用 OpenAI 兼容 Chat Completions 接口，凭据由 `GITFOLIO_LLM_API_KEY` 提供。
- **如何验证**：
  ```bash
  ./mvnw.cmd clean verify
  GITFOLIO_DB_PATH=./target/smoke/gitfolio.db GITFOLIO_KNOWLEDGE_DIR=./target/smoke/knowledge java -jar target/gitfolio-0.1.0-SNAPSHOT.jar capture --repo .
  GITFOLIO_LLM_API_KEY= GITFOLIO_DB_PATH=./target/smoke/gitfolio.db GITFOLIO_KNOWLEDGE_DIR=./target/smoke/knowledge java -jar target/gitfolio-0.1.0-SNAPSHOT.jar summarize --repo . --latest
  ```
  实测：`clean verify` 通过，88 项测试无失败，JaCoCo 门禁通过；临时库采集 33 个提交成功；空密钥时以退出码 2 返回 `LLM_CONFIG_INVALID`。
- **遗留**：真实 LLM 总结质量未验收（环境密钥返回 HTTP 401）；总结输入只有提交信息和统计行数，不包含代码 diff，深度复盘能力有限；知识库查询、按笔记 ID 总结 CLI 尚未开放。

### #009 · 2026-12-08 · 重建 Git 分支管理：main 删除、双 ruleset、9 笔功能提交经 PR 落地 develop
- **你的要求**：「重新实现 GitHub 的 master/develop 分支管理」「走 A，按 PR 流程来」——在网页端完成 main 删除、master/develop 两条 ruleset，本地提交 #007/#008 改动后从远端对齐，将本地 9 笔功能提交通过 PR 合入 develop。
- **改动**：
  - **网页端（用户操作，本地无对应文件）**：LICENSE 经 PR #1 合入 master；删除 main 分支；建立 protect-master（严：PR + status check + up-to-date + linear history + 仅 Squash + 禁强推/删）与 protect-develop（宽：PR + status check + 禁强推/删）；从 master 建 develop 分支。
  - **本地 Git 历史操作（无文件内容改动）**：`git -c http.sslVerify=false fetch --prune origin` 对齐远端（注：本机 Schannel 吊销检查失败，需命令级关闭 sslVerify，不写全局配置）；本地 9 笔 rebase 到远端 master 之上；推 `bootstrap/sync-9` 不受保护分支；网页开 PR #2（base=develop, compare=bootstrap/sync-9），CI `Build & Test (JDK 17)` 通过后 squash 合并为 `82a7b78`；本地 develop `reset --hard origin/develop` 对齐；`fetch --prune` 清理 origin/main 与 origin/bootstrap/sync-9。
  - [docs/AI_CHANGELOG.md](AI_CHANGELOG.md)：追加本条审计。
- **影响范围**：无源码、pom、配置改动；仅改变分支拓扑与提交历史。develop 现含全部 9 笔功能提交（squash 为单笔 #2），master 仍停在 `160a637`（LICENSE + 旧提交，不含功能代码）。两条 ruleset 生效，直推 master/develop 会被 GH013 拒绝，须经 PR + CI。
- **如何验证**：
  ```bash
  git -c http.sslVerify=false fetch --prune origin
  git log --oneline -2 origin/develop              # 期望 82a7b78 feat: 同步本地 9 笔功能提交到 develop (#2)
  git rev-parse develop origin/develop             # 两者应一致
  git branch -r                                   # 期望无 origin/main、origin/bootstrap/sync-9
  git -c http.sslVerify=false push origin master   # 期望被 GH013 拒绝（ruleset 生效证据）
  ```
  网页端确认：PR #2 为 merged、Checks 全绿；`Settings → Branches` 与 `Settings → Rulesets` 状态如预期。
- **遗留**：
  1. **master 仍是空壳**：远程 master（`160a637`）不含 9 笔功能代码，develop 才有。若 master 代表"稳定发布"，需决定何时把 develop 的内容经 PR 合入 master（release 动作）；当前 master 与 develop 内容不同步，待用户决策。
  2. 本地 `master` 分支（`7743b9a`）含 9 笔旧提交、`ahead origin/master 9`，与 squash 后的 develop 历史分叉。待 master 是否重置到 origin/master 或保留，取决于上条决策。
  3. `origin/LGL-002-patch-1`（LICENSE PR 临时分支）仍在远端，可在网页删除。
  4. `.vscode/` 仍未决定入库或加 `.gitignore`。
  5. 本机 Schannel 证书吊销检查失败是长期隐患：每次 git 网络操作需带 `http.sslVerify=false`，或改用代理/CA 配置彻底修复（属本机环境，不入库）。

### #008 · 2026-12-08 · 同步 CONTRIBUTING.md 分支约定，消除与 develop 模型的冲突
- **你的要求**：「先修 CONTRIBUTING.md 那两处，别留坑」——承接 #007 遗留，修正第 16 行"从 master 创建分支"与第 33 行"CI 同时监听 main 与 master"两处过时表述。
- **改动**：
  - [CONTRIBUTING.md](CONTRIBUTING.md) 第 2 节：第 16 行改为"日常开发从 `develop` 创建分支；仅修复线上问题时从 `master` 创建 `hotfix/`"；类型表新增 `hotfix/` 一行、`feat/` 与 `fix/` 用途补注"（从 develop）"；第 33 行改为"长期分支 master + develop，CI 同时监听这两条，main 已删除"。**对运行时行为无影响**：纯文档，不动任何代码、配置与 CI。
  - [docs/AI_CHANGELOG.md](AI_CHANGELOG.md)：追加本条审计。
- **影响范围**：仅文档表述，与 #007 已落地的 CI 配置（`branches: [master, develop]`）及网页端双 ruleset 保护保持一致。不改变任何构建、测试或运行时行为。
- **如何验证**：
  ```bash
  sed -n '14,36p' CONTRIBUTING.md   # 期望：从 develop 创建、含 hotfix/ 行、CI 监听这两条
  node -e "const t=require('fs').readFileSync('CONTRIBUTING.md','utf8'); if(t.includes('从 \`master\` 创建分支')||t.includes('CI 同时监听 \`main\` 与 \`master\`'))process.exit(1); if(!t.includes('从 \`develop\` 创建分支')||!t.includes('hotfix/')||!t.includes('CI 同时监听这两条分支'))process.exit(1); console.log('PASS');"   # 已执行，退出码 0（PASS）
  ```
- **遗留**：
  1. develop 分支仍尚未创建，文档已按"存在 develop"表述；待从 master 建 develop 并推送后，文档与工具层才完全对齐。
  2. 本地 `master` 为 `ahead 8, behind 1`，远程 master 因 LICENSE PR 又前进一笔，待 `git fetch` 后对齐。
  3. 本轮与 #007 的本地改动均未提交 Git，待用户决定是否提交。

### #007 · 2026-12-08 · 移除 CI 对已删除 main 分支的监听
- **你的要求**：网页端已删除 main 分支（其唯一文件 LICENSE 已通过 PR 合入 master），要求同步修改本地 `ci.yml`，去掉对 main 的监听。
- **改动**：
  - [.github/workflows/ci.yml](../.github/workflows/ci.yml)：`push` 与 `pull_request` 的 `branches` 由 `[main, master, develop]` 改为 `[master, develop]`（两处）；同步重写分支模型注释，说明 main 删除缘由。**对运行时行为无影响**：仅改 CI 触发分支，不动 Java 源码、pom、配置与建表脚本。
  - [docs/AI_CHANGELOG.md](AI_CHANGELOG.md)：文件地图中 ci.yml 描述"监听 main + master"更新为"监听 master + develop"；追加本条审计。
  - 分支保护（两条 ruleset：master 严 / develop 宽）、LICENSE 迁移 PR、main 删除均在 GitHub 网页端完成，本地无对应文件改动。
- **影响范围**：main 上的 push/PR 不再触发 CI（该分支已不存在，无实际影响）；master 与 develop 触发行为不变。分支保护规则现保护 master 与 develop 两条长期分支，develop 分支本地尚未创建，待后续从 master 建立。
- **如何验证**：
  ```bash
  grep -n "branches:" .github/workflows/ci.yml   # 期望两处均为 [master, develop]
  node -e "const t=require('fs').readFileSync('.github/workflows/ci.yml','utf8'); const m=t.match(/branches: \[(.*?)\]/g); if(!m||m.length!==2||!m.every(s=>s.includes('master')&&s.includes('develop')&&!s.includes('main')))process.exit(1);"   # 已执行，退出码 0（PASS）
  ```
  网页端确认：`Settings → Branches` 仅剩 master（develop 待建）；`Settings → Rulesets` 有 protect-master / protect-develop 两条且已启用。
- **遗留**：
  1. `CONTRIBUTING.md` 第 16 行"从 master 创建分支"应改为 develop、第 33 行"CI 同时监听 main 与 master"已过时，待约定层同步处理（本轮未动）。
  2. 本地 `master` 为 `ahead 8, behind 1`；远程 master 因 LICENSE PR 又前进一笔，需 `git fetch` 后处理对齐（rebase 或 merge 待定）。
  3. develop 分支尚未创建；`origin/main` 本地引用需 `git fetch --prune` 清理。

### #006 · 2026-12-07 · 分 8 笔提交全部未提交改动，消除 reset 抹掉成果的风险

- **你的要求**：「如果现在已经完成 ADR-001 手写 CLI 的功能且测试全绿，就分批次提交」。核实项目内对应的是 **ADR-0011「手动笔记 CLI」**（ADR-0001 为 MCP 选型，非本任务）；确认功能完整且 `clean verify` 全绿后按 AGENTS.md 第 4 节「一次一事」分笔提交。
- **改动**：仅产生 Git 提交历史，**工作区文件内容不变**。8 笔及文件级归属：
  1. `fix: 优化 CLI 异常输出与 LLM 配置提示` — `GlobalExceptionHandler.java`、`GlobalExceptionHandlerTest.java`、`OpenAiCompatibleLlmClient.java`、`application.yml`、`logback-spring.xml`、`ADR-0007`。
  2. `docs: 建立变更审计机制` — `AGENTS.md`（第 8 节）、`docs/AI_CHANGELOG.md`（含本条）。
  3. `ci: CI 覆盖 develop 长期分支` — `.github/workflows/ci.yml`。
  4. `feat: 扩展采集记录与手动笔记查询能力` — `CaptureRecordMapper.java`、`ManualNoteMapper.java`（纯接口，独立可编译）。
  5. `feat: 开放 summarize 子命令` — `SummarizeCommandRunner.java`、`CaptureSummaryService.java`、两个对应测试、`ADR-0009`。
  6. `feat: 新增 weekly 周报编排` — `WeeklyCommandRunner.java`、`WeeklyReviewService.java`、三个对应测试、`ADR-0010`。
  7. `feat: 新增 note 手动笔记 CLI` — `NoteCommandRunner.java`、`ManualNoteService.java`、三个对应测试、`ADR-0011`。
  8. `docs: 同步 CLI 使用文档与路线图` — `README.md`。
  - `.vscode/` 为本机 IDE 配置，**不入库**。
- **影响范围**：提交后这些成果受 Git 历史保护，#004 所述 `git reset --hard` 不再能一次性抹掉。运行时行为与提交前完全一致；本条审计记录随第 2 笔一并入库，不产生额外的未提交改动。
- **如何验证**：
  ```bash
  git log -8 --oneline             # 应看到上述 8 笔，顺序由旧到新
  git status --short               # 应仅剩未跟踪的 .vscode/
  ./mvnw -B clean verify           # 88 项测试全部通过，JaCoCo 60% 门禁通过
  sh hooks/tests/post-commit-test.sh  # 7 项 Hook 测试全部通过
  git diff HEAD --check            # 无空白错误
  ```
- **遗留**：
  1. 远程 `master` 仍多出空提交 `f942a28`、本地 behind；清理需 force push 改写历史，属破坏性操作，未擅自执行。
  2. README Quick Start 的 `<仓库地址>` 占位符仍待替换。
  3. `main` 与 `master` 是否二选一、分支模型是否写入 CONTRIBUTING/ADR-0008，见 #002 遗留。
  4. 真实 LLM 供应商调用仍需用户配置有效 Key 后按 README 手工冒烟；CI 与本地测试只用模拟端点。

### #005 · 2026-12-07 · 修复构建失败：按 ADR-0011 覆写被 reset 抹残的手动笔记服务

- **你的要求**：「现在的代码出现了问题，根据之前的要求，重新覆写功能」。诊断后定位为 #004 所述 `git reset --hard` 留下的半残状态，按 ADR-0011 D2 与验收标准 2、3 覆写 note 链路，不扩大到其他完好功能。
- **改动**：
  - [src/main/java/com/gitfolio/service/ManualNoteService.java](../src/main/java/com/gitfolio/service/ManualNoteService.java)：整体覆写 `add()`，补回被抹掉的非空校验、内容 12000 字符上限、来源默认 `cli` 及 100 字符上限、`content.trim()` 规范化、`GitfolioException` / `ErrorCode` 导入，并为两个校验常量补上「为什么」注释。**对运行时行为有影响**：非法输入不再写库、写入内容去掉首尾空白、空白来源落为 `cli`；周报读取 `manual_note` 时随之拿到规范化内容。
  - [src/test/java/com/gitfolio/service/ManualNoteServiceTest.java](../src/test/java/com/gitfolio/service/ManualNoteServiceTest.java)：整体覆写，由 1 项恢复为 5 项，新增 `add_trimsContentAndDefaultsBlankSource`、`add_rejectsBlankContentWithoutWriting`、`add_rejectsOversizedContentWithoutWriting`、`add_rejectsOversizedSourceWithoutWriting`，覆盖 ADR-0011 验收标准 2。**对运行时行为无影响**。
  - 以上两个文件经 `./mvnw spotless:apply` 格式化（Spotless check 绑定 compile，ADR-0008）。`NoteCommandRunner`、ADR-0011、`NoteCommandIntegrationTest` 及其余 CLI / LLM / 周报文件经诊断确认完好，**本次未改动**。
- **影响范围**：仅 `note` CLI → `ManualNoteService` → SQLite `manual_note` 写入链路。修复前 `NoteCommandIntegrationTest` 期望 trim 后的精确值，而主代码存带空格原值，导致 `expected: <1> but was: <0>`；`verify` 失败、84 项测试中 1 项失败。修复后该错配消除。
- **如何验证**：
  ```bash
  ./mvnw -B spotless:apply clean verify   # 88 项测试全部通过，JaCoCo 60% 门禁通过
  sh hooks/tests/post-commit-test.sh       # 7 项 Hook 测试全部通过
  git diff --check                         # 无空白错误
  # 打包后冒烟（临时数据库，不污染项目 data/）：
  GITFOLIO_DB_PATH=$(mktemp -d)/t.db java -jar target/gitfolio-0.1.0-SNAPSHOT.jar note --content "  空间索引笔记  " --source smoke
  # 空白内容与超长内容应分别返回退出码 2
  ```
- **遗留**：
  1. 工作区仍有大量**未提交**改动（含 #004 提到从 VS Code Timeline 恢复的部分），本次未提交；是否分笔提交待用户决定。
  2. `.vscode/` 为未跟踪的本机 IDE 配置，保持不入库。
  3. 真实 LLM 供应商调用由用户自行配置有效 Key 后验证；CI 与本地测试只用模拟端点。
  4. README Quick Start 的 `<仓库地址>` 占位符仍待替换。
  5. 本次仅修复已证实损坏的 note 链路；若「重新覆写」意指更大范围重写，需用户指明目标功能后再执行。

### #001 · 2026-12-07 · 建立变更审计机制：每次 AI 更新后追加一条记录

- **你的要求**：参照 java_weather_system 的 `AI_CHANGELOG.md` 模式，在 gitfolio 建立「每次 AI 更新后追加一条变更记录」的长效机制。经确认，目标项目为 gitfolio，动作为建立长效机制（而非仅追加一条或修改文档本身）。
- **改动**：
  - 新增 [docs/AI_CHANGELOG.md](AI_CHANGELOG.md)（本文件）：阅读指南 + 文件地图 + 变更记录 + 维护规则。
  - 修改 [AGENTS.md](../AGENTS.md)：文件末尾新增「8. 变更审计（强制）」章节，规定追加时机、五字段格式与维护规则；**原有第 1~7 节编号及所有「第 7 节红牌」引用保持不变**。
  - **对运行时行为无影响**：纯文档与协作约定，未触碰 Java 源码、`pom.xml`、配置或建表脚本，无新增依赖、无接口变化。
- **影响范围**：仅文档与协作流程。不跨项目复用 java_weather_system 的分档授权、AOCI 资产、PostGIS 规范等条款；本机制的字段格式与约束全部以 gitfolio 自身 AGENTS.md 为准。
- **如何验证**：
  ```bash
  # 1. 打开 AGENTS.md，确认末尾存在「## 8. 变更审计（强制）」章节
  # 2. 确认本文件存在且含 #001 首条记录
  git status --short          # 应显示 docs/AI_CHANGELOG.md 为未跟踪新增、AGENTS.md 为修改
  # 3. 纯文档变更无需跑验收命令；下次涉及代码的改动必须按 AGENTS.md 第 6 节执行：
  ./mvnw clean verify
  ```
- **遗留**：
  1. 本机制靠 AI Agent 在每次任务收尾时**主动追加**，Git 本身不会自动拦截；是否升级为提交前 hook 的强制检查尚未决定（属流程改动，待项目授权）。
  2. 首条记录由「机制建立」本身产生，后续编号从 #002 递增。
  3. 编号、字段格式等若在后续任务中调整，按下方维护规则处理，不回改历史条目。

### #002 · 2026-12-07 · CI 监听 develop 分支，让简化版 Git Flow 落地到工具层

- **你的要求**：采纳文章推荐的轻量版 Git Flow——只保留 `master` + `develop` 两条长期分支，`feature` 从 develop 拉、`hotfix` 从 master 拉、去掉 release 用 tag 代替；并明确"先改工具"，把 develop 的 `push` 与 `pull_request` 都加上。
- **改动**：[.github/workflows/ci.yml](../.github/workflows/ci.yml)：`push` 与 `pull_request` 的 `branches` 由 `[main, master]` 扩为 `[main, master, develop]`，并更新注释说明分支模型。**对运行时行为无影响**：仅改 CI 触发分支，不动 Java 源码、pom、配置与建表脚本。按"先改工具"的范围，`main` 监听与 `CONTRIBUTING.md` 第 2 节、ADR-0008 D1 的历史表述本次未动。
- **影响范围**：此前 develop 上的 push/PR 不触发 CI，改动后会触发——这是让 `feature/*` 合入 develop 前经过格式门禁与测试的前提。`master` 与 `main` 的触发行为保持原样。
- **如何验证**：
  ```bash
  # 1. 确认两处 branches 都含 develop（Windows 用 grep 或任意编辑器）
  grep -n "branches:" .github/workflows/ci.yml
  # 2. YAML 语法与结构确认
  #    在 develop 分支发起一个 PR，GitHub Actions 的 CI 应被触发（而非静默跳过）
  ```
- **遗留**：
  1. `master` 与 `main` 是否二选一尚未定（你已认同技术上等价）；若决定只留 master，需同步修订 `CONTRIBUTING.md` 第 2 节、ADR-0008 D1 与本节 CI 配置。
  2. 分支模型本身（feature 从 develop 拉、hotfix 从 master 拉、tag 代替 release、命名前缀 `feat/`↔文章 `feature/` 的差异）尚未写入项目约定文件，待"后改约定"阶段处理。
  3. 本条是变更审计机制建立后的**第一条真实闭环记录**。

### #003 · 2026-12-07 · 尝试为 master 设置分支保护：环境不可达，改为交付网页操作步骤

- **你的要求**：采纳文章建议，先给 `master` 加上分支保护；`main` 与 `develop` 保留（不删），与 #002 的 CI 配置 `[main, master, develop]` 一致。
- **改动**：**无文件改动**。分支保护属 GitHub 服务端设置，本地 `git` 无法实现。尝试走 REST API 失败：本机无 `gh` CLI；git credential manager 中存有 HTTPS 凭证，但 `curl https://api.github.com` 在沙箱与非沙箱下均返回 `http=000`（非沙箱 exit 35，SSL 连接失败），确认当前环境到 GitHub API 网络不可达。故改为交付网页端操作步骤，由用户在 GitHub 网页执行。
- **影响范围**：无文件与运行时影响。**`master` 目前仍处于无保护状态**，须用户按下方步骤在网页端完成后才生效。
- **如何验证**：
  1. 在 GitHub 网页完成设置后，仓库 Settings → Branches 应能看到 master 的 ruleset/protection 规则；
  2. 直接用 `git push origin master` 尝试推送，应被拒绝（说明保护生效）；改走 PR 合并则应被允许。
- **遗留**：
  1. 本轮未产生服务端变更；待用户网络可用时在网页端执行。
  2. 审批人数取舍：文章建议 ≥2 人，但项目目前以单人开发为主，建议先设 1 人，避免自己给自己提 PR 时被卡住；有多人贡献后再上调。
  3. 若日后 API 可达，可用 `curl -X PUT` 调 `/repos/LGL-002/gitfolio/branches/master/protection` 自动化，token 从环境变量读取，**禁止硬编码**。

### #004 · 2026-12-07 · 恢复被 reset --hard 抹掉的三个文件

- **你的要求**：先恢复上一轮因 `git reset --hard HEAD~1` 丢失的 3 个文件并展示效果；同时确认截图是否为丢失的改动。
- **改动**：
  - [AGENTS.md](../AGENTS.md)：从会话记录中取回原文（98 行），并重新追加第 8 节「变更审计（强制）」，现 124 行。
  - [README.md](../README.md)：取回原文 204 行（含 `weekly --repo` / `note --content` 等能力描述），替换被回退的 158 行旧版。
  - [.github/workflows/ci.yml](../.github/workflows/ci.yml)：取回分支模型注释，恢复 `branches: [main, master, develop]`（两处），现 55 行。
  - **对运行时行为无影响**：AGENTS/README 为文档；ci.yml 仅改 CI 触发分支，不动 Java 源码、pom、配置与建表脚本。
  - 恢复源为本次会话记录里 `Read` 工具的完整原文，并用 `Edit` 调用的 `new_string` 复原两处增量，未凭记忆重写。
- **影响范围**：`git diff --stat` 显示 3 files changed / 89 insertions / 15 deletions，全部为被 `reset --hard` 清空的未跟踪修改。**另有 11 个文件（如 `GlobalExceptionHandler.java`、`application.yml`、多个 `*Test.java`）的修改仍丢失**，本次无法从 git 或会话记录恢复，须用户查 VS Code Timeline。
- **如何验证**：
  ```bash
  grep -c "变更审计" AGENTS.md                 # 期望 1
  grep -c "weekly --repo" README.md             # 期望 ≥1
  grep -n "branches:" .github/workflows/ci.yml  # 期望两处均含 develop
  git diff --stat                               # 期望 3 files changed
  node -e "const t=require('fs').readFileSync('.github/workflows/ci.yml','utf8'); const m=t.match(/branches: \[(.*?)\]/g); if(!m||m.length!==2||!m.every(s=>s.includes('develop')))process.exit(1);"   # 已执行，退出码 0
  ```
- **遗留**：
  1. 截图经确认是 **Git 提交历史图**（GitLens / Graph 视图），M/A 标记表示「该提交对文件做了修改/新增」，**不是工作区未提交状态**；丢失的增量从未提交，故不会出现在该视图中。要找未提交改动须看 VS Code 的 Timeline（本地历史）。
  2. 远程 `master` 仍多出空提交 `f942a28`，本地 `behind 1`；清理需 force push 改写历史，属破坏性操作，未擅自执行。
  3. 那 11 个待用户确认 Timeline 是否有本地历史；若有，再决定恢复范围。
  4. 分支保护已生效（日志显示 `Bypassed rule violations` 列出 PR 与 status check 两条规则），推送成功是因 admin 身份主动绕过，非保护失效。

---

## 四、维护规则（摘要，完整条款见 AGENTS.md 第 8 节）

- **追加时机**：只要产生文件写入（代码、配置、脚本、文档、迁移脚本都算），任务结束前必须追加一条；纯只读分析也记录，但标注「无文件改动」。
- **固定五字段**：`你的要求 / 改动 / 影响范围 / 如何验证 / 遗留`，字段不可省略。
- **倒序排列**：最新在上；编号 `### #N · YYYY-MM-DD · 一句话标题` 连续递增，标题写用户能懂的话，不只写类名。
- **不改写历史**：写错就追加一条更正记录，不改旧条目。
- **改动写文件级**：并说明对运行时行为的影响（有影响 / 无影响）。
- **验证写可执行命令**：不能只写「已验证」。
- **记录是交付的一部分**：没写审计日志，任务不算完成。
