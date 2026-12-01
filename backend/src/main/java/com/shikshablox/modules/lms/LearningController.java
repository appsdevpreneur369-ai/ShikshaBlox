package com.shikshablox.modules.lms;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Studio API for course spaces (M23). */
@RestController
@RequestMapping("/api/admin/v1/learning")
@PreAuthorize("hasAuthority('lms:teach')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Learning")
class LearningController {

  private final LearningService learning;

  LearningController(LearningService learning) {
    this.learning = learning;
  }

  @GetMapping
  @Operation(operationId = "courses", summary = "My course spaces")
  LearningService.Overview overview() {
    return learning.overview();
  }

  @PostMapping("/courses")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addCourse", summary = "Open a course space")
  LearningService.Detail add(@RequestBody LearningService.CourseInput in) {
    return learning.save(null, in);
  }

  @GetMapping("/courses/{id}")
  @Operation(operationId = "course", summary = "Lessons, quizzes and progress")
  LearningService.Detail course(@PathVariable UUID id) {
    return learning.view(id);
  }

  @PutMapping("/courses/{id}")
  @Operation(operationId = "saveCourse", summary = "Change a course space")
  LearningService.Detail save(@PathVariable UUID id, @RequestBody LearningService.CourseInput in) {
    return learning.save(id, in);
  }

  @DeleteMapping("/courses/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "removeCourse", summary = "Remove a course without quiz attempts")
  void delete(@PathVariable UUID id) {
    learning.delete(id);
  }

  @PostMapping("/courses/{id}/lessons")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addLesson", summary = "Add a lesson")
  LearningService.Detail addLesson(
      @PathVariable UUID id, @RequestBody LearningService.LessonInput in) {
    return learning.saveLesson(id, null, in);
  }

  @PutMapping("/courses/{id}/lessons/{lessonId}")
  @Operation(operationId = "saveLesson", summary = "Change a lesson")
  LearningService.Detail saveLesson(
      @PathVariable UUID id,
      @PathVariable UUID lessonId,
      @RequestBody LearningService.LessonInput in) {
    return learning.saveLesson(id, lessonId, in);
  }

  @DeleteMapping("/courses/{id}/lessons/{lessonId}")
  @Operation(operationId = "removeLesson", summary = "Remove a lesson")
  LearningService.Detail removeLesson(@PathVariable UUID id, @PathVariable UUID lessonId) {
    return learning.removeLesson(id, lessonId);
  }

  @PostMapping("/courses/{id}/quizzes")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addQuiz", summary = "Add a quiz")
  LearningService.Detail addQuiz(@PathVariable UUID id, @RequestBody LearningService.QuizInput in) {
    return learning.saveQuiz(id, null, in);
  }

  @PutMapping("/courses/{id}/quizzes/{quizId}")
  @Operation(operationId = "saveQuiz", summary = "Change or publish a quiz")
  LearningService.Detail saveQuiz(
      @PathVariable UUID id, @PathVariable UUID quizId, @RequestBody LearningService.QuizInput in) {
    return learning.saveQuiz(id, quizId, in);
  }

  @PostMapping("/courses/{id}/quizzes/{quizId}/questions")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addQuestion", summary = "Add a question")
  LearningService.Detail addQuestion(
      @PathVariable UUID id,
      @PathVariable UUID quizId,
      @RequestBody LearningService.QuestionInput in) {
    return learning.addQuestion(id, quizId, in);
  }

  @DeleteMapping("/courses/{id}/quizzes/{quizId}/questions/{questionId}")
  @Operation(operationId = "removeQuestion", summary = "Remove a question")
  LearningService.Detail removeQuestion(
      @PathVariable UUID id, @PathVariable UUID quizId, @PathVariable UUID questionId) {
    return learning.removeQuestion(id, quizId, questionId);
  }
}
