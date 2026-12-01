package com.gitfolio.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 手动输入实体，对应 manual_note 表。
 * 用户补充的学习记录（如课堂笔记、临时心得），与 Git 采集数据一起进入 LLM 总结。
 */
@TableName("manual_note")
public class ManualNote {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String content;

    private String source;

    @TableField("created_at")
    private String createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}
