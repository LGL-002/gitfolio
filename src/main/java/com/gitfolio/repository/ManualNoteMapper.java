package com.gitfolio.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gitfolio.model.ManualNote;
import org.apache.ibatis.annotations.Mapper;

/**
 * 手动输入 Mapper，仅需 MyBatis-Plus 通用 CRUD。
 */
@Mapper
public interface ManualNoteMapper extends BaseMapper<ManualNote> {
}
