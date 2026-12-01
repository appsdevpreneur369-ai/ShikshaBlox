package com.shikshablox.modules.guidance;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The interest survey and the steps of an application. The survey is a conversation starter written
 * for this product, not a validated psychometric test.
 */
final class GuidanceRules {

  record Area(String code, String name, int score) {}

  private static final List<String[]> AREAS =
      List.of(
          new String[] {"PRACTICAL", "Making and fixing"},
          new String[] {"INVESTIGATIVE", "Finding out"},
          new String[] {"CREATIVE", "Creating"},
          new String[] {"HELPING", "Helping people"},
          new String[] {"LEADING", "Leading and persuading"},
          new String[] {"ORGANISING", "Organising"});

  /** Three statements for each area, in the order of the areas, repeated three times. */
  static final List<String> STATEMENTS =
      List.of(
          "I like building or repairing things with my hands.",
          "I like working out why something happens.",
          "I like drawing, writing, music or design.",
          "I like explaining things to someone who is stuck.",
          "I like persuading others about an idea.",
          "I like sorting information so that it is easy to use.",
          "I enjoy using tools, machines or equipment.",
          "I enjoy experiments, puzzles or research.",
          "I enjoy inventing my own way of showing something.",
          "I enjoy looking after people or listening to them.",
          "I enjoy organising a team towards a goal.",
          "I enjoy planning carefully and keeping records.",
          "I would like work where I can see what I have made.",
          "I would like work that asks hard questions.",
          "I would like work where imagination matters.",
          "I would like work that improves people's lives.",
          "I would like to start or run something.",
          "I would like work with clear methods and accuracy.");

  private static final Map<String, Set<String>> NEXT =
      Map.of(
          "SHORTLISTED", Set.of("APPLYING", "WITHDRAWN"),
          "APPLYING", Set.of("SUBMITTED", "WITHDRAWN"),
          "SUBMITTED",
              Set.of("OFFER", "CONDITIONAL", "WAITLISTED", "REJECTED", "APPLYING", "WITHDRAWN"),
          "WAITLISTED", Set.of("OFFER", "CONDITIONAL", "REJECTED", "WITHDRAWN"),
          "CONDITIONAL", Set.of("OFFER", "ACCEPTED", "DECLINED", "REJECTED", "WITHDRAWN"),
          "OFFER", Set.of("ACCEPTED", "DECLINED", "WITHDRAWN"),
          "ACCEPTED", Set.of("DECLINED", "REJECTED", "WITHDRAWN"),
          "DECLINED", Set.of("OFFER", "CONDITIONAL"),
          "REJECTED", Set.of("OFFER", "CONDITIONAL"),
          "WITHDRAWN", Set.of("SHORTLISTED"));

  private GuidanceRules() {}

  static boolean mayMove(String from, String to) {
    return NEXT.getOrDefault(from, Set.of()).contains(to);
  }

  static Set<String> statuses() {
    return NEXT.keySet();
  }

  static boolean complete(List<Integer> answers) {
    return answers != null
        && answers.size() == STATEMENTS.size()
        && answers.stream().allMatch(a -> a != null && a >= 1 && a <= 5);
  }

  /** Every area with its score out of 15, strongest first; ties keep the usual order. */
  static List<Area> score(List<Integer> answers) {
    if (!complete(answers)) {
      return List.of();
    }
    List<Area> out = new ArrayList<>();
    for (int a = 0; a < AREAS.size(); a++) {
      int sum = 0;
      for (int i = a; i < answers.size(); i += AREAS.size()) {
        sum += answers.get(i);
      }
      out.add(new Area(AREAS.get(a)[0], AREAS.get(a)[1], sum));
    }
    out.sort(Comparator.comparingInt(Area::score).reversed());
    return out;
  }
}
