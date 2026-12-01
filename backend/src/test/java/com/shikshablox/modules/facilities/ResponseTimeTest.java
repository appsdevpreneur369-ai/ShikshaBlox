package com.shikshablox.modules.facilities;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shikshablox.platform.shared.web.ApiException;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class ResponseTimeTest {

  @Test
  void moreUrgentRepairsAreDueSooner() {
    assertThat(FacilityService.responseTime("URGENT")).isEqualTo(Duration.ofHours(4));
    assertThat(FacilityService.responseTime("HIGH"))
        .isLessThan(FacilityService.responseTime("NORMAL"));
    assertThat(FacilityService.responseTime("NORMAL"))
        .isLessThan(FacilityService.responseTime("LOW"));
    assertThatThrownBy(() -> FacilityService.responseTime("WHENEVER"))
        .isInstanceOf(ApiException.class);
  }
}
