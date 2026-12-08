package com.gitfolio.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gitfolio.model.CaptureRecord;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 采集记录 Mapper。 自定义 SQL 全部使用 #{...} 参数化（AGENTS.md 第 3 节），禁止 ${} 拼接。 */
@Mapper
public interface CaptureRecordMapper extends BaseMapper<CaptureRecord> {

  /** 查询某仓库已采集的全部 commit hash，用于断点续采时跳过已处理提交。 */
  @Select("SELECT commit_hash FROM capture_record WHERE repo_path = #{repoPath}")
  List<String> findCapturedHashes(@Param("repoPath") String repoPath);

  /** 查询某仓库最后写入的采集记录；采集按提交历史正序写入，因此 id 最大者为最新提交。 */
  @Select("SELECT * FROM capture_record WHERE repo_path = #{repoPath} ORDER BY id DESC LIMIT 1")
  CaptureRecord findLatest(@Param("repoPath") String repoPath);

  /**
   * 查询某仓库自 since 起的采集记录，供学习周报按时间窗口聚合（ADR-0010）。 captured_at 与 WeeklyReviewService 的 since 同用
   * ISO_LOCAL_DATE_TIME 写入， 故字符串比较即等价于时间先后，无需在 SQL 里做时间函数转换； repo_path 过滤复用 (repo_path,
   * commit_hash) 联合索引前缀，时间过滤复用 idx_capture_captured_at。
   */
  @Select(
      "SELECT * FROM capture_record WHERE repo_path = #{repoPath} AND captured_at >= #{since}"
          + " ORDER BY captured_at")
  List<CaptureRecord> findSince(@Param("repoPath") String repoPath, @Param("since") String since);
}
