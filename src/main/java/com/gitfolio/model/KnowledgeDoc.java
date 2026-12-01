package com.gitfolio.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 知识库文档实体，对应 knowledge_doc 表。
 * content_md5 是内容指纹（ADR-0003）：指纹相同则跳过写入，避免重复记录"小细枝末节"。
 * 纯数据载体，样板方法由 Lombok @Data 生成（ADR-0006）。
 */
@Data
@TableName("knowledge_doc")
public class KnowledgeDoc {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    @TableField("content_md5")
    private String contentMd5;

    private String content;

    @TableField("file_path")
    private String filePath;

    @TableField("source_type")
    private String sourceType;

    @TableField("source_id")
    private Long sourceId;

    @TableField("created_at")
    private String createdAt;

    @TableField("updated_at")
    private String updatedAt;
}
