package com.shikshablox.seed;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shikshablox.modules.website.ContentService;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
        spec.path("news").forEach(n -> used.add(n.path("image").asText()));
        assertThat(used).allSatisfy(f -> assertThat(spec.path("images").has(f)).as(f).isTrue());

        // Footer links point at pages the update creates or that every site has.
        spec.path("footerAdd")
            .forEach(l -> assertThat(spec.path("newPages").has(l.path("page").asText())).isTrue());
      }
    }
  }

  @Test
  void aRenamedStaffCardIsFoundBeforeAndAfterTheRename() throws Exception {
    JsonNode entry = json.readTree("{\"title\":\"Swamy\",\"renameFrom\":\"Ramesh\"}");
    ContentService.Item ramesh = card("Ramesh");
    ContentService.Item swamy = card("Swamy");

    assertThat(SchoolSiteUpdates.staffCard(List.of(card("Devi"), ramesh), entry)).isSameAs(ramesh);
    // A run that stopped half way must find the renamed card, not add a second one.
    assertThat(SchoolSiteUpdates.staffCard(List.of(ramesh, swamy), entry)).isSameAs(swamy);
    assertThat(SchoolSiteUpdates.staffCard(List.of(card("Devi")), entry)).isNull();
  }

  @Test
  void theDecemberUpdateAddsTheTeachersAndShowsFourPrayerPhotos() throws Exception {
    JsonNode spec = read("seed/moriah/updates/2026-12-11-teachers-prayer.json");

    assertThat(spec.path("staff"))
        .extracting(s -> s.path("title").asText())
        .containsExactly("Swamy", "Premalatha", "Hindi Teacher", "Science Teacher");
    JsonNode strip = spec.path("pages").path("home").path("insertAfter").path("stats").get(0);
    assertThat(strip.path("props").path("imageIds")).hasSize(4);
    assertThat(spec.path("albums").get(0).path("images")).hasSize(4);
  }

  @Test
  void theHomeChildrenUpdateNamesTheTeachersAndShowsThePhotosLarge() throws Exception {
    JsonNode spec = read("seed/moriah/updates/2026-12-14-home-children.json");

    assertThat(spec.path("staff"))
        .extracting(s -> s.path("renameFrom").asText() + " > " + s.path("title").asText())
        .containsExactly(
            "Swamy > Narasimha Swamy",
            "Hindi Teacher > Sri Lakshmi",
            "Science Teacher > Bhagya Lakshmi");
    assertThat(largePhotos(spec, "moriah-home", "about")).isEqualTo(spec.path("images").size());
    assertThat(largePhotos(spec, "home", "story")).isEqualTo(3);
    spec.path("images").forEach(i -> assertThat(i.path("students").asBoolean()).isTrue());
  }

  /** Counts the wide image blocks an update inserts after a block of a page. */
  private static long largePhotos(JsonNode spec, String page, String after) {
    long n = 0;
    for (JsonNode b : spec.path("pages").path(page).path("insertAfter").path(after)) {
      if ("image".equals(b.path("type").asText())) {
        assertThat(b.path("props").path("size").asText()).isEqualTo("wide");
        n++;
      }
    }
    return n;
  }

  private ContentService.Item card(String title) {
    return new ContentService.Item(
        UUID.randomUUID(),
        "staff",
        null,
        "PUBLISHED",
        json.createObjectNode().put("title", title),
        0,
        null,
        null,
        null);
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
