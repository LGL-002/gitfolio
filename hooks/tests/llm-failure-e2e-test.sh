#!/usr/bin/env bash
# LLM 故障矩阵端到端测试：用真实 java -jar 进程验证退出码、错误脱敏与"故障不写知识库"。
# 本地 mock 只监听回环地址，Key 为占位符；不访问外网、不产生调用费用（ADR-0009）。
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

assert_not_contains() {
    local file=$1 unexpected=$2
    if grep -Fq -- "$unexpected" "$file"; then
        printf 'FAIL: unexpected text [%s] in %s\n' "$unexpected" "$file" >&2
        exit 1
    fi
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
GOOD_KEY='e2e-good-placeholder-key'
BAD_KEY='e2e-bad-placeholder-key'
TIMEOUT_KEY='e2e-timeout-placeholder-key'

cleanup() {
    if [ -n "$MOCK_PID" ]; then
        kill "$MOCK_PID" 2>/dev/null || true
        wait "$MOCK_PID" 2>/dev/null || true
    fi
    python3 -c 'import shutil, sys; shutil.rmtree(sys.argv[1], ignore_errors=True)' "$TEST_ROOT" || true
}
trap cleanup EXIT
trap 'exit 1' HUP INT TERM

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
git -C "$REPO" config core.hooksPath "$TEST_ROOT/no-hooks"
printf 'gitfolio llm failure fixture\n' > "$REPO/note.txt"
git -C "$REPO" add note.txt
git -C "$REPO" commit -q -m 'test: add llm failure fixture'

# mock 按 Authorization 里的 Key 切换响应模式：好 Key 成功、坏 Key 401、timeout Key 延迟。
python3 - "$PORT_FILE" "$GOOD_KEY" "$BAD_KEY" "$TIMEOUT_KEY" > "$TEST_ROOT/mock.log" 2>&1 <<'PY' &
import json
import sys
import time
from http.server import BaseHTTPRequestHandler, HTTPServer

port_file, good_key, bad_key, timeout_key = sys.argv[1:5]
summary = "## 摘要\n\n故障矩阵测试总结。\n"


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        auth = self.headers.get("Authorization", "")
        length = int(self.headers.get("Content-Length", "0"))
        self.rfile.read(length)
        if timeout_key in auth:
            time.sleep(4)
        if bad_key in auth:
            self.send_response(401)
            body = json.dumps({"error": f"invalid key: {self.headers.get('Authorization')}"}).encode()
        else:
            body = json.dumps({"choices": [{"message": {"role": "assistant", "content": summary}}]}).encode()
            self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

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
    local key=$1
    shift
    GITFOLIO_DB_PATH="$DB_JAVA" \
    GITFOLIO_KNOWLEDGE_DIR="$KNOWLEDGE_JAVA" \
    GITFOLIO_LLM_BASE_URL="http://127.0.0.1:$PORT" \
    GITFOLIO_LLM_API_KEY="$key" \
    GITFOLIO_LLM_MODEL="e2e-model" \
    GITFOLIO_LLM_CONNECT_TIMEOUT=2s \
    GITFOLIO_LLM_REQUEST_TIMEOUT=1s \
        java -jar "$JAR" "$@"
}

db_scalar() {
    python3 - "$DB_JAVA" <<'PY'
import sqlite3
import sys
connection = sqlite3.connect(f"file:{sys.argv[1]}?mode=ro", uri=True)
print(connection.execute("SELECT COUNT(*) FROM knowledge_doc").fetchone()[0])
connection.close()
PY
}

md_count() {
    find "$KNOWLEDGE" -maxdepth 1 -type f -name '*.md' | wc -l | tr -d '[:space:]'
}

# 先采集一条提交，作为各故障场景的公共基线。
CAPTURE_LOG="$TEST_ROOT/capture.log"
GITFOLIO_DB_PATH="$DB_JAVA" GITFOLIO_KNOWLEDGE_DIR="$KNOWLEDGE_JAVA" \
    java -jar "$JAR" capture --repo "$REPO_JAVA" > "$CAPTURE_LOG" 2>&1
assert_contains "$CAPTURE_LOG" '采集完成：1 个提交'

# 场景 1：配置缺失（Key 为空）→ 退出码 2，不写库。
LOG="$TEST_ROOT/missing-key.log"
set +e
run_cli '' summarize --repo "$REPO_JAVA" --latest > "$LOG" 2>&1
EXIT=$?
set -e
assert_equals "$EXIT" '2' 'missing key exit code'
assert_contains "$LOG" 'LLM_CONFIG_INVALID'
assert_equals "$(db_scalar)" '0' 'knowledge_doc count after missing key'
assert_equals "$(md_count)" '0' 'markdown count after missing key'
printf 'ok 1 - missing key exits 2 and writes nothing\n'

# 场景 2：错误 Key（HTTP 401）→ 退出码 6，错误体脱敏，不写库。
LOG="$TEST_ROOT/bad-key.log"
set +e
run_cli "$BAD_KEY" summarize --repo "$REPO_JAVA" --latest > "$LOG" 2>&1
EXIT=$?
set -e
assert_equals "$EXIT" '6' 'bad key exit code'
assert_contains "$LOG" 'LLM_REQUEST_FAILED'
assert_contains "$LOG" 'HTTP 401'
assert_contains "$LOG" '***'
assert_not_contains "$LOG" "$BAD_KEY"
assert_equals "$(db_scalar)" '0' 'knowledge_doc count after bad key'
assert_equals "$(md_count)" '0' 'markdown count after bad key'
printf 'ok 2 - bad key exits 6, redacts key, writes nothing\n'

# 场景 3：请求超时 → 退出码 6，不写库。mock 延迟 4s，客户端 requestTimeout=1s。
LOG="$TEST_ROOT/timeout.log"
set +e
run_cli "$TIMEOUT_KEY" summarize --repo "$REPO_JAVA" --latest > "$LOG" 2>&1
EXIT=$?
set -e
assert_equals "$EXIT" '6' 'timeout exit code'
assert_contains "$LOG" 'LLM_REQUEST_FAILED'
assert_equals "$(db_scalar)" '0' 'knowledge_doc count after timeout'
assert_equals "$(md_count)" '0' 'markdown count after timeout'
printf 'ok 3 - request timeout exits 6 and writes nothing\n'

# 场景 4：正常 Key → 退出码 0，写一条库记录和一份 Markdown。
LOG="$TEST_ROOT/success.log"
set +e
run_cli "$GOOD_KEY" summarize --repo "$REPO_JAVA" --latest > "$LOG" 2>&1
EXIT=$?
set -e
assert_equals "$EXIT" '0' 'success exit code'
assert_contains "$LOG" '已写入 Markdown 知识库。'
assert_equals "$(db_scalar)" '1' 'knowledge_doc count after success'
assert_equals "$(md_count)" '1' 'markdown count after success'
printf 'ok 4 - healthy key exits 0 and writes knowledge doc\n'

printf 'All 4 LLM failure E2E checks passed.\n'
