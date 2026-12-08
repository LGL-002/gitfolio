package com.gitfolio.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gitfolio.model.ManualNote;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 手动输入 Mapper；通用 CRUD 由 MyBatis-Plus 提供，周报时间窗口查询用参数化自定义 SQL。 */
@Mapper
public interface ManualNoteMapper extends BaseMapper<ManualNote> {

  /**
   * 查询自 since 起的手动笔记，供学习周报聚合（ADR-0010）。 created_at 与 WeeklyReviewService 的 since 同用
   * ISO_LOCAL_DATE_TIME 写入， 字符串比较即等价于时间先后；按时间排序保证周报输入的顺序稳定。
   */
  @Select("SELECT * FROM manual_note WHERE created_at >= #{since} ORDER BY created_at")
  List<ManualNote> findSince(@Param("since") String since);
}
