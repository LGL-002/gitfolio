package com.gitfolio.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gitfolio.model.KnowledgeDoc;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 知识库文档 Mapper。
 */
@Mapper
public interface KnowledgeDocMapper extends BaseMapper<KnowledgeDoc> {

    /**
     * 按内容指纹查找已有文档（ADR-0003 的 MD5 去重）。参数化查询。
     */
    @Select("SELECT id FROM knowledge_doc WHERE content_md5 = #{md5} LIMIT 1")
    Long findIdByMd5(@Param("md5") String md5);
}
