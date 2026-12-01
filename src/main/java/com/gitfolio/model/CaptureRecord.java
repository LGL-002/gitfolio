package com.gitfolio.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * Git 采集记录实体，对应 capture_record 表。
 * 一条记录 = 一次提交的文件变更统计，用于断点续采（按 repo_path + commit_hash 去重）和周报汇总。
 */
@TableName("capture_record")
public class CaptureRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("repo_path")
    private String repoPath;

    @TableField("commit_hash")
    private String commitHash;

    @TableField("parent_hash")
    private String parentHash;

    private String author;

    private String message;

    @TableField("files_changed")
    private Integer filesChanged;

    private Integer insertions;

    private Integer deletions;

    @TableField("captured_at")
    private String capturedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRepoPath() { return repoPath; }
    public void setRepoPath(String repoPath) { this.repoPath = repoPath; }
    public String getCommitHash() { return commitHash; }
    public void setCommitHash(String commitHash) { this.commitHash = commitHash; }
    public String getParentHash() { return parentHash; }
    public void setParentHash(String parentHash) { this.parentHash = parentHash; }
    public String getAuthor() { return author; }
    public void setAuthor(String author) { this.author = author; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public Integer getFilesChanged() { return filesChanged; }
    public void setFilesChanged(Integer filesChanged) { this.filesChanged = filesChanged; }
    public Integer getInsertions() { return insertions; }
    public void setInsertions(Integer insertions) { this.insertions = insertions; }
    public Integer getDeletions() { return deletions; }
    public void setDeletions(Integer deletions) { this.deletions = deletions; }
    public String getCapturedAt() { return capturedAt; }
    public void setCapturedAt(String capturedAt) { this.capturedAt = capturedAt; }
}
