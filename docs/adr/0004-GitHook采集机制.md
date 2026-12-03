# ADR-0004: Git Hook 采集机制（复用模板，不自研脚本）

- 状态：已采纳
- 日期：2026-12-01

## 决策

不在各仓库手写 hook 脚本。项目根目录 `hooks/` 放置 `post-commit` 模板，内容为调用本项目 Java CLI：

```bash
#!/bin/sh
# 先取触发提交的仓库根，再定位 gitfolio，否则会采错对象
TARGET_REPO=$(git rev-parse --show-toplevel)
# 默认使用脚本所在的 hooks 目录的父目录；可由调用方覆盖
SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd -P)
GITFOLIO_HOME=${GITFOLIO_HOME:-$(dirname -- "$SCRIPT_DIR")}
cd "$GITFOLIO_HOME"
# Maven 产物带版本号，取最新可执行 jar，并排除 .jar.original
JAR=
for candidate in target/gitfolio-*.jar; do
    [ -f "$candidate" ] || continue
    case "$candidate" in
        *.jar.original) continue ;;
    esac
    if [ -z "$JAR" ] || [ "$candidate" -nt "$JAR" ]; then
        JAR=$candidate
    fi
done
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
- hook 模板根据自身位置解析本项目目录，不硬编码开发者绝对路径；显式设置的 `GITFOLIO_HOME` 仅用于覆盖该默认值。
- 如在其他仓库使用，由 hook 内 `git rev-parse --show-toplevel` 传入目标仓库，hook 自身不感知仓库内容。

## 自动化测试

`hooks/tests/post-commit-test.sh` 使用临时 Git 仓库与模拟 `java`，不访问网络或真实数据库，覆盖：

- 默认项目目录定位与 `GITFOLIO_HOME` 覆盖。
- 从仓库子目录解析仓库根目录。
- 选择最新可执行 jar，并排除 `.jar.original`。
- 无 jar、非 Git 仓库、无效项目目录时安全退出。
- 采集失败不阻断调用方，且输出保持静默。
- 安装到 `.git/hooks` 后，真实 commit 从嵌套目录触发采集。

本地与 CI 均执行 `sh hooks/tests/post-commit-test.sh`。
