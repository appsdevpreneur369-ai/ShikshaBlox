package com.shikshablox.modules.lms;

import com.shikshablox.platform.shared.web.ApiException;
import java.util.List;
import java.util.stream.Collectors;

/** Marking and question checks, free of the database. */
final class QuizRules {

  record Key(int correct, int points) {}

  record Mark(int score, int outOf) {}

  private QuizRules() {}

  /** Options as given, trimmed, blank ones dropped: from two to six of them. */
  static List<String> choices(List<String> given) {
    List<String> out =
        given == null
            ? List.of()
            : given.stream()
                .filter(c -> c != null && !c.isBlank())
                .map(c -> c.replaceAll("[\\r\\n]+", " ").trim())
                .collect(Collectors.toList());
    if (out.size() < 2 || out.size() > 6 || out.stream().anyMatch(c -> c.length() > 160)) {
      throw ApiException.badRequest(
          "invalid_value", "Give from two to six choices of at most 160 characters.");
    }
    return out;
  }

  /** One mark per question: the chosen option number, or 0 when left unanswered. */
  static Mark mark(List<Key> keys, List<Integer> answers) {
    if (answers == null || answers.size() != keys.size()) {
      throw ApiException.badRequest("invalid_value", "Answer sheet does not match the quiz.");
    }
    int score = 0;
    int total = 0;
    for (int i = 0; i < keys.size(); i++) {
      total += keys.get(i).points();
      Integer a = answers.get(i);
      if (a != null && a == keys.get(i).correct()) {
        score += keys.get(i).points();
      }
    }
    return new Mark(score, total);
  }
}
