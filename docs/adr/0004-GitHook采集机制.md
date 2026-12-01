# ADR-0004: Git Hook 采集机制（复用模板，不自研脚本）

- 状态：已采纳
- 日期：2026-12-01

## 决策

不在各仓库手写 hook 脚本。项目根目录 `hooks/` 放置 `post-commit` 模板，内容为调用本项目 Java CLI：

```bash
#!/bin/sh
# 项目位置优先读 GITFOLIO_HOME；缺省为当前工作区路径
# 先取触发提交的仓库根，再 cd 到 gitfolio，否则会采错对象
TARGET_REPO=$(git rev-parse --show-toplevel)
GITFOLIO_HOME=${GITFOLIO_HOME:-/e/develop/Java/workspace/gitfolio}
cd "$GITFOLIO_HOME"
# Maven 产物带版本号（gitfolio-0.1.0-SNAPSHOT.jar），取最新 jar，避免写死版本
JAR=$(ls -t target/gitfolio-*.jar 2>/dev/null | head -n 1)
[ -z "$JAR" ] && exit 0
java -jar "$JAR" capture --repo "$TARGET_REPO"
```

## 启用方式

用户克隆项目后执行一次：

```bash
git config core.hooksPath hooks
```

即可对所有后续 commit 生效，无需复制脚本进 `.git/hooks/`。

## 约束

- hook 只做"触发采集"一件事，采集与总结逻辑全部在 gitfolio 主程序内。
- hook 模板中 `java -jar` 的路径为相对本项目的固定路径，如在其他仓库使用，由 hook 内 `git rev-parse --show-toplevel` 传入目标仓库，hook 自身不感知仓库内容。
