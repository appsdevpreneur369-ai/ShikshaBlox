package com.shikshablox.modules.lms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shikshablox.platform.shared.web.ApiException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class QuizRulesTest {

  @Test
  void choicesAreTidiedAndCounted() {
    assertThat(QuizRules.choices(Arrays.asList(" a ", "", null, "b\nc")))
        .containsExactly("a", "b c");
    assertThatThrownBy(() -> QuizRules.choices(List.of("only"))).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> QuizRules.choices(null)).isInstanceOf(ApiException.class);
  }

  @Test
  void rightAnswersScoreTheirPoints() {
    var keys = List.of(new QuizRules.Key(2, 1), new QuizRules.Key(1, 3));
    assertThat(QuizRules.mark(keys, List.of(2, 2))).isEqualTo(new QuizRules.Mark(1, 4));
    assertThat(QuizRules.mark(keys, Arrays.asList(null, 1))).isEqualTo(new QuizRules.Mark(3, 4));
    assertThatThrownBy(() -> QuizRules.mark(keys, List.of(1))).isInstanceOf(ApiException.class);
  }
}
