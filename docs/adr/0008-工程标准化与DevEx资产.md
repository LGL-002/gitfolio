# ADR-0008: 工程标准化与 DevEx 资产（Wrapper / 格式化 / CI / 分支策略）

- 状态：已采纳（用户 2026-12-02 对 D1~D5 全部采纳推荐）
- 日期：2026-12-02

## 背景

项目已有可运行代码与 AGENTS.md，但接手成本过高：

1. `.mvn/maven.config` 写死 `-Dmaven.repo.local=E:/develop/.maven/repo`，AGENTS.md 第 1/2/6 节又把它写成项目约定。任何人 clone 后在无 E: 盘的机器或 Linux CI 上执行构建，本地仓库会被指向一个不存在的绝对路径——直接违反第 7 节红牌「🚩 硬编码密钥或绝对路径」。
2. 无 Maven Wrapper，新开发者必须先自行安装 Maven，且版本不受控。
3. 无代码格式门禁、无 CI、无 PR/Issue 模板、无 README/CONTRIBUTING，开源协作无入口。
4. 当前默认分支是 `master`，而常规 CI 约定监听 `main`；直接写 `main` 会导致 CI 永不触发。
5. 存量 Java 源码是 4 空格缩进、非 Google Java Format 风格，若直接把 `spotless:check` 绑到 `compile`，首次构建必然全红。

## 决策

### D2 环境隔离（本批落地）

- **删除 `.mvn/maven.config`**。注意：该文件内容按空白切分后直接作为 Maven CLI 参数，不支持 `#` 注释，因此不能"清空成注释文件"，只能删除或留空文件；选择删除。
- 本地仓库路径交由**不入库**的 `~/.m2/settings.xml` 或 `MAVEN_ARGS` 决定。本机现有 `E:\develop\Java\maven\apache-maven-3.10.2\conf\settings.xml` 已配 `<localRepository>`，无需改动、也不进仓库。
- 引入 **Maven Wrapper**：`org.apache.maven.plugins:maven-wrapper-plugin:3.3.4` 生成，`-Dtype=only-script`（不提交二进制 `maven-wrapper.jar`，出库更干净、无供应链二进制），`-Dmaven=3.10.2` 与本机一致。
- `.mvn/wrapper/maven-wrapper.properties` 的 `distributionUrl` 使用 **Maven Central 官方地址** `https://repo.maven.apache.org/maven2/...`，而非生成时被本机 mirror 写入的 `maven.aliyun.com`：境外 GitHub-hosted runner 拉阿里云不可控，本机镜像属于环境而非项目约定。
- 新增 **`.mvn/jvm.config`**，预置 6 个 `--add-exports`（`jdk.compiler/com.sun.tools.javac.{api,code,file,parser,tree,util}`）。原因：google-java-format 依赖 `jdk.compiler` 内部 API，JDK 16+ 的 JEP 396 默认强封装会让 Spotless 在 JDK 17 上抛 `IllegalAccessError`。放入 `.mvn/jvm.config` 可随仓库走，对 `./mvnw`、IDE、CI 同时生效，不要求贡献者配 `MAVEN_OPTS`。该文件**不能写注释**（Maven 会把它当 JVM 参数传给 `java` 导致启动失败），故只保留 6 行裸参数。
- 新增 **`.gitattributes`**：`mvnw` 锁 LF、`mvnw.cmd` 锁 CRLF，其余文本锁 LF。本机 `core.autocrlf=true` 且索引已是 LF，故不会引发大范围换行改动；但 CI 在 Linux 上执行 `./mvnw` 时 CRLF 会造成 `bad interpreter`。

### D3 格式化门禁（第 ③ 批落地，配置先行）

