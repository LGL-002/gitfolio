package com.gitfolio.service;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.KnowledgeDoc;
import com.gitfolio.repository.KnowledgeDocMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 知识库服务：把总结文档写入 Markdown 知识库，并用 MD5 内容指纹去重（ADR-0003）。
 *
 * 去重策略（MVP，不引入向量库）：
 * 1. 对总结内容算 MD5，与 knowledge_doc 表已有指纹比对；
 * 2. 指纹相同 -> 跳过，不重复写入；
 * 3. 指纹不同 -> 写入新文档。"相似但不同 -> LLM 判断合并/新建"留待后续迭代（需先有 LLM 总结链路）。
 *
 * 知识库目录来自配置项 gitfolio.knowledge-dir（环境变量可覆盖），不硬编码（AGENTS.md 第 3 节）。
 */
@Service
public class KnowledgeService {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final KnowledgeDocMapper knowledgeDocMapper;
    private final String knowledgeDir;

    public KnowledgeService(KnowledgeDocMapper knowledgeDocMapper,
                            @Value("${gitfolio.knowledge-dir}") String knowledgeDir) {
        this.knowledgeDocMapper = knowledgeDocMapper;
        this.knowledgeDir = knowledgeDir;
    }

    /**
     * 保存一篇总结文档。返回 true 表示实际写入，false 表示指纹重复被跳过。
     */
    @Transactional
    public boolean save(String title, String content, String sourceType, Long sourceId) {
        String md5 = md5(content);
        if (knowledgeDocMapper.findIdByMd5(md5) != null) {
            return false; // 指纹相同，跳过（ADR-0003）
        }

        String now = LocalDateTime.now().format(TIME_FORMAT);
        KnowledgeDoc doc = new KnowledgeDoc();
        doc.setTitle(title);
        doc.setContentMd5(md5);
        doc.setContent(content);
        doc.setSourceType(sourceType);
        doc.setSourceId(sourceId);
        doc.setCreatedAt(now);
        doc.setUpdatedAt(now);

        // 先写 Markdown 文件，再写库记录路径。文件 IO 异常向外抛，不吞。
        String fileName = safeFileName(title) + "-" + md5.substring(0, 8) + ".md";
        Path dir = Path.of(knowledgeDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve(fileName);
            Files.writeString(file, content, StandardCharsets.UTF_8);
            doc.setFilePath(file.toString());
        } catch (IOException e) {
            throw new GitfolioException(ErrorCode.KNOWLEDGE_WRITE_FAILED,
                    "写入知识库文件失败: " + dir, e);
        }

        knowledgeDocMapper.insert(doc);
        return true;
    }

    /**
     * 计算 UTF-8 内容的 MD5 指纹。
     */
    private String md5(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(content.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            // MD5 是 Java 平台保证支持的算法，理论上不会发生；发生则抛出，不吞。
            throw new GitfolioException(ErrorCode.KNOWLEDGE_WRITE_FAILED, "MD5 算法不可用", e);
        }
    }

    /**
     * 把标题清洗成安全文件名：只保留字母数字、-、_，避免路径分隔符与特殊字符。
     */
    private String safeFileName(String title) {
        String cleaned = title.replaceAll("[^A-Za-z0-9_-]+", "_");
        return cleaned.isEmpty() ? "doc" : cleaned;
    }
}
