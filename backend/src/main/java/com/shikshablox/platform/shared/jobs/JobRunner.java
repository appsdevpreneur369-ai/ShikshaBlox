package com.shikshablox.platform.shared.jobs;

import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;
import org.springframework.util.StringUtils;

/**
 * Finds every {@code @Scheduled} method of the application and runs the ones that are due when
 * {@link #tick(Instant)} is called. Fixed-delay jobs run when their delay has passed since their
 * last run; cron jobs run when their cron time fell between the previous tick and this one.
 *
 * <p>Nothing in the modules changes: they keep their {@code @Scheduled} annotations, which still
 * drive in-process timers when {@link SchedulingConfig} is active.
 */
@Component
class JobRunner implements SmartInitializingSingleton {

  private static final Logger log = LoggerFactory.getLogger(JobRunner.class);

  /** A cron time this close before the first tick after a start still counts (instance swap). */
  static final Duration START_LOOKBACK = Duration.ofSeconds(90);

  /** Fixed-delay jobs may run this much early, so a 60 s job runs on every 60 s tick. */
  static final Duration SLACK = Duration.ofSeconds(10);

  private final ApplicationContext context;
  private final List<Job> jobs = new ArrayList<>();
  private final ReentrantLock tickLock = new ReentrantLock();

  JobRunner(ApplicationContext context) {
    this.context = context;
  }

  @Override
  public void afterSingletonsInstantiated() {
    Instant start = Instant.now();
    for (String name : context.getBeanDefinitionNames()) {
      if (name.startsWith("scopedTarget.") || !context.isSingleton(name)) {
        continue;
      }
      Class<?> type = context.getType(name);
      if (type == null) {
        continue;
      }
      Class<?> user = ClassUtils.getUserClass(type);
      if (!user.getName().startsWith("com.shikshablox.")) {
        continue;
      }
      Map<Method, Scheduled> found =
          MethodIntrospector.selectMethods(
              user,
              (MethodIntrospector.MetadataLookup<Scheduled>)
                  m -> AnnotatedElementUtils.findMergedAnnotation(m, Scheduled.class));
      if (found.isEmpty()) {
        continue;
      }
      Object bean = context.getBean(name);
      found.forEach((method, s) -> jobs.add(Job.of(bean, method, s, start)));
    }
    log.info(
        "Job runner found {} scheduled jobs: {}",
        jobs.size(),
        jobs.stream().map(Job::name).toList());
  }

  List<String> names() {
    return jobs.stream().map(Job::name).toList();
  }

  /** Runs the due jobs one after another; returns their names. Skips if a tick is still running. */
  List<String> tick(Instant now) {
    if (!tickLock.tryLock()) {
      log.info("Job tick skipped: the previous tick is still running");
      return List.of();
    }
    try {
      List<String> ran = new ArrayList<>();
      for (Job job : jobs) {
        if (job.dueAt(now) && job.run(now)) {
          ran.add(job.name());
        }
      }
      return ran;
    } finally {
      tickLock.unlock();
    }
  }

  /** One {@code @Scheduled} method and when it last ran (or, for cron jobs, was last checked). */
  static final class Job {
    private final String name;
    private final Runnable action;
    private final Duration interval; // fixed delay / rate, or null for cron
    private final CronExpression cron;
    private final ZoneId zone;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile Instant last;

    Job(
        String name,
        Runnable action,
        Duration interval,
        CronExpression cron,
        ZoneId zone,
        Instant last) {
      this.name = name;
      this.action = action;
      this.interval = interval;
      this.cron = cron;
      this.zone = zone;
      this.last = last;
    }

    static Job of(Object bean, Method method, Scheduled s, Instant start) {
      Method invocable = AopUtils.selectInvocableMethod(method, bean.getClass());
      ReflectionUtils.makeAccessible(invocable);
      String name =
          ClassUtils.getUserClass(bean.getClass()).getSimpleName() + "." + method.getName();
      Runnable action = () -> ReflectionUtils.invokeMethod(invocable, bean);
      if (StringUtils.hasText(s.cron())) {
        ZoneId zone = StringUtils.hasText(s.zone()) ? ZoneId.of(s.zone()) : ZoneId.systemDefault();
        return new Job(
            name, action, null, CronExpression.parse(s.cron()), zone, start.minus(START_LOOKBACK));
      }
      long ms = s.fixedDelay() > 0 ? s.fixedDelay() : s.fixedRate();
      if (ms <= 0) {
        throw new IllegalStateException("Unsupported @Scheduled form on " + name);
      }
      return new Job(name, action, Duration.ofMillis(ms), null, null, null);
    }

    String name() {
      return name;
    }

    /** Due now? Cron jobs move their checkpoint forward whether or not they are due. */
    boolean dueAt(Instant now) {
      if (cron == null) {
        return last == null || !now.isBefore(last.plus(interval).minus(SLACK));
      }
      ZonedDateTime next = cron.next(last.atZone(zone));
      last = now;
      return next != null && !next.toInstant().isAfter(now);
    }

    boolean run(Instant now) {
      if (!running.compareAndSet(false, true)) {
        return false;
      }
      try {
        action.run();
        return true;
      } catch (RuntimeException e) {
        log.error("Scheduled job {} failed", name, e);
        return false;
      } finally {
        if (cron == null) {
          last = now;
        }
        running.set(false);
      }
    }
  }
}
