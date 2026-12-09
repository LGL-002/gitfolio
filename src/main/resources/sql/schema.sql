-- gitfolio 数据库结构（SQLite）。
-- 使用 IF NOT EXISTS 保证重复启动幂等；所有表与索引服务于"采集 -> 总结 -> 去重"链路。

-- Git 采集记录：每次提交一条，用 (repo_path, commit_hash) 唯一约束实现增量去重。
-- ADR-0014：status 控制是否进入周报（active/excluded），updated_at 记录状态变更时刻。
-- 注意：CREATE TABLE IF NOT EXISTS 只对新库生效；旧库由 CaptureSchemaMigrationRunner 幂等补列。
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
    status         TEXT    NOT NULL DEFAULT 'active',
    updated_at     TEXT,
    UNIQUE (repo_path, commit_hash)
);

-- 索引：按仓库查最新 commit 用于断点续采；按采集时间排序生成周报。
CREATE INDEX IF NOT EXISTS idx_capture_repo_commit ON capture_record (repo_path, commit_hash);
CREATE INDEX IF NOT EXISTS idx_capture_captured_at ON capture_record (captured_at);

-- 注意：idx_capture_status_captured 索引不在本文件建，而由 CaptureSchemaMigrationRunner 创建。
-- 原因同 manual_note：spring.sql.init 对旧库也执行本文件，旧表尚无 status 列时在此建索引会启动失败。

-- 手动输入：用户补充的学习记录，source 标记来源（如 cli / web）。
-- ADR-0012：status 控制是否进入周报（active/archived/excluded），updated_at 记录最后一次编辑/状态变更。
-- 注意：CREATE TABLE IF NOT EXISTS 只对新库生效；旧库由 NoteSchemaMigrationRunner 幂等补列。
CREATE TABLE IF NOT EXISTS manual_note (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    content     TEXT NOT NULL,
    source      TEXT,
    created_at  TEXT NOT NULL,
    status      TEXT NOT NULL DEFAULT 'active',
    updated_at  TEXT
);

-- 注意：idx_manual_note_status_created 索引不在本文件建，而由 NoteSchemaMigrationRunner 创建。
-- 原因：spring.sql.init 对旧库也执行本文件，旧表尚无 status 列，在此建索引会因缺列直接失败，
-- 导致应用起不来、迁移 runner 没机会执行。索引改在 runner 补列之后再建，新旧库都兼容。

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
