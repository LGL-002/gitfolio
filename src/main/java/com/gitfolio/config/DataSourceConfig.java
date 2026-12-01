package com.gitfolio.config;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 数据源配置：SQLite 不会自动创建父目录，若 data/ 不存在，启动时会直接报 "unable to open database file"。
 * 因此在构造 DataSource 之前，先从 jdbc:sqlite:URL 解析出文件路径并创建其父目录。
 * 为什么不放 Main：AGENTS.md 第 2 节禁止在启动入口写业务逻辑，目录准备属于基础设施配置，归 config 层。
 */
@Configuration
public class DataSourceConfig {

    // 匹配 jdbc:sqlite:<路径>，兼容相对路径（./data/gitfolio.db）与绝对路径。
    private static final Pattern SQLITE_URL = Pattern.compile("^jdbc:sqlite:(.+)$");

    @Value("${spring.datasource.url}")
    private String datasourceUrl;

    @Value("${spring.datasource.driver-class-name}")
    private String driverClassName;

    @Bean
    public DataSource dataSource() {
        Matcher matcher = SQLITE_URL.matcher(datasourceUrl);
        if (matcher.matches()) {
            Path dbPath = Path.of(matcher.group(1)).toAbsolutePath();
            Path parent = dbPath.getParent();
            if (parent != null) {
                // 幂等创建；已存在时不做任何事。
                try {
                    java.nio.file.Files.createDirectories(parent);
                } catch (java.io.IOException e) {
                    throw new GitfolioException(ErrorCode.DATASOURCE_CONFIG_FAILED,
                            "无法创建数据库目录: " + parent, e);
                }
            }
        }
        return DataSourceBuilder.create()
                .driverClassName(driverClassName)
                .url(datasourceUrl)
                .build();
    }
}
