package com.gitfolio.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 手动输入实体，对应 manual_note 表。
 * 用户补充的学习记录（如课堂笔记、临时心得），与 Git 采集数据一起进入 LLM 总结。
 * 纯数据载体，样板方法由 Lombok @Data 生成（ADR-0006）。
 */
@Data
@TableName("manual_note")
public class ManualNote {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String content;

    private String source;

    @TableField("created_at")
    private String createdAt;
}
