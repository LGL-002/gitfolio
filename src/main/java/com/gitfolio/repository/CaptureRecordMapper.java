package com.gitfolio.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gitfolio.model.CaptureRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 采集记录 Mapper。
 * 自定义 SQL 全部使用 #{...} 参数化（AGENTS.md 第 3 节），禁止 ${} 拼接。
 */
@Mapper
public interface CaptureRecordMapper extends BaseMapper<CaptureRecord> {

    /**
     * 查询某仓库已采集的全部 commit hash，用于断点续采时跳过已处理提交。
     */
    @Select("SELECT commit_hash FROM capture_record WHERE repo_path = #{repoPath}")
    List<String> findCapturedHashes(@Param("repoPath") String repoPath);
}
