package com.gitfolio;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * gitfolio 启动入口。
 * 为什么不在这里写任何业务逻辑：AGENTS.md 第 2 节规定 Main/Controller 禁止承载业务，
 * 采集、总结、去重等能力分别归属 service 层，入口类只负责拉起 Spring 容器。
 */
@SpringBootApplication
public class GitfolioApplication {

    public static void main(String[] args) {
        SpringApplication.run(GitfolioApplication.class, args);
    }
}
