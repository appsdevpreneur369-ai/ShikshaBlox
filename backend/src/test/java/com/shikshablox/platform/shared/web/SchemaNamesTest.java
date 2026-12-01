package com.shikshablox.platform.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;

class SchemaNamesTest {

  @Test
  void noTwoRecordsShareASchemaName() throws Exception {
    var names = new SchemaNames();
    Map<String, List<String>> byName =
        records().stream()
            // Records declared inside a method never appear in the API.
            .filter(type -> !type.isLocalClass())
            .collect(
                Collectors.groupingBy(
                    names::getNameOfClass,
                    Collectors.mapping(Class::getName, Collectors.toList())));
    assertThat(byName).hasSizeGreaterThan(100);
    assertThat(byName.entrySet().stream().filter(e -> e.getValue().size() > 1))
        .as("records that would overwrite each other in the API document")
        .isEmpty();
  }

  private static List<Class<?>> records() throws IOException, ClassNotFoundException {
    var resources = new PathMatchingResourcePatternResolver();
    var reader = new CachingMetadataReaderFactory(resources);
    List<Class<?>> found = new ArrayList<>();
    for (var resource : resources.getResources("classpath*:com/shikshablox/**/*.class")) {
      // Test classes are not part of the API.
      if (resource.getURL().toString().contains("test-classes")) {
        continue;
      }
      var metadata = reader.getMetadataReader(resource).getClassMetadata();
      if ("java.lang.Record".equals(metadata.getSuperClassName())) {
        found.add(
            Class.forName(metadata.getClassName(), false, SchemaNamesTest.class.getClassLoader()));
      }
    }
    return found;
  }
}
