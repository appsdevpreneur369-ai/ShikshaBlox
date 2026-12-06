package com.shikshablox.platform.shared.jobs;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Runs the {@code @Scheduled} jobs on in-process timers (the default, used locally and in tests).
 *
 * <p>On Cloud Run with CPU allocated only during requests, timers do not run between requests, so
 * there {@code SB_JOBS_IN_PROCESS=false} switches them off and Cloud Scheduler calls {@link
 * JobTickController} once a minute instead. The jobs themselves are the same either way.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(
    prefix = "shikshablox.jobs",
    name = "in-process",
    havingValue = "true",
    matchIfMissing = true)
class SchedulingConfig {}
