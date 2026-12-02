package com.gitfolio.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.gitfolio.model.ManualNote;
import com.gitfolio.repository.ManualNoteMapper;
import org.junit.jupiter.api.Test;

/** ManualNoteService 单元测试。 */
class ManualNoteServiceTest {

  @Test
  void add_setsFieldsAndInserts() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    doAnswer(
            inv -> {
              ManualNote note = inv.getArgument(0);
              assertEquals("学了空间索引", note.getContent());
              assertEquals("cli", note.getSource());
              assertNotNull(note.getCreatedAt());
              return 1;
            })
        .when(mapper)
        .insert(any(ManualNote.class));

    ManualNoteService service = new ManualNoteService(mapper);
    assertDoesNotThrow(() -> service.add("学了空间索引", "cli"));
    verify(mapper).insert(any(ManualNote.class));
  }
}
