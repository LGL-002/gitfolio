package com.gitfolio.service;

import com.gitfolio.model.ManualNote;
import com.gitfolio.repository.ManualNoteMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 手动输入服务：保存用户补充的学习记录。
 * 写操作加 @Transactional（AGENTS.md 第 3 节）。
 */
@Service
public class ManualNoteService {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final ManualNoteMapper manualNoteMapper;

    public ManualNoteService(ManualNoteMapper manualNoteMapper) {
        this.manualNoteMapper = manualNoteMapper;
    }

    @Transactional
    public Long add(String content, String source) {
        ManualNote note = new ManualNote();
        note.setContent(content);
        note.setSource(source);
        note.setCreatedAt(LocalDateTime.now().format(TIME_FORMAT));
        manualNoteMapper.insert(note);
        return note.getId();
    }
}
