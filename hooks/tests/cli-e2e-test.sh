#!/usr/bin/env bash
# capture/summarize 真实 CLI 端到端去重测试。
# 只用临时 Git 仓库、临时 SQLite、临时知识库和本地 OpenAI 兼容 mock 服务；不访问外网（ADR-0009）。
set -euo pipefail

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd -P)
JAR="$ROOT/target/gitfolio-0.1.0-SNAPSHOT.jar"

fail() {
    printf 'FAIL: %s\n' "$1" >&2
    exit 1
}

assert_contains() {
    local file=$1 expected=$2
    grep -Fq -- "$expected" "$file" || {
        printf 'FAIL: expected text [%s] in %s\n' "$expected" "$file" >&2
        sed -n '1,80p' "$file" >&2 || true
        exit 1
    }
}

assert_equals() {
    local actual=$1 expected=$2 label=$3
    [ "$actual" = "$expected" ] || fail "$label: expected [$expected], got [$actual]"
}

[ -f "$JAR" ] || fail "jar not found: $JAR. Run ./mvnw clean package first."
command -v java >/dev/null 2>&1 || fail 'java is required'
command -v git >/dev/null 2>&1 || fail 'git is required'
command -v python3 >/dev/null 2>&1 || fail 'python3 is required'

TEST_ROOT=$(mktemp -d)
MOCK_PID=''

cleanup() {
    if [ -n "$MOCK_PID" ]; then
        kill "$MOCK_PID" 2>/dev/null || true
        wait "$MOCK_PID" 2>/dev/null || true
    fi
    # 通过标准库删除本脚本创建的临时目录，避免跨平台 shell 删除包装器干扰。
    python3 -c 'import shutil, sys; shutil.rmtree(sys.argv[1], ignore_errors=True)' "$TEST_ROOT" || true
}
trap cleanup EXIT
trap 'exit 1' HUP INT TERM

# Git Bash 下 java 是 Windows 程序，需要 Windows 风格路径；Linux/macOS 保持原样。
to_java_path() {
    if command -v cygpath >/dev/null 2>&1; then
        cygpath -w "$1"
    else
        printf '%s' "$1"
    fi
}

REPO="$TEST_ROOT/repo"
DB="$TEST_ROOT/state/gitfolio.db"
KNOWLEDGE="$TEST_ROOT/state/knowledge"
PORT_FILE="$TEST_ROOT/mock.port"
mkdir -p "$REPO" "$TEST_ROOT/no-hooks" "$TEST_ROOT/state" "$KNOWLEDGE"

git init -q "$REPO"
git -C "$REPO" config user.name e2e-tester
git -C "$REPO" config user.email e2e@example.invalid
git -C "$REPO" config commit.gpgsign false
git -C "$REPO" config core.autocrlf false
# 禁用调用方可能配置的全局 hook，保证测试只运行本脚本定义的流程。
git -C "$REPO" config core.hooksPath "$TEST_ROOT/no-hooks"
printf 'gitfolio e2e fixture\n' > "$REPO/note.txt"
git -C "$REPO" add note.txt
git -C "$REPO" commit -q -m 'test: add e2e fixture'

# Python 标准库 mock：只监听回环地址，返回固定 Chat Completions 响应。
python3 - "$PORT_FILE" > "$TEST_ROOT/mock.log" 2>&1 <<'PY' &
import json
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer

port_file = sys.argv[1]
summary = (
    "## 摘要\n\n固定端到端测试总结。\n\n"
    "## 关键要点\n\n- 验证真实 CLI 流程。\n\n"
    "## 后续建议\n\n- 保持回归测试可重复。\n"
)


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        if self.path.rstrip("/") != "/chat/completions":
            self.send_error(404)
            return
        length = int(self.headers.get("Content-Length", "0"))
        self.rfile.read(length)
        payload = json.dumps(
            {"choices": [{"message": {"role": "assistant", "content": summary}}]}
        ).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)

    def log_message(self, fmt, *args):
        pass


server = HTTPServer(("127.0.0.1", 0), Handler)
with open(port_file, "w", encoding="utf-8") as output:
    output.write(str(server.server_address[1]))
    output.flush()
