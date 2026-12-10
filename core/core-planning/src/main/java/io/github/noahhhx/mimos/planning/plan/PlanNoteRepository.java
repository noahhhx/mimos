package io.github.noahhhx.mimos.planning.plan;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** JDBC persistence for plan notes. */
@Repository
public class PlanNoteRepository {

    private static final String SELECT = """
            select id, household_id, start_date, end_date, text, created_at
            from plan_note
            """;
    private static final String ORDER = " order by start_date, created_at, id";

    private static final RowMapper<PlanNote> MAPPER = (rs, i) -> new PlanNote(
            rs.getObject("id", UUID.class),
            rs.getObject("household_id", UUID.class),
            rs.getDate("start_date").toLocalDate(),
            rs.getDate("end_date").toLocalDate(),
            rs.getString("text"),
            rs.getTimestamp("created_at").toInstant());

    private final JdbcTemplate jdbc;

    public PlanNoteRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(PlanNote note) {
        jdbc.update(
                """
                insert into plan_note (id, household_id, start_date, end_date, text, created_at)
                values (?, ?, ?, ?, ?, ?)
                """,
                note.id(),
                note.householdId(),
                Date.valueOf(note.startDate()),
                Date.valueOf(note.endDate()),
                note.text(),
                Timestamp.from(note.createdAt()));
    }

    public Optional<PlanNote> find(UUID householdId, UUID noteId) {
        return jdbc.query(SELECT + " where household_id = ? and id = ?", MAPPER, householdId, noteId).stream()
                .findFirst();
    }

    /** The household's notes that share a day with {@code from} to {@code to}, both included. */
    public List<PlanNote> findOverlapping(UUID householdId, LocalDate from, LocalDate to) {
        return jdbc.query(
                SELECT + " where household_id = ? and start_date <= ? and end_date >= ?" + ORDER,
                MAPPER,
                householdId,
                Date.valueOf(to),
                Date.valueOf(from));
    }

    public List<PlanNote> findAll(UUID householdId) {
        return jdbc.query(SELECT + " where household_id = ?" + ORDER, MAPPER, householdId);
    }

    public void update(PlanNote note) {
        jdbc.update(
                "update plan_note set start_date = ?, end_date = ?, text = ? where id = ?",
                Date.valueOf(note.startDate()),
                Date.valueOf(note.endDate()),
                note.text(),
                note.id());
    }

    public void delete(UUID noteId) {
        jdbc.update("delete from plan_note where id = ?", noteId);
    }

    public boolean exists(UUID householdId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from plan_note where household_id = ?)", Boolean.class, householdId));
    }
}
