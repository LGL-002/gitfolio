package com.gitfolio.service;

import com.gitfolio.model.KnowledgeDoc;
import com.gitfolio.repository.KnowledgeDocMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * KnowledgeService 单元测试：验证 MD5 去重分支与文件写入。
 */
class KnowledgeServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void save_whenFingerprintNew_writesAndReturnsTrue() {
        KnowledgeDocMapper mapper = mock(KnowledgeDocMapper.class);
        when(mapper.findIdByMd5(anyString())).thenReturn(null);
        when(mapper.insert(any(KnowledgeDoc.class))).thenReturn(1);
        KnowledgeService service = new KnowledgeService(mapper, tempDir.resolve("kb").toString());

        boolean saved = service.save("周报", "本周学了 JGit", "capture", 1L);

        assertTrue(saved);
        verify(mapper).insert(any(KnowledgeDoc.class));
        assertTrue(tempDir.resolve("kb").toFile().exists(), "应创建知识库目录");
    }

    @Test
    void save_whenFingerprintExists_skips() {
        KnowledgeDocMapper mapper = mock(KnowledgeDocMapper.class);
        when(mapper.findIdByMd5(anyString())).thenReturn(42L);
        KnowledgeService service = new KnowledgeService(mapper, tempDir.resolve("kb2").toString());

        boolean saved = service.save("重复", "相同内容", "capture", 1L);

        assertFalse(saved, "指纹相同应跳过");
        verify(mapper, never()).insert(any());
    }
}
