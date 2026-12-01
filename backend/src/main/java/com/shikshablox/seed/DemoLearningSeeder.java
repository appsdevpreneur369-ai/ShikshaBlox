package com.shikshablox.seed;

import com.shikshablox.modules.lms.LearningService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * A sample course space for the fictional Greenfield Demo School, which takes M23 as an add-on.
 * Runs once. Demo data only.
 */
@Component
@Order(68)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoLearningSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoLearningSeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final LearningService learning;
  private final JdbcClient jdbc;

  DemoLearningSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      LearningService learning,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.learning = learning;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "LMS");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from lms_course").query(Long.class).single() > 0) {
              return null;
            }
            DemoActing.asManager("lms:manage", this::seed);
            log.info("Seeded sample course for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo learning seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    UUID section =
        jdbc.sql(
                "select c.id from class_section c join sis_settings y on y.current_year = c.academic_year where c.grade = 'Class 3' order by c.section limit 1")
            .query(UUID.class)
            .optional()
            .orElse(null);
    if (section == null) {
      return;
    }
    UUID course =
        learning
            .save(
                null,
                new LearningService.CourseInput(
                    section,
                    "Environmental Studies",
                    "Plants around us",
                    "Parts of a plant and what they do.",
                    true))
            .course()
            .id();
    jdbc.sql("select id from app_user where email = 'teacher@greenfield.test'")
        .query(UUID.class)
        .optional()
        .ifPresent(t ->
            jdbc.sql("update lms_course set teacher_user_id = ? where id = ?")
                .params(t, course)
                .update());
    learning.saveLesson(
        course,
        null,
        new LearningService.LessonInput(
            "READING",
            "Parts of a plant",
            "Look at a plant at home. Find the root, stem, leaf and flower.",
            null,
            null,
            true));
    UUID quiz =
        learning
            .saveQuiz(
                course,
                null,
                new LearningService.QuizInput("Check what you know", null, null, 2, false))
            .quizzes()
            .get(0)
            .id();
    learning.addQuestion(
        course,
        quiz,
        new LearningService.QuestionInput(
            "Which part of a plant takes in water?", List.of("Leaf", "Root", "Flower"), 2, 1));
    learning.addQuestion(
        course,
        quiz,
        new LearningService.QuestionInput(
            "Where is most food made?", List.of("Leaf", "Root", "Seed"), 1, 1));
    learning.saveQuiz(
        course, quiz, new LearningService.QuizInput("Check what you know", null, null, 2, true));
  }
}
