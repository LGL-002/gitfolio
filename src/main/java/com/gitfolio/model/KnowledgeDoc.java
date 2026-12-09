package com.gitfolio.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 知识库文档实体，对应 knowledge_doc 表。 content_md5 是内容指纹（ADR-0003）：指纹相同则跳过写入，避免重复记录"小细枝末节"。 纯数据载体，样板方法由
 * Lombok @Data 生成（ADR-0006）。
 */
@Data
@TableName("knowledge_doc")
public class KnowledgeDoc {

  /** 自增主键，由 SQLite 生成，只作内部标识。 */
  @TableId(type = IdType.AUTO)
  private Long id;

  /**
   * 文档标题，LLM 总结场景如"提交总结 0d33fc8"、周报场景如"weekly-2026-12-08"。 注意：落盘文件名不是直接用它，而是经 safeFileName() 清洗后拼接
   * MD5 前 8 位得到，避免标题里的路径分隔符造成非法文件名。
   */
  private String title;

  /**
   * 正文的 MD5 指纹（32 位十六进制），对 UTF-8 字节计算。 这是 ADR-0003 去重的核心：表上有 UNIQUE(content_md5)
   * 和对应索引，写入前先按指纹查重，命中就跳过写入——所以同一份内容总结两次，库里只有一条。
   */
  @TableField("content_md5")
  private String contentMd5;

  /** Markdown 正文，LLM 的完整输出，既写进数据库也落盘到 file_path 指向的文件。 */
  private String content;

  /**
   * 正文落盘后的绝对路径，由知识库目录 + 清洗后的文件名拼成。 存下来是为了让数据库记录能回溯到磁盘上的具体文件；路径本身来自配置项
   * gitfolio.knowledge-dir，不硬编码在仓库里。
   */
  @TableField("file_path")
  private String filePath;

  /**
   * 这篇文档由谁生成，决定来源语义：capture = 单条提交总结、manual = 手动笔记总结、weekly = 学习周报。 与 sourceId 搭配使用，索引
   * idx_knowledge_source 就是为"按来源回溯"建的。
   */
  @TableField("source_type")
  private String sourceType;

  /**
   * 来源记录在各自表中的主键：sourceType=capture 时指向 capture_record.id，=manual 时指向 manual_note.id。 这是
   * "软关联"——没有外键约束，仅靠约定维护；weekly 跨多条记录、没有单一来源，所以值为 null。
   */
  @TableField("source_id")
  private Long sourceId;

  /** 创建时刻，ISO 本地时间字符串，写入时与 updatedAt 取同一个值。 */
  @TableField("created_at")
  private String createdAt;

  /** 最后更新时刻。MVP 里创建后不再修改文档，所以它恒等于 createdAt；字段保留是为将来"重写总结"留位置。 */
  @TableField("updated_at")
  private String updatedAt;
}
