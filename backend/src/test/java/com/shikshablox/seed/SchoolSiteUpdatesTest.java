package com.shikshablox.seed;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class SchoolSiteUpdatesTest {

  private final ObjectMapper json = new ObjectMapper();

  @Test
  void everyUpdateFileIsComplete() throws Exception {
    for (Map.Entry<String, List<String>> school : SchoolSiteUpdates.UPDATES.entrySet()) {
      for (String id : school.getValue()) {
        String base = "seed/" + school.getKey() + "/updates/";
        JsonNode spec = read(base + id + ".json");
        assertThat(spec.path("id").asText()).isEqualTo(id);

        // Every photo listed is in the folder, and every photo used is listed.
        spec.path("images")
            .fieldNames()
            .forEachRemaining(
                f -> assertThat(new ClassPathResource(base + f).exists()).as(f).isTrue());
        List<String> used = new ArrayList<>();
        collect(spec.path("pages"), used);
        collect(spec.path("newPages"), used);
        spec.path("albums").forEach(a -> a.path("images").forEach(n -> used.add(n.asText())));
        spec.path("staff")
            .forEach(st -> {
              if (st.hasNonNull("image")) used.add(st.path("image").asText());
            });
        assertThat(used).allSatisfy(f -> assertThat(spec.path("images").has(f)).as(f).isTrue());

        // Footer links point at pages the update creates or that every site has.
        spec.path("footerAdd")
            .forEach(l -> assertThat(spec.path("newPages").has(l.path("page").asText())).isTrue());
      }
    }
  }

  private static void collect(JsonNode node, List<String> out) {
    if (node.isTextual() && node.asText().startsWith("@img:")) {
      out.add(node.asText().substring(5));
    }
    node.forEach(n -> collect(n, out));
  }

  private JsonNode read(String name) throws Exception {
    try (InputStream in = new ClassPathResource(name).getInputStream()) {
      return json.readTree(in);
    }
  }
}
