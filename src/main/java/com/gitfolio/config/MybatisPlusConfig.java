package com.gitfolio.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 配置：显式指定 DbType.SQLITE。
 * 为什么必须显式：分页插件默认按 MySQL 生成 count 语句，SQLite 不兼容会报 "near LIMIT syntax" 之类的错误
 * （AGENTS.md 第 3 节硬约束）。
 * @MapperScan 指向 repository 包，Mapper 接口无需逐个加 @Mapper。
 */
@Configuration
@MapperScan("com.gitfolio.repository")
public class MybatisPlusConfig {

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        PaginationInnerInterceptor pagination = new PaginationInnerInterceptor(DbType.SQLITE);
        interceptor.addInnerInterceptor(pagination);
        return interceptor;
    }
}