- 插件 `com.diffplug.spotless:spotless-maven-plugin:3.10.4` + 显式 `googleJavaFormat` 版本 **`1.28.0`**，两者都钉死。
- **不用 spotless 3.11.0**：该版本把默认 GJF 从 1.36.1 抬到 2.0.0，官方明确 "reformats more existing code than a typical release" 且默认开启非空白 cleanup（删多余分号、空注解括号、单参数 lambda 括号），会大幅改写存量代码；显式钉版本才能保证本地/CI/未来结果可复现。
- **GJF 版本上限由 JDK 决定（2026-12-02 修订，原拍板 1.36.1 作废）**：1.36.1 在 JDK 17 上被 Spotless 的 `GoogleJavaFormatStep.JVM_SUPPORT` 门禁直接拒绝执行，报错 `You are running Spotless on JVM 17, which limits you to google-java-format 1.28.0`；源码常量为 `.add(17, "1.28.0") // last version compatible with JDK 17` 与 `.add(21, VERSION_GJF)`，且 1.30.0 起引用 JDK 21+ 才有的 `JCAnyPattern`。因 AGENTS.md 第 1 节锁定 **Java 17**，改用官方标注的 JDK 17 最后兼容版 **1.28.0**（用户拍板方案 A）：不升 JDK、不换 checkstyle、不靠命令行 `-D` 覆盖（CI 与新贡献者的默认配置会必挂）。实测 1.28.0 在 JDK 17 上 `spotless:check` 正常报出 26 个文件格式违规，无 `jvm-version` 阻断、无 `IllegalAccessError`。
- `spotless:check` 绑定 `compile` 阶段，不合规即构建失败；范围 `src/main/java` 与 `src/test/java`。因绑定在 `compile`，CI 的 `./mvnw -B clean test` 自动包含格式检查，无需额外步骤。
- **不使用 `ratchetFrom`**：CI 默认 shallow checkout 没有 `origin/main` 引用，ratchet 会报错；代码库规模小，一次性全量格式化即可。
- **上线顺序（强制）**：先加插件配置但暂不启用 `check` → 执行 `./mvnw spotless:apply` 全量格式化 → 单独一笔 `style:` 提交 → 再启用 `check`。否则门禁上线当天本地与 CI 同时全红。
- Spotless 是**构建插件**，不属于第 5 节 dependencies 白名单；比照 ADR-0005（JaCoCo），以本 ADR 记录理由后再改 pom，满足「未经 ADR 新增依赖/插件」红牌条款。

### D1 分支策略（第 ④ 批落地）

- CI 在 `push` 与 `pull_request` 上**同时监听 `main` 与 `master`**。
- **不重命名默认分支**：当前仓库默认分支为 `master`，改名会影响已配置的 `core.hooksPath` 与本地 hook 链路，收益不抵风险。将来切到 `main` 时 CI 无需改动。

### CI 与协作模板（第 ④ 批落地）

- `.github/workflows/ci.yml`：`actions/checkout@v4` → `actions/setup-java@v4`（`distribution: temurin`、`java-version: '17'`、`cache: maven`）→ `chmod +x ./mvnw`（Windows 提交常丢可执行位）→ `./mvnw -B clean test`。
- 除 Actions 原生失败标记外，追加 `if: failure()` 步骤输出 `::error::` 注解（明确提示格式问题请本地跑 `./mvnw spotless:apply`），并用 `actions/upload-artifact@v4` 上传 `target/surefire-reports/`。
- `.github/pull_request_template.md`、`.github/ISSUE_TEMPLATE/bug_report.md`、`feature_request.md`。

### D4 Quick Start（第 ② 批落地）

- 三步：clone → `./mvnw clean package` → `java -jar target/gitfolio-0.1.0-SNAPSHOT.jar capture --repo .`。
- **不新增 `demo` 子命令**：现有 `capture` 已可演示采集链路，新增子命令会扩大本轮范围。
- README 的 Mermaid 图（JGit 采集 → LLM 总结 → 存入 SQLite/Markdown）中，**LLM 总结节点标注「规划中/尚未实现」**：项目当前只有采集与持久化，不把未实现能力写成既有功能。

