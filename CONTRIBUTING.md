# 参与贡献 gitfolio

感谢你愿意参与 gitfolio。开始任何修改前，请完整阅读 [AGENTS.md](AGENTS.md)——它是本项目的**开源协作公约**，对所有人类贡献者与 AI Agent 同样生效。

## 1. 开发环境

- **JDK 17+**
- Git
- 无需预装 Maven：统一使用仓库内 Maven Wrapper（`./mvnw`，Windows 使用 `mvnw.cmd`）
- 使用 Lombok 的 IDE 需要开启注解处理

首次构建较慢时，可在本机 `~/.m2/settings.xml` 中配置 Maven 镜像加速；镜像属于本机环境，不得写入仓库。

## 2. 分支命名

日常开发从 `develop` 创建分支；仅修复线上问题时，从 `master` 创建 `hotfix/`。分支名使用小写字母、数字与连字符：

| 类型 | 用途 | 示例 |
| --- | --- | --- |
| `feat/` | 新功能（从 develop） | `feat/incremental-capture` |
| `fix/` | 缺陷修复（从 develop） | `fix/hook-jar-matching` |
| `docs/` | 文档 | `docs/quick-start` |
| `refactor/` | 重构 | `refactor/capture-service` |
| `test/` | 测试 | `test/capture-edge-cases` |
| `hotfix/` | 线上紧急修复（从 master） | `hotfix/llm-timeout` |
| `chore/` | 构建与工具链 | `chore/update-wrapper` |
| `ci/` | 持续集成 | `ci/add-coverage-gate` |
| `style/` | 纯格式化 | `style/format-baseline` |

```bash
git switch -c feat/incremental-capture
```

长期分支为 `master`（稳定/发布）与 `develop`（日常集成），默认分支为 `master`。CI 同时监听这两条分支；`main` 是建库时的初始分支，已随 LICENSE 迁入 master 后删除。

## 3. Conventional Commits（强制）

提交信息与 PR 标题统一使用：

```text
<type>(<scope>): <subject>
```

可用 `type`：`feat`、`fix`、`refactor`、`docs`、`test`、`chore`、`style`、`ci`。`scope` 可省略，应使用简短、明确的模块名。

示例：

```text
feat(capture): 支持按分支增量采集
fix(hook): 修正可执行 jar 的匹配规则
docs: 补充 Quick Start 国内镜像说明
```

规则：

- **每次提交只做一件事**，不要混合功能、重构与格式化。
- 例外：引入 Spotless 时的全量格式化基线 `style: 统一代码格式` 不受“一次一事”限制，但必须单独提交。
- 提交前必须完成下方本地验证，禁止跳过测试直接提交。

## 4. 本地开发验证（提交前必须）

统一使用 Maven Wrapper，不使用裸 `mvn`：

```bash
./mvnw clean verify     # 完整验收：Spotless 格式门禁 + 单元/集成测试 + JaCoCo 60% 覆盖率门禁（CI 执行此命令）
sh hooks/tests/post-commit-test.sh        # 修改 Hook 时必须：Hook 自动化测试
bash hooks/tests/cli-e2e-test.sh          # capture/summarize 真实 CLI 去重 E2E
bash hooks/tests/llm-failure-e2e-test.sh  # LLM 故障矩阵 E2E：退出码/脱敏/不写库
```

两条 E2E 需先构建 jar（`clean verify` 会产出），用本地 mock LLM、不访问外网。`clean test` 可用于快速迭代，但覆盖率门禁只在 `verify` 触发；提交前以 `clean verify` 为准。CI 在 `master` / `develop` 的 push 与 PR 上运行 `clean verify` + 三个脚本，并归档 JaCoCo 与 Surefire 报告。

说明：

- Spotless `check` 已绑定 `compile`，因此 `clean test` 会自动检查 Google Java Format 规范。
- `clean verify` 额外执行 JaCoCo 覆盖率门禁，覆盖率不得低于 60%。
- 需要格式化时执行：

  ```bash
  ./mvnw spotless:apply
  ```

  格式化基线使用单独的 `style:` 提交；此后新增代码仍按“一次一事”拆分。

## 5. 新增依赖或构建插件

必须先写 [ADR](docs/adr/)，再修改 `pom.xml`：

1. 在 `docs/adr/` 新增决策记录，说明背景、备选方案、取舍与版本。
2. 修改 `pom.xml`，版本号集中在 `properties` 管理并显式钉死。
3. 如属于运行依赖，同步更新 `AGENTS.md` 第 5 节白名单。
4. 运行本地验证，并将 ADR 与 pom 改动拆成独立提交。

禁止绕过 ADR 引入依赖；禁止引入前端框架或桌面 GUI；Spring AI MCP Server Starter 暂缓引入。

## 6. 编码与测试约定

- 业务逻辑只放在 `service` 层；`controller` / Command 层仅接收参数与组装响应。
- SQL 必须使用 MyBatis `#{}` 参数化，禁止 `${}` 拼接用户输入。
- SQLite 写操作必须加 `@Transactional`。
- MyBatis-Plus 分页必须显式指定 `DbType.SQLITE`。
- 异常统一走全局异常出口，禁止 catch 后吞掉。
- 核心 Service 必须有单元测试，集成测试应覆盖真实 SQLite 初始化与 Mapper 查询。
- 禁止硬编码 API Key、凭证、数据库路径或任何绝对路径；环境差异由本地配置与环境变量吸收。

## 7. Pull Request 检查清单

提交 PR 前逐项确认：

- [ ] 已完整阅读 `AGENTS.md`
- [ ] 分支命名符合第 2 节
- [ ] 提交信息与 PR 标题遵循 Conventional Commits
- [ ] `./mvnw clean verify` 通过，覆盖率不低于 60%
- [ ] `sh hooks/tests/post-commit-test.sh` 通过
- [ ] `bash hooks/tests/cli-e2e-test.sh` 与 `bash hooks/tests/llm-failure-e2e-test.sh` 通过
- [ ] 新增依赖或插件已有 ADR，白名单已同步
- [ ] 未引入密钥、绝对路径或本地运行产物
- [ ] 相关文档（README、配置说明、ADR）已同步

## 8. 行为准则

保持尊重与建设性：对事不对人，说明问题同时给出可执行的改进建议。审查代码时以项目公约与验证结果为依据，不针对个人。
