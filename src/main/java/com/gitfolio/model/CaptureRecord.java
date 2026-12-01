package com.gitfolio.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * Git 采集记录实体，对应 capture_record 表。
 * 一条记录 = 一次提交的文件变更统计，用于断点续采（按 repo_path + commit_hash 去重）和周报汇总。
 *
 * 为什么用 @Data：本类是纯数据载体，getter/setter/equals/hashCode/toString 交 Lombok 生成（ADR-0006），
 * 避免改字段时漏改样板方法。MyBatis-Plus 反射映射仍依赖无参构造，@Data 不会生成带参构造，满足要求。
 */
@Data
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
}
