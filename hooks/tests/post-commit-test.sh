#!/bin/sh
# post-commit Hook 自动化测试（ADR-0004）。
# 只使用临时目录、模拟 java 与本地 Git 仓库，不访问网络或真实 SQLite。
set -eu

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd -P)
HOOK="$ROOT/hooks/post-commit"
TEST_ROOT=$(mktemp -d)
if command -v cygpath >/dev/null 2>&1; then
    TEST_ROOT=$(cygpath -u "$TEST_ROOT")
fi
trap 'rm -r "$TEST_ROOT"' EXIT
trap 'exit 1' HUP INT TERM

PASSED=0
FAIL() {
    printf 'FAIL: %s\n' "$1" >&2
    exit 1
}

PASS() {
    PASSED=$((PASSED + 1))
    printf 'ok %d - %s\n' "$PASSED" "$1"
}

ASSERT_LINE() {
    grep -Fqx -- "$2" "$1" || FAIL "expected line [$2] in $1"
}

ASSERT_EMPTY() {
    [ ! -s "$1" ] || FAIL "expected empty file: $1"
}

ASSERT_SAME_DIR() {
    expected=$(CDPATH= cd -- "$1" && pwd -P) || FAIL "cannot resolve expected directory: $1"
    actual=$(CDPATH= cd -- "$(cat "$2")" && pwd -P) || FAIL "cannot resolve actual directory: $2"
    [ "$expected" = "$actual" ] || FAIL "expected directory [$expected], got [$actual]"
}

mkdir -p "$TEST_ROOT/bin"
cat > "$TEST_ROOT/bin/java" <<'EOF'
#!/bin/sh
printf '%s\n' "$@" > "$CAPTURE_LOG"
pwd -P > "$CAPTURE_CWD"
exit "${FAKE_JAVA_EXIT:-0}"
EOF
chmod +x "$TEST_ROOT/bin/java"
PATH="$TEST_ROOT/bin:$PATH"
export PATH

# 固定时间戳，避免依赖 sleep，并确保 .original 比可执行 jar 更新。
make_project() {
    project=$1
    mkdir -p "$project/target"
    touch -t 202001010000 "$project/target/gitfolio-old.jar"
    touch -t 202001010002 "$project/target/gitfolio-new.jar"
    touch -t 202001010003 "$project/target/gitfolio-new.jar.original"
}

make_repo() {
    git init -q "$1"
    git -C "$1" config user.name tester
    git -C "$1" config user.email tester@example.com
    git -C "$1" config commit.gpgsign false
}

# 1. 未设置 GITFOLIO_HOME 时，从脚本所在位置解析项目，不依赖当前目录。
DEFAULT_PROJECT="$TEST_ROOT/default-project"
make_project "$DEFAULT_PROJECT"
mkdir -p "$DEFAULT_PROJECT/hooks"
cp "$HOOK" "$DEFAULT_PROJECT/hooks/post-commit"
REPO="$TEST_ROOT/repo-default"
make_repo "$REPO"
LOG="$TEST_ROOT/default.log"
CWD_LOG="$TEST_ROOT/default.cwd"
(
    cd "$REPO"
    env -u GITFOLIO_HOME CAPTURE_LOG="$LOG" CAPTURE_CWD="$CWD_LOG" \
        sh "$DEFAULT_PROJECT/hooks/post-commit"
)
ASSERT_LINE "$LOG" '-jar'
ASSERT_LINE "$LOG" 'target/gitfolio-new.jar'
ASSERT_LINE "$LOG" 'capture'
ASSERT_LINE "$LOG" '--repo'
ASSERT_LINE "$LOG" "$(git -C "$REPO" rev-parse --show-toplevel)"
ASSERT_SAME_DIR "$DEFAULT_PROJECT" "$CWD_LOG"
if grep -Fq '.original' "$LOG"; then FAIL 'must not select .jar.original'; fi
PASS 'default project location and executable jar selection'

