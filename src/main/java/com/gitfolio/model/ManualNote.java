package com.gitfolio.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 手动输入实体，对应 manual_note 表。 用户补充的学习记录（如课堂笔记、临时心得），与 Git 采集数据一起进入 LLM 总结。 纯数据载体，样板方法由 Lombok @Data
 * 生成（ADR-0006）。
 */
@Data
@TableName("manual_note")
public class ManualNote {

  /** 自增主键，由 SQLite 生成。add() 插入后把它返回给 CLI，用于显示"笔记已保存，ID=n"。 */
  @TableId(type = IdType.AUTO)
  private Long id;

  /**
   * 笔记正文。Service 会先 trim 再存，保证内容指纹和精确查询基于同一份规范化值；上限 12000 字符 （ADR-0011
   * D2），防止超长笔记撑爆后续周报提示词。注意这里只做格式校验，不识别语义脏数据或敏感信息。
   */
  private String content;

  /**
   * 来源标签，标记笔记从哪来：CLI 默认写 "cli"，也可由用户指定（如 web）。 会被带进 LLM 提示词 （<manual_note> 的来源行），上限 100
   * 字符；它只是文本标签，不参与去重或过滤。
   */
  private String source;

  /** 录入时刻，ISO 本地时间字符串。周报按这个时间判断笔记是否落在统计窗口内。 */
  @TableField("created_at")
  private String createdAt;

  /**
   * 生命周期状态（ADR-0012）：active 参与周报；archived 用户主动归档、可恢复；excluded 判定为脏数据、不进周报。 默认
   * active，保证旧数据与新建笔记行为一致。周报查询会显式过滤此列。
   */
  private String status;

  /**
   * 最后一次编辑或状态变更的时刻（ADR-0012）。新建时为 null，只有 edit/archive/exclude/restore 才写入， 用于区分"从未改动"与"改动过"，便于审计。
   */
  @TableField("updated_at")
  private String updatedAt;
}
