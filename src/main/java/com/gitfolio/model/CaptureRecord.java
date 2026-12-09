package com.gitfolio.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * Git 采集记录实体，对应 capture_record 表。 一条记录 = 一次提交的文件变更统计，用于断点续采（按 repo_path + commit_hash 去重）和周报汇总。
 *
 * <p>为什么用 @Data：本类是纯数据载体，getter/setter/equals/hashCode/toString 交 Lombok 生成（ADR-0006），
 * 避免改字段时漏改样板方法。MyBatis-Plus 反射映射仍依赖无参构造，@Data 不会生成带参构造，满足要求。
 */
@Data
@TableName("capture_record")
public class CaptureRecord {

  /** 自增主键，由 SQLite 生成。只作内部标识；总结文档会用它的值回填 source_id。 */
  @TableId(type = IdType.AUTO)
  private Long id;

  /**
   * 提交所属仓库的规范化绝对路径，来自 CLI 的 --repo 参数。 与 commitHash 一起组成唯一键 UNIQUE(repo_path,
   * commit_hash)：同一哈希在不同仓库各算一条，互不覆盖，这是增量采集不去重错仓库的前提。
   */
  @TableField("repo_path")
  private String repoPath;

  /** JGit 提交的 40 位 SHA-1（commit.name()），是提交在仓库里的唯一身份，也是断点续采的对齐键。 */
  @TableField("commit_hash")
  private String commitHash;

  /** 父提交的 SHA-1；首次提交没有父节点，值为 null。 当前只记录、尚未被业务逻辑读取，预留给提交拓扑分析和 "同一次改动的多条记录"去重等后续能力。 */
  @TableField("parent_hash")
  private String parentHash;

  /** 提交作者名，来自 JGit 的 authorIdent。进入 LLM 提示词；缺失时由 Service 统一替换为"未知"。 */
  private String author;

  /**
   * 完整提交信息（getFullMessage().trim()），不是单行标题。 这是 LLM 总结最主要的数据来源：提交意图和 feat/fix
   * 这类类型前缀都从这里读；字段为空会被总结服务拒绝。
   */
  private String message;

  /** 本次提交涉及的文件个数，来自 JGit diff 的 DiffEntry 数量，衡量改动的"广度"。 */
  @TableField("files_changed")
  private Integer filesChanged;

  /**
   * 新增行数：对 diff 新文件侧（EditList 的 beginB..endB）逐段累加。 与 deletions 一起衡量改动"体积"，让周报能说出
   * "改了多少行"而不只是"改了几个文件"。
   */
  private Integer insertions;

  /** 删除行数：对 diff 旧文件侧（EditList 的 beginA..endA）逐段累加。 */
  private Integer deletions;

  /**
   * 采集时刻，由 LocalDateTime.now() 在写入前生成，不是 Git 提交时间（表结构里没有提交时间戳列）。 用 ISO_LOCAL_DATE_TIME 字符串存储：SQLite
   * 无原生时间类型，定长 ISO 字符串可直接按字典序比较，周报据此按时间窗口过滤。
   */
  @TableField("captured_at")
  private String capturedAt;

  /**
   * 治理状态（ADR-0014）：active 正常进入周报，excluded 已排除但保留可审计。 默认为 active；用状态标记而非硬删除，是因为 UNIQUE(repo_path,
   * commit_hash) + 断点续采会让被删记录在下一次 capture 时重新写回。
   */
  private String status;

  /** 最后一次状态变更时刻（ISO 本地时间字符串），新建时留空以区分"从未改动"。 仅在 --exclude / --restore 时写入，供审计追溯。 */
  @TableField("updated_at")
  private String updatedAt;
}
