package com.shikshablox.modules.assistant;

import java.util.List;

/**
 * Writes a draft from a request. An implementation that calls an outside service receives exactly
 * what {@link Request} holds and nothing more, so keep personal details out of it.
 */
interface AiProvider {

  /**
   * @param task what is wanted
   * @param points the person's own points, one per line
   * @param tone FRIENDLY or FORMAL
   * @param firstName a learner's first name, only for a report comment
   * @param evidence plain facts the draft may rest on
   */
  record Request(
      String task, List<String> points, String tone, String firstName, List<String> evidence) {}

  /** A short name recorded with each draft. */
  String name();

  String write(Request request);
}
