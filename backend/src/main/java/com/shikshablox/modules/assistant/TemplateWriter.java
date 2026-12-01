package com.shikshablox.modules.assistant;

import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * The built-in test writer: it arranges the person's own points into a template. It is not an AI
 * and sends nothing anywhere; it stands in until the school chooses an AI provider.
 */
@Component
class TemplateWriter implements AiProvider {

  @Override
  public String name() {
    return "built-in test writer";
  }

  private static String sentence(String point) {
    String t = point.trim();
    String capital = Character.toUpperCase(t.charAt(0)) + t.substring(1);
    return capital.matches("(?s).*[.!?]$") ? capital : capital + ".";
  }

  private static String sentences(List<String> points) {
    return points.stream().map(TemplateWriter::sentence).collect(Collectors.joining(" "));
  }

  private static String bullets(List<String> points) {
    return points.stream().map(p -> "- " + sentence(p)).collect(Collectors.joining("\n"));
  }

  @Override
  public String write(Request r) {
    boolean formal = "FORMAL".equals(r.tone());
    return switch (r.task()) {
      case "NOTICE" ->
          "NOTICE\n\n"
              + (formal ? "All parents and students are informed as follows:" : "Dear families,")
              + "\n\n"
              + bullets(r.points())
              + "\n\n"
              + (formal ? "By order,\nThe Principal" : "Thank you,\nThe school");
      case "PARENT_MESSAGE" ->
          (formal ? "Dear Parent or Guardian,\n\n" : "Hello,\n\n")
              + sentences(r.points())
              + "\n\n"
              + (formal
                  ? "Please contact the school office with any question.\n\nYours sincerely,"
                  : "Do tell us if you have any question.\n\nWarm regards,");
      case "REPORT_COMMENT" -> {
        String name = r.firstName();
        String facts = r.evidence().isEmpty() ? "" : " " + sentences(r.evidence());
        yield name
            + " has been part of the class this term."
            + facts
            + (r.points().isEmpty() ? "" : " " + sentences(r.points()))
            + " With steady effort, "
            + name
            + " can build on this next term.";
      }
      case "LESSON_OUTLINE" ->
          "LESSON OUTLINE\n\nTopic: "
              + r.points().get(0).trim()
              + "\n\n1. Opening (5 minutes): ask what the class already knows.\n"
              + "2. Teaching (15 minutes):\n"
              + bullets(
                  r.points().size() > 1
                      ? r.points().subList(1, r.points().size())
                      : List.of("explain the main idea with one example"))
              + "\n3. Practice (15 minutes): pairs work on two tasks.\n"
              + "4. Check (5 minutes): each learner writes one thing learnt and one question.";
      default -> throw new IllegalArgumentException(r.task());
    };
  }
}
