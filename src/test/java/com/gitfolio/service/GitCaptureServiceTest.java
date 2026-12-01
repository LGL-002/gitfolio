package com.gitfolio.service;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.repository.CaptureRecordMapper;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * GitCaptureService 单元测试。
 * 用 @TempDir + JGit 真实创建仓库与提交，验证：
 * 1. 首提交 diff（与空树比较）能统计出新增文件与增行；
 * 2. 增量去重：已采集的 commit hash 会被跳过；
 * 3. 空仓库返回空列表。
 *
 * 为什么用 Mockito mock Mapper：本测试聚焦采集逻辑，不依赖 SQLite；
 * 持久化与建表由手工验收命令（真实数据库连接）验证，避免单测变慢变脆。
 */
class GitCaptureServiceTest {

    @TempDir
    Path tempDir;

    /**
     * 构造一个"内存 Mapper"：用 Mockito mock，记录 insert，并返回已采集的 hash 集合。
     */
    private static class Fixture {
        final CaptureRecordMapper mapper = mock(CaptureRecordMapper.class);
        final Set<String> captured = new HashSet<>();
        final List<CaptureRecord> inserted = new ArrayList<>();

        Fixture() {
            when(mapper.findCapturedHashes(anyString())).thenAnswer(inv -> new ArrayList<>(captured));
            doAnswer(inv -> {
                CaptureRecord record = inv.getArgument(0);
                inserted.add(record);
                captured.add(record.getCommitHash());
                return 1;
            }).when(mapper).insert(any(CaptureRecord.class));
        }
    }

    @Test
    void captureFirstCommit_countsNewFileAsInsertion() throws Exception {
        Path repoPath = tempDir.resolve("repo");
        try (Git git = Git.init().setDirectory(repoPath.toFile()).call()) {
            Path file = repoPath.resolve("Main.java");
            Files.writeString(file, "class Main {}\n");
            git.add().addFilepattern("Main.java").call();
            git.commit().setMessage("init: add Main").setAuthor("tester", "tester@example.com").call();
        }

        Fixture fixture = new Fixture();
        GitCaptureService service = new GitCaptureService(fixture.mapper);

        List<CaptureRecord> added = service.capture(repoPath.toString());

        assertEquals(1, added.size());
        CaptureRecord record = added.get(0);
        assertEquals(1, record.getFilesChanged());
        assertTrue(record.getInsertions() > 0, "首提交应统计到新增行");
        assertEquals(0, record.getDeletions());
        assertEquals("init: add Main", record.getMessage());
        assertNull(record.getParentHash(), "根提交没有父节点");
    }

    @Test
    void captureIncremental_skipsAlreadyCapturedCommits() throws Exception {
        Path repoPath = tempDir.resolve("repo2");
        String firstHash;
        try (Git git = Git.init().setDirectory(repoPath.toFile()).call()) {
            Path file = repoPath.resolve("App.java");
            Files.writeString(file, "line1\n");
            git.add().addFilepattern("App.java").call();
            firstHash = git.commit().setMessage("first").setAuthor("tester", "tester@example.com").call().name();

            Files.writeString(file, "line1\nline2\n");
            git.add().addFilepattern("App.java").call();
            git.commit().setMessage("second").setAuthor("tester", "tester@example.com").call();
        }

        Fixture fixture = new Fixture();
        // 模拟"首提交已采集"，本次只应采集第二个提交
        fixture.captured.add(firstHash);
        GitCaptureService service = new GitCaptureService(fixture.mapper);

        List<CaptureRecord> added = service.capture(repoPath.toString());

        assertEquals(1, added.size(), "已采集的提交应被跳过");
        assertEquals("second", added.get(0).getMessage());
        assertEquals(firstHash, added.get(0).getParentHash());
        assertTrue(added.get(0).getInsertions() > 0, "第二提交新增了一行");
    }

    @Test
    void captureNonGitDir_throwsMappedException() {
        // 回归：非仓库路径必须报 GIT_CAPTURE_FAILED(3)，且不能向上误采父目录的 .git。
        Path notARepo = tempDir.resolve("plain-dir");
        assertTrue(notARepo.toFile().mkdirs());
        GitCaptureService service = new GitCaptureService(new Fixture().mapper);

        GitfolioException ex = assertThrows(GitfolioException.class,
                () -> service.capture(notARepo.toString()));
        assertEquals(ErrorCode.GIT_CAPTURE_FAILED, ex.getErrorCode());
        assertEquals(3, ex.getExitCode());
    }

    @Test
    void captureEmptyRepo_returnsEmptyList() throws Exception {
        Path repoPath = tempDir.resolve("empty");
        try (Git git = Git.init().setDirectory(repoPath.toFile()).call()) {
            assertNotNull(git); // 建一个没有任何提交的仓库
        }

        GitCaptureService service = new GitCaptureService(new Fixture().mapper);
        List<CaptureRecord> added = service.capture(repoPath.toString());

        assertTrue(added.isEmpty());
    }
}
