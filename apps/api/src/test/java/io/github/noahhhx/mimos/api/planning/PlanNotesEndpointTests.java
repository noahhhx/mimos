package io.github.noahhhx.mimos.api.planning;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.noahhhx.mimos.api.support.ApiIntegrationTestSupport;
import io.github.noahhhx.mimos.api.support.TestUser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Plan notes (ADR-0038): a note on one day or a run of days belongs to the
 * household, shows in every week it overlaps, and is validated on write.
 * Fresh users, so `test` and `test2` stay out of every household.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PlanNotesEndpointTests extends ApiIntegrationTestSupport {

    private static final String NOTES = "/api/v1/plan-notes";
    private static final String WEEK = "/api/v1/plans/2026-12-07";
    private static final String NEXT_WEEK = "/api/v1/plans/2026-12-14";
    private static final String WEEK_AFTER = "/api/v1/plans/2026-12-21";

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void aWeekWithoutNotesHasNone() {
        TestUser user = new TestUser(port, objectMapper, jdbc);

        assertThat(user.ok(HttpMethod.GET, WEEK, null).get("notes")).isEmpty();
    }

    @Test
    void aNoteDefaultsToOneDayAndIsTrimmed() {
        TestUser user = new TestUser(port, objectMapper, jdbc);

        JsonNode note = user.ok(
                HttpMethod.POST, NOTES, Map.of("text", "  Going to a restaurant!  ", "startDate", "2026-12-10"));

        assertThat(note.get("text").asText()).isEqualTo("Going to a restaurant!");
        assertThat(note.get("startDate").asText()).isEqualTo("2026-12-10");
        assertThat(note.get("endDate").asText()).isEqualTo("2026-12-10");
        assertThat(note.get("id").asText()).isNotBlank();
        assertThat(note.get("createdAt").asText()).isNotBlank();
        assertThat(texts(user.ok(HttpMethod.GET, WEEK, null).get("notes"))).containsExactly("Going to a restaurant!");
    }

    @Test
    void aNoteShowsInEveryWeekItOverlapsAndOrdersByStart() {
        TestUser user = new TestUser(port, objectMapper, jdbc);
        // Sat 12 Dec to Sat 19 Dec: crosses from the week of 7 Dec into 14 Dec.
        add(user, "Holiday in Spain", "2026-12-12", "2026-12-19");
        add(user, "Dentist", "2026-12-09");
        add(user, "Later", "2026-12-10");
        add(user, "Elsewhere", "2027-03-01");

        assertThat(texts(notes(user, WEEK))).containsExactly("Dentist", "Later", "Holiday in Spain");
        assertThat(texts(notes(user, NEXT_WEEK))).containsExactly("Holiday in Spain");
        assertThat(notes(user, WEEK_AFTER)).isEmpty();
        assertThat(texts(notes(user, "/api/v1/plans/2027-03-01"))).containsExactly("Elsewhere");
    }

    @Test
    void notesStartingTheSameDayKeepTheOrderTheyWereAdded() {
        TestUser user = new TestUser(port, objectMapper, jdbc);
        add(user, "First", "2026-12-10");
        add(user, "Second", "2026-12-10", "2026-12-11");

        assertThat(texts(notes(user, WEEK))).containsExactly("First", "Second");
    }

    @Test
    void aNoteCanBeChangedPiecewiseAndRemoved() {
        TestUser user = new TestUser(port, objectMapper, jdbc);
        JsonNode note = add(user, "Holiday", "2026-12-12", "2026-12-19");
        String uri = NOTES + "/" + note.get("id").asText();

        JsonNode renamed = user.ok(HttpMethod.PATCH, uri, Map.of("text", "Holiday in Spain"));
        assertThat(renamed.get("text").asText()).isEqualTo("Holiday in Spain");
        assertThat(renamed.get("startDate").asText()).isEqualTo("2026-12-12");
        assertThat(renamed.get("endDate").asText()).isEqualTo("2026-12-19");

        user.ok(HttpMethod.PATCH, uri, Map.of("endDate", "2026-12-13"));
        assertThat(notes(user, NEXT_WEEK)).isEmpty();

        JsonNode moved = user.ok(HttpMethod.PATCH, uri, Map.of("startDate", "2026-12-14", "endDate", "2026-12-15"));
        assertThat(moved.get("startDate").asText()).isEqualTo("2026-12-14");
        assertThat(texts(notes(user, NEXT_WEEK))).containsExactly("Holiday in Spain");
        assertThat(notes(user, WEEK)).isEmpty();

        assertThat(user.status(HttpMethod.DELETE, uri, null)).isEqualTo(204);
        assertThat(notes(user, NEXT_WEEK)).isEmpty();
        assertThat(user.status(HttpMethod.DELETE, uri, null)).isEqualTo(404);
    }

    @Test
    void membersOfAHouseholdShareItsNotesAndOthersCannotSeeOrChangeThem() {
        TestUser host = new TestUser(port, objectMapper, jdbc);
        TestUser member = new TestUser(port, objectMapper, jdbc);
        TestUser stranger = new TestUser(port, objectMapper, jdbc);
        member.join(host);
        JsonNode note = add(host, "Ours", "2026-12-10");
        String uri = NOTES + "/" + note.get("id").asText();

        assertThat(texts(notes(member, WEEK))).containsExactly("Ours");
        assertThat(member.status(HttpMethod.PATCH, uri, Map.of("text", "Edited by a member")))
                .isEqualTo(200);
        assertThat(notes(stranger, WEEK)).isEmpty();
        assertThat(stranger.status(HttpMethod.PATCH, uri, Map.of("text", "Mine now")))
                .isEqualTo(404);
        assertThat(stranger.status(HttpMethod.DELETE, uri, null)).isEqualTo(404);
        assertThat(texts(notes(host, WEEK))).containsExactly("Edited by a member");
    }

    @Test
    void invalidNotesAreRejected() {
        TestUser user = new TestUser(port, objectMapper, jdbc);

        assertThat(user.status(HttpMethod.POST, NOTES, Map.of("text", "   ", "startDate", "2026-12-10")))
                .as("blank text")
                .isEqualTo(400);
        assertThat(user.status(HttpMethod.POST, NOTES, Map.of("text", "x".repeat(201), "startDate", "2026-12-10")))
                .as("too long")
                .isEqualTo(400);
        assertThat(user.status(HttpMethod.POST, NOTES, Map.of("text", "x".repeat(200), "startDate", "2026-12-10")))
                .as("longest allowed")
                .isEqualTo(201);
        assertThat(user.status(HttpMethod.POST, NOTES, Map.of("startDate", "2026-12-10")))
                .as("no text")
                .isEqualTo(400);
        assertThat(user.status(HttpMethod.POST, NOTES, Map.of("text", "Hi")))
                .as("no start")
                .isEqualTo(400);
        assertThat(user.status(
                        HttpMethod.POST,
                        NOTES,
                        Map.of("text", "Backwards", "startDate", "2026-12-10", "endDate", "2026-12-09")))
                .as("end before start")
                .isEqualTo(400);
        assertThat(user.status(
                        HttpMethod.POST,
                        NOTES,
                        Map.of("text", "A year", "startDate", "2026-01-01", "endDate", "2027-01-02")))
                .as("366 days after the start")
                .isEqualTo(201);
        assertThat(user.status(
                        HttpMethod.POST,
                        NOTES,
                        Map.of("text", "Too long", "startDate", "2026-01-01", "endDate", "2027-01-03")))
                .as("367 days after the start")
                .isEqualTo(400);
        assertThat(user.status(HttpMethod.POST, NOTES, Map.of("text", "Bad", "startDate", "tomorrow")))
                .as("not a date")
                .isEqualTo(400);

        JsonNode note = add(user, "Fine", "2026-12-10", "2026-12-12");
        String uri = NOTES + "/" + note.get("id").asText();
        assertThat(user.status(HttpMethod.PATCH, uri, Map.of()))
                .as("empty patch")
                .isEqualTo(400);
        assertThat(user.status(HttpMethod.PATCH, uri, Map.of("text", " ")))
                .as("blank patch")
                .isEqualTo(400);
        assertThat(user.status(HttpMethod.PATCH, uri, Map.of("startDate", "2026-12-13")))
                .as("start moved past the end")
                .isEqualTo(400);
        assertThat(texts(notes(user, WEEK))).contains("Fine");
        assertThat(user.status(HttpMethod.PATCH, NOTES + "/00000000-0000-0000-0000-000000000000", Map.of("text", "x")))
                .isEqualTo(404);
    }

    private static JsonNode add(TestUser user, String text, String day) {
        return user.ok(HttpMethod.POST, NOTES, Map.of("text", text, "startDate", day));
    }

    private static JsonNode add(TestUser user, String text, String start, String end) {
        return user.ok(HttpMethod.POST, NOTES, Map.of("text", text, "startDate", start, "endDate", end));
    }

    private static JsonNode notes(TestUser user, String plan) {
        return user.ok(HttpMethod.GET, plan, null).get("notes");
    }

    private static List<String> texts(JsonNode notes) {
        List<String> texts = new ArrayList<>();
        notes.forEach(note -> texts.add(note.get("text").asText()));
        return texts;
    }
}
