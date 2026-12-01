package com.gitfolio.service;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.repository.CaptureRecordMapper;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.diff.DiffEntry;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.diff.Edit;
import org.eclipse.jgit.diff.EditList;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.RepositoryCache;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.treewalk.AbstractTreeIterator;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.eclipse.jgit.treewalk.EmptyTreeIterator;
import org.eclipse.jgit.util.io.DisabledOutputStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Git 采集服务：读取仓库提交历史，统计每次提交的变更文件与增删行数，写入 SQLite。
 *
 * 增量策略（为什么这样设计）：
 * 1. 先从库里读出该仓库已采集的 commit hash 集合；
 * 2. 从 HEAD 沿 first-parent 往回遍历，遇到已采集的 hash 就停止——避免重复采集历史提交；
 * 3. 首次提交无父节点，用空树做 diff，才能统计出"全新文件"的增行。
 *
 * 异常不在此吞掉：JGit IO / API 异常统一包装成运行时异常向外抛，由上层统一处理（AGENTS.md 第 3 节）。
 */
@Service
public class GitCaptureService {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final CaptureRecordMapper captureRecordMapper;

    public GitCaptureService(CaptureRecordMapper captureRecordMapper) {
        this.captureRecordMapper = captureRecordMapper;
    }

    /**
     * 采集一个仓库的未记录提交。
     *
     * @param repoPath 仓库根目录（由 CLI 的 --repo 参数传入，不硬编码）
     * @return 本次新增的采集记录列表
     */
    @Transactional
    public List<CaptureRecord> capture(String repoPath) {
        Path repoDir = Path.of(repoPath).toAbsolutePath().normalize();
        String normalizedRepo = repoDir.toString();

        // 前置校验（为什么放在打开仓库之前）：
        // 1) FileRepositoryBuilder.findGitDir 会逐级向上搜索父目录的 .git，传一个非仓库目录可能
        //    误采到父仓库，采错对象且数据无法区分；
        // 2) 路径不存在时 JGit 抛 IllegalArgumentException（非 IOException），不在此拦截就会
        //    绕过错误码体系退化成 UNKNOWN(1)。统一转成 GIT_CAPTURE_FAILED(3)（ADR-0007）。
        //
        // 判定方式：worktree 根目录含 .git（普通仓库是目录，worktree/submodule 是文件），
        // 或目录本身就是 bare gitdir。注意不能用 isGitRepository(repoDir) 判 worktree——
        // 它检查的是 gitdir 结构（HEAD/objects/refs），worktree 根目录不含这些。
        boolean hasGitDir = Files.exists(repoDir.resolve(Constants.DOT_GIT));
        boolean isBareRepo = RepositoryCache.FileKey.isGitRepository(repoDir.toFile(), FS.DETECTED);
        if (!Files.isDirectory(repoDir) || !(hasGitDir || isBareRepo)) {
            throw new GitfolioException(ErrorCode.GIT_CAPTURE_FAILED,
                    "目标路径不是 Git 仓库: " + normalizedRepo);
        }

        Set<String> capturedHashes = new HashSet<>(captureRecordMapper.findCapturedHashes(normalizedRepo));

        List<CaptureRecord> added = new ArrayList<>();
        try (Repository repository = new FileRepositoryBuilder().findGitDir(repoDir.toFile()).build();
             RevWalk revWalk = new RevWalk(repository)) {

            ObjectId head = repository.resolve(Constants.HEAD);
            if (head == null) {
                // 空仓库（尚无提交）：没有可采集内容，正常返回空列表。
                return added;
            }

            // 沿 first-parent 回溯，收集尚未采集的提交。
            List<RevCommit> pending = new ArrayList<>();
            RevCommit commit = revWalk.parseCommit(head);
            while (commit != null) {
                if (capturedHashes.contains(commit.name())) {
                    break; // 断点：更早的提交此前已采集过
                }
                pending.add(commit);
                if (commit.getParentCount() == 0) {
                    break; // 到达根提交
                }
                commit = revWalk.parseCommit(commit.getParent(0));
            }

            // 按时间正序写库，周报按提交顺序展示更自然。
            Collections.reverse(pending);
            for (RevCommit revCommit : pending) {
                CaptureRecord record = toRecord(repository, revWalk, normalizedRepo, revCommit);
                captureRecordMapper.insert(record);
                added.add(record);
            }
        } catch (IOException | org.eclipse.jgit.api.errors.GitAPIException e) {
            // 统一包装成带错误码的业务异常向外抛，不在服务层吞异常（ADR-0007）。
            throw new GitfolioException(ErrorCode.GIT_CAPTURE_FAILED,
                    "采集 Git 仓库失败: " + normalizedRepo, e);
        }
        return added;
    }

    /**
     * 把一个 RevCommit 转成采集记录：diff 其父树与当前树，统计变更文件数与增删行数。
     */
    private CaptureRecord toRecord(Repository repository, RevWalk revWalk, String repoPath, RevCommit commit)
            throws IOException, org.eclipse.jgit.api.errors.GitAPIException {
        AbstractTreeIterator oldTree = commit.getParentCount() > 0
                ? prepareTreeParser(revWalk, commit.getParent(0))
                : new EmptyTreeIterator(); // 首提交：与空树比较
        AbstractTreeIterator newTree = prepareTreeParser(revWalk, commit);

        int filesChanged;
        int insertions = 0;
        int deletions = 0;

        try (Git git = new Git(repository);
             DiffFormatter formatter = new DiffFormatter(DisabledOutputStream.INSTANCE)) {
            formatter.setRepository(repository);
            List<DiffEntry> diffs = git.diff().setOldTree(oldTree).setNewTree(newTree).call();
            filesChanged = diffs.size();

            // DiffEntry 只给出文件级变更；行级增删要从 EditList 累加，周报才有"改了多少行"的信息量。
            for (DiffEntry diff : diffs) {
                EditList edits = formatter.toFileHeader(diff).toEditList();
                for (Edit edit : edits) {
                    insertions += edit.getEndB() - edit.getBeginB(); // 新文件侧 = 增行
                    deletions += edit.getEndA() - edit.getBeginA();  // 旧文件侧 = 删行
                }
            }
        }

        CaptureRecord record = new CaptureRecord();
        record.setRepoPath(repoPath);
        record.setCommitHash(commit.name());
        record.setParentHash(commit.getParentCount() > 0 ? commit.getParent(0).name() : null);
        record.setAuthor(commit.getAuthorIdent().getName());
        record.setMessage(commit.getFullMessage().trim());
        record.setFilesChanged(filesChanged);
        record.setInsertions(insertions);
        record.setDeletions(deletions);
        record.setCapturedAt(LocalDateTime.now().format(TIME_FORMAT));
        return record;
    }

    /**
     * 构造某提交树对应的 tree iterator，供 JGit diff 使用。
     */
    private AbstractTreeIterator prepareTreeParser(RevWalk revWalk, RevCommit commit) throws IOException {
        CanonicalTreeParser parser = new CanonicalTreeParser();
        parser.reset(revWalk.getObjectReader(), commit.getTree());
        return parser;
    }
}
