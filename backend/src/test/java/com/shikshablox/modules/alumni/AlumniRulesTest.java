package com.shikshablox.modules.alumni;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AlumniRulesTest {

  @Test
  void oneNumberHoweverItIsTyped() {
    assertThat(AlumniService.dialled("+91 98765-43210")).isEqualTo("+919876543210");
    assertThatThrownBy(() -> AlumniService.dialled("1 - - 2")).hasMessageContaining("telephone");
  }

  @Test
  void spreadsheetFormulasAreNotRun() {
    assertThat(AlumniService.cell("=HYPERLINK(1)")).isEqualTo("'=HYPERLINK(1)");
    assertThat(AlumniService.cell("+91 98765 43210")).isEqualTo("+91 98765 43210");
    assertThat(AlumniService.cell("Pune, India")).isEqualTo("\"Pune, India\"");
    assertThat(AlumniService.cell(null)).isEmpty();
  }
}