# 2. 显式 GITFOLIO_HOME 覆盖默认位置，并从仓库子目录解析仓库根。
OVERRIDE_PROJECT="$TEST_ROOT/override-project"
make_project "$OVERRIDE_PROJECT"
REPO="$TEST_ROOT/repo-override"
make_repo "$REPO"
mkdir -p "$REPO/nested"
LOG="$TEST_ROOT/override.log"
CWD_LOG="$TEST_ROOT/override.cwd"
(
    cd "$REPO/nested"
    GITFOLIO_HOME="$OVERRIDE_PROJECT" CAPTURE_LOG="$LOG" CAPTURE_CWD="$CWD_LOG" \
        sh "$HOOK"
)
ASSERT_LINE "$LOG" 'target/gitfolio-new.jar'
ASSERT_LINE "$LOG" "$(git -C "$REPO" rev-parse --show-toplevel)"
ASSERT_SAME_DIR "$OVERRIDE_PROJECT" "$CWD_LOG"
PASS 'GITFOLIO_HOME override and repository root resolution'

# 3. 没有可执行 jar 时静默跳过。
EMPTY_PROJECT="$TEST_ROOT/empty-project"
mkdir -p "$EMPTY_PROJECT"
REPO="$TEST_ROOT/repo-empty"
make_repo "$REPO"
LOG="$TEST_ROOT/empty.log"
(
    cd "$REPO"
    GITFOLIO_HOME="$EMPTY_PROJECT" CAPTURE_LOG="$LOG" CAPTURE_CWD="$TEST_ROOT/empty.cwd" \
        sh "$HOOK"
)
[ ! -e "$LOG" ] || FAIL 'must not invoke java without an executable jar'
PASS 'missing executable jar skips capture'

# 4. 非 Git 仓库中直接退出，不调用 java。
LOG="$TEST_ROOT/nonrepo.log"
mkdir -p "$TEST_ROOT/not-a-repo"
(
    cd "$TEST_ROOT/not-a-repo"
    GITFOLIO_HOME="$OVERRIDE_PROJECT" CAPTURE_LOG="$LOG" CAPTURE_CWD="$TEST_ROOT/nonrepo.cwd" \
        sh "$HOOK"
)
[ ! -e "$LOG" ] || FAIL 'must not invoke java outside a Git repository'
PASS 'non-repository directory exits safely'

# 5. GITFOLIO_HOME 无效时不调用 java，也不阻断调用方。
LOG="$TEST_ROOT/invalid-home.log"
(
    cd "$REPO"
    GITFOLIO_HOME="$TEST_ROOT/does-not-exist" CAPTURE_LOG="$LOG" \
        CAPTURE_CWD="$TEST_ROOT/invalid-home.cwd" sh "$HOOK" \
        2> "$TEST_ROOT/invalid-home.err"
)
[ ! -e "$LOG" ] || FAIL 'must not invoke java with an invalid project directory'
PASS 'invalid project directory exits safely'

# 6. 采集进程失败时 Hook 仍返回 0，且输出保持静默。
LOG="$TEST_ROOT/failure.log"
OUTPUT="$TEST_ROOT/failure.out"
(
    cd "$REPO"
    GITFOLIO_HOME="$OVERRIDE_PROJECT" CAPTURE_LOG="$LOG" CAPTURE_CWD="$TEST_ROOT/failure.cwd" \
        FAKE_JAVA_EXIT=7 sh "$HOOK"
) > "$OUTPUT" 2>&1
ASSERT_LINE "$LOG" 'capture'
ASSERT_EMPTY "$OUTPUT"
PASS 'capture failure does not block the caller'

# 7. 安装到 .git/hooks 后，真实 commit 会触发采集，并传入仓库根。
COMMIT_REPO="$TEST_ROOT/repo-commit"
make_repo "$COMMIT_REPO"
mkdir -p "$COMMIT_REPO/.git/hooks" "$COMMIT_REPO/nested"
cp "$HOOK" "$COMMIT_REPO/.git/hooks/post-commit"
chmod +x "$COMMIT_REPO/.git/hooks/post-commit"
LOG="$TEST_ROOT/commit.log"
(
    cd "$COMMIT_REPO/nested"
    GITFOLIO_HOME="$OVERRIDE_PROJECT" CAPTURE_LOG="$LOG" CAPTURE_CWD="$TEST_ROOT/commit.cwd" \
        git commit --allow-empty -m 'test: trigger post-commit'
)
ASSERT_LINE "$LOG" '-jar'
ASSERT_LINE "$LOG" 'capture'
ASSERT_LINE "$LOG" '--repo'
ASSERT_LINE "$LOG" "$(git -C "$COMMIT_REPO" rev-parse --show-toplevel)"
PASS 'real Git commit triggers capture from a nested directory'

printf 'All %d post-commit tests passed.\n' "$PASSED"
