-- gitfolio 数据库结构（SQLite）。
-- 使用 IF NOT EXISTS 保证重复启动幂等；所有表与索引服务于"采集 -> 总结 -> 去重"链路。

-- Git 采集记录：每次提交一条，用 (repo_path, commit_hash) 唯一约束实现增量去重。
CREATE TABLE IF NOT EXISTS capture_record (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    repo_path      TEXT    NOT NULL,
    commit_hash    TEXT    NOT NULL,
    parent_hash    TEXT,
    author         TEXT,
    message        TEXT,
    files_changed  INTEGER NOT NULL DEFAULT 0,
    insertions     INTEGER NOT NULL DEFAULT 0,
    deletions      INTEGER NOT NULL DEFAULT 0,
    captured_at    TEXT    NOT NULL,
    UNIQUE (repo_path, commit_hash)
);

-- 索引：按仓库查最新 commit 用于断点续采；按采集时间排序生成周报。
CREATE INDEX IF NOT EXISTS idx_capture_repo_commit ON capture_record (repo_path, commit_hash);
CREATE INDEX IF NOT EXISTS idx_capture_captured_at ON capture_record (captured_at);

-- 手动输入：用户补充的学习记录，source 标记来源（如 cli / web）。
CREATE TABLE IF NOT EXISTS manual_note (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    content     TEXT NOT NULL,
    source      TEXT,
    created_at  TEXT NOT NULL
);

-- 知识库文档：content_md5 指纹用于 ADR-0003 的"指纹相同则跳过"；source 指向 capture/manual 记录。
CREATE TABLE IF NOT EXISTS knowledge_doc (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    title        TEXT NOT NULL,
    content_md5  TEXT NOT NULL,
    content      TEXT NOT NULL,
    file_path    TEXT,
    source_type  TEXT NOT NULL,
    source_id    INTEGER,
    created_at   TEXT NOT NULL,
    updated_at   TEXT NOT NULL,
    UNIQUE (content_md5)
);

CREATE INDEX IF NOT EXISTS idx_knowledge_md5 ON knowledge_doc (content_md5);
CREATE INDEX IF NOT EXISTS idx_knowledge_source ON knowledge_doc (source_type, source_id);
