package com.shikshablox.platform.shared.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.support.CronExpression;

class JobRunnerTest {

  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
  private final AtomicInteger runs = new AtomicInteger();

  private JobRunner.Job fixed(Duration every) {
    return new JobRunner.Job("fixed", runs::incrementAndGet, every, null, null, null);
  }

  private JobRunner.Job cron(String expr, Instant last) {
    return new JobRunner.Job(
        "cron", runs::incrementAndGet, null, CronExpression.parse(expr), IST, last);
  }

  @Test
  void thirtySecondJob_runsOnEveryMinuteTick() {
    var job = fixed(Duration.ofSeconds(30));
    Instant t = Instant.parse("2026-12-06T10:00:00Z");
    for (int i = 0; i < 3; i++) {
      Instant now = t.plusSeconds(60L * i);
      assertThat(job.dueAt(now)).isTrue();
      assertThat(job.run(now)).isTrue();
    }
    assertThat(runs).hasValue(3);
  }

  @Test
  void sixtySecondJob_runsOnEveryTickEvenIfTheTickIsSlightlyEarly() {
    var job = fixed(Duration.ofSeconds(60));
    Instant t = Instant.parse("2026-12-06T10:00:00Z");
    job.run(t);
    assertThat(job.dueAt(t.plusSeconds(55))).isTrue();
  }

  @Test
  void fiveMinuteJob_waitsForItsInterval() {
    var job = fixed(Duration.ofMinutes(5));
    Instant t = Instant.parse("2026-12-06T10:00:00Z");
    job.run(t);
    assertThat(job.dueAt(t.plusSeconds(60))).isFalse();
    assertThat(job.dueAt(t.plusSeconds(240))).isFalse();
    assertThat(job.dueAt(t.plusSeconds(300))).isTrue();
  }

  @Test
  void dailyCron_runsOnceOnTheTickAfterItsTime() {
    Instant before = ZonedDateTime.of(2026, 12, 7, 7, 59, 10, 0, IST).toInstant();
    var job = cron("0 0 8 * * *", before);
    Instant t1 = ZonedDateTime.of(2026, 12, 7, 8, 0, 10, 0, IST).toInstant();
    assertThat(job.dueAt(t1)).isTrue();
    assertThat(job.dueAt(t1.plusSeconds(60))).isFalse();
    assertThat(job.dueAt(t1.plusSeconds(3600))).isFalse();
    Instant nextDay = t1.plus(Duration.ofDays(1));
    assertThat(job.dueAt(nextDay.minusSeconds(60))).isFalse();
    assertThat(job.dueAt(nextDay)).isTrue();
  }

  @Test
  void dailyCron_justBeforeAStart_isStillCaughtByTheLookback() {
    Instant start = ZonedDateTime.of(2026, 12, 7, 8, 0, 40, 0, IST).toInstant();
    var job = cron("0 0 8 * * *", start.minus(JobRunner.START_LOOKBACK));
    assertThat(job.dueAt(start)).isTrue();
  }

  @Test
  void failingJob_isReportedNotThrown_andRunsAgainNextTime() {
    var job =
        new JobRunner.Job(
            "boom",
            () -> {
              throw new IllegalStateException("x");
            },
            Duration.ofSeconds(60),
            null,
            null,
            null);
    Instant t = Instant.parse("2026-12-06T10:00:00Z");
    assertThat(job.run(t)).isFalse();
    assertThat(job.dueAt(t.plusSeconds(60))).isTrue();
  }
}