server.serve_forever()
PY
MOCK_PID=$!

attempt=0
while [ ! -s "$PORT_FILE" ]; do
    kill -0 "$MOCK_PID" 2>/dev/null || fail "mock server exited: $(cat "$TEST_ROOT/mock.log" 2>/dev/null || true)"
    attempt=$((attempt + 1))
    [ "$attempt" -lt 100 ] || fail 'timed out waiting for mock server port'
    sleep 0.1
done
PORT=$(cat "$PORT_FILE")

REPO_JAVA=$(to_java_path "$REPO")
DB_JAVA=$(to_java_path "$DB")
KNOWLEDGE_JAVA=$(to_java_path "$KNOWLEDGE")

run_cli() {
    GITFOLIO_DB_PATH="$DB_JAVA" \
    GITFOLIO_KNOWLEDGE_DIR="$KNOWLEDGE_JAVA" \
    GITFOLIO_LLM_BASE_URL="http://127.0.0.1:$PORT" \
    GITFOLIO_LLM_API_KEY="e2e-placeholder-not-a-secret" \
    GITFOLIO_LLM_MODEL="e2e-model" \
    GITFOLIO_LLM_CONNECT_TIMEOUT=2s \
    GITFOLIO_LLM_REQUEST_TIMEOUT=10s \
        java -jar "$JAR" "$@"
}

db_scalar() {
    local table=$1
    python3 - "$DB_JAVA" "$table" <<'PY'
import sqlite3
import sys

path = sys.argv[1]
table = sys.argv[2]
if table not in ("capture_record", "knowledge_doc"):
    raise SystemExit(f"unsupported table: {table}")
connection = sqlite3.connect(f"file:{path}?mode=ro", uri=True)
print(connection.execute(f"SELECT COUNT(*) FROM {table}").fetchone()[0])
connection.close()
PY
}

CAPTURE_1="$TEST_ROOT/capture-1.log"
CAPTURE_2="$TEST_ROOT/capture-2.log"
SUMMARIZE_1="$TEST_ROOT/summarize-1.log"
SUMMARIZE_2="$TEST_ROOT/summarize-2.log"

run_cli capture --repo "$REPO_JAVA" > "$CAPTURE_1" 2>&1
assert_contains "$CAPTURE_1" '采集完成：1 个提交'
assert_equals "$(db_scalar capture_record)" '1' 'capture_record count after first capture'
printf 'ok 1 - first capture wrote exactly one commit\n'

run_cli capture --repo "$REPO_JAVA" > "$CAPTURE_2" 2>&1
assert_contains "$CAPTURE_2" '无新增提交，跳过。'
assert_equals "$(db_scalar capture_record)" '1' 'capture_record count after second capture'
printf 'ok 2 - second capture skipped duplicate commit\n'

run_cli summarize --repo "$REPO_JAVA" --latest > "$SUMMARIZE_1" 2>&1
assert_contains "$SUMMARIZE_1" '已写入 Markdown 知识库。'
assert_equals "$(db_scalar knowledge_doc)" '1' 'knowledge_doc count after first summarize'
MD_COUNT=$(find "$KNOWLEDGE" -maxdepth 1 -type f -name '*.md' | wc -l | tr -d '[:space:]')
assert_equals "$MD_COUNT" '1' 'markdown file count after first summarize'
printf 'ok 3 - first summarize wrote knowledge doc and markdown\n'

run_cli summarize --repo "$REPO_JAVA" --latest > "$SUMMARIZE_2" 2>&1
assert_contains "$SUMMARIZE_2" '内容指纹重复，已跳过知识库写入。'
assert_equals "$(db_scalar knowledge_doc)" '1' 'knowledge_doc count after second summarize'
MD_COUNT=$(find "$KNOWLEDGE" -maxdepth 1 -type f -name '*.md' | wc -l | tr -d '[:space:]')
assert_equals "$MD_COUNT" '1' 'markdown file count after second summarize'
printf 'ok 4 - second summarize skipped duplicate content\n'

printf 'All 4 CLI E2E checks passed.\n'
