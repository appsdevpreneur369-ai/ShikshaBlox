package com.shikshablox.modules.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class TemplateWriterTest {

  private final TemplateWriter writer = new TemplateWriter();

  @Test
  void aNoticeKeepsEveryPoint() {
    String draft =
        writer.write(
            new AiProvider.Request(
                "NOTICE",
                List.of("school closes at noon on Friday", "bring lunch!"),
                "FRIENDLY",
                null,
                List.of()));
    assertThat(draft)
        .contains("- School closes at noon on Friday.")
        .contains("- Bring lunch!")
        .startsWith("NOTICE");
  }

  @Test
  void aReportCommentRestsOnTheEvidence() {
    String draft =
        writer.write(
            new AiProvider.Request(
                "REPORT_COMMENT",
                List.of(),
                "FORMAL",
                "Asha",
                List.of("Attendance over the last 90 days was 92%")));
    assertThat(draft).startsWith("Asha").contains("92%");
  }
}