### D5 规范同步（本批落地）

同步修订 AGENTS.md 第 1/2/3/5/6 节，使项目约定与实际工程一致；关闭 ADR-0007 遗留的两处「待项目确认」。

## 取舍

| 决策 | 代价 | 收益 |
| --- | --- | --- |
| 删除 `maven.config` | 本机首次构建按 settings.xml 的仓库重新拉依赖（实测该仓库仅 18 个 jar，旧仓库 155 个） | 消除第 7 节红牌的绝对路径；CI/新开发者零配置 |
| Wrapper 用 `only-script` | 首次运行需联网下载 Maven 3.10.2 发行包 | 不提交二进制 jar，供应链更干净 |
| `distributionUrl` 用官方地址 | 国内首次下载比阿里云镜像慢 | 境外 CI 可达、不绑定本机 mirror |
| spotless 3.10.4 + GJF 1.28.0 | 非最新 GJF（1.30.0+ 需 JDK 21） | 满足 AGENTS.md 第 1 节 Java 17 硬约束且可复现；避开 2.0.0 对存量代码的大面积改写 |
| `check` 绑 `compile` | 每次编译多一次格式扫描 | 用户指定；CI 的 `clean test` 天然覆盖 |
| CI 监听 main + master | 配置略冗余 | 不改动默认分支，兼容未来切换 |

## 验收标准（引用项目条款）

1. **AGENTS.md 第 7 节**：仓库内不得出现硬编码绝对路径 —— `grep -rn "E:/develop\|E:\\\\develop" .mvn/ AGENTS.md` 无命中。
2. **AGENTS.md 第 3 节**：单元测试覆盖率不低于 60% —— `./mvnw clean verify` 中 JaCoCo `check` 通过（第 ③ 批后仍须通过）。
3. **AGENTS.md 第 4 节**：Conventional Commits、每次提交只做一件事 —— 本批按 `chore` / `docs` / `style` / `ci` 分笔提交。
4. **AGENTS.md 第 5 节**：新增依赖/插件先写 ADR —— 本 ADR 先于 pom 改动存在。
5. **第 ① 批专项**：`./mvnw -v` 输出 Apache Maven 3.10.2；`git check-attr eol -- mvnw mvnw.cmd` 分别返回 `lf` / `crlf`。

## 验证命令

```bash
./mvnw -v                              # 期望 Apache Maven 3.10.2
./mvnw clean test                      # 第 ① 批：13 测试通过、构建成功
git check-attr eol -- mvnw mvnw.cmd    # lf / crlf
git ls-files --eol mvnw mvnw.cmd       # i/lf w/lf、i/lf w/crlf
grep -rn "E:/develop\|E:\\develop" .mvn/ AGENTS.md  # 无命中
./mvnw spotless:check                  # 第 ② 批：JDK 17 下应报格式违规，而非 jvm-version 阻断
```

## 修订记录

- **2026-12-02（D3 版本修正）**：GJF 版本由 `1.36.1` 修订为 `1.28.0`。初版规划只核查了「GJF 2.0.0 会大面积改写存量代码」与 `--add-exports`，**未核查 GJF 版本与 JDK 17 的兼容性**，导致第二步 `spotless:check` 被 Spotless 的 JVM 版本门禁阻断（红牌：违反 AGENTS.md 第 1 节 Java 17）。用户拍板选 **方案 A（降版本、保 Java 17）**，不改 JDK、不换工具。证据：首次 `spotless:check` 的 `jvm-version` 报错、Spotless 源码 `GoogleJavaFormatStep.JVM_SUPPORT` 常量（`.add(17, "1.28.0")` / `.add(21, VERSION_GJF)`）、`-Dgoogle-java-format.version=1.28.0` 覆盖实测通过（26 文件格式违规、无 `IllegalAccessError`）。pom 的 `google-java-format.version` 与本 ADR 的 D3、取舍表已同步。
