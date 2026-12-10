package io.github.noahhhx.mimos.planning.plan;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.IdGenerator;

/**
 * Plan notes (ADR-0038): household data that any member may change. A
 * note's days are not bound to a week, so reading a week asks for the notes
 * that overlap it. Another household's note is a 404; a note that breaks
 * the limits is an {@link IllegalArgumentException} (400).
 */
@Service
@Transactional
public class PlanNoteService {

    public static final int MAX_TEXT_LENGTH = 200;

    /** The most days a note's end may lie after its start. */
    public static final int MAX_SPAN_DAYS = 366;

    private final PlanNoteRepository notes;
    private final Clock clock;
    private final IdGenerator ids;

    public PlanNoteService(PlanNoteRepository notes, Clock clock, IdGenerator ids) {
        this.notes = notes;
        this.clock = clock;
        this.ids = ids;
    }

    /** The household's notes that share a day with {@code from} to {@code to}, by start then creation. */
    @Transactional(readOnly = true)
    public List<PlanNote> overlapping(UUID householdId, LocalDate from, LocalDate to) {
        return notes.findOverlapping(householdId, from, to);
    }

    /** Every note the household has, by start then creation. */
    @Transactional(readOnly = true)
    public List<PlanNote> all(UUID householdId) {
        return notes.findAll(householdId);
    }

    @Transactional(readOnly = true)
    public boolean hasAny(UUID householdId) {
        return notes.exists(householdId);
    }

    /** Adds a note; a null {@code endDate} makes it a single day. */
    public PlanNote add(UUID householdId, String text, LocalDate startDate, @Nullable LocalDate endDate) {
        return restore(householdId, text, startDate, endDate, clock.instant());
    }

    public PlanNote restore(
            UUID householdId, String text, LocalDate startDate, @Nullable LocalDate endDate, Instant createdAt) {
        PlanNote note = validated(new PlanNote(
                ids.generateId(), householdId, startDate, endDate == null ? startDate : endDate, text, createdAt));
        notes.insert(note);
        return note;
    }

    /** Changes any of the text and the days; null keeps that part. */
    public PlanNote update(
            UUID householdId,
            UUID noteId,
            @Nullable String text,
            @Nullable LocalDate startDate,
            @Nullable LocalDate endDate) {
        PlanNote current = require(householdId, noteId);
        PlanNote changed = validated(new PlanNote(
                current.id(),
                householdId,
                startDate == null ? current.startDate() : startDate,
                endDate == null ? current.endDate() : endDate,
                text == null ? current.text() : text,
                current.createdAt()));
        notes.update(changed);
        return changed;
    }

    public void remove(UUID householdId, UUID noteId) {
        require(householdId, noteId);
        notes.delete(noteId);
    }

    private PlanNote require(UUID householdId, UUID noteId) {
        return notes.find(householdId, noteId)
                .orElseThrow(() -> new NoSuchElementException("plan note not found: " + noteId));
    }

    private static PlanNote validated(PlanNote note) {
        String text = note.text().strip();
        if (text.isEmpty() || text.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("text must be 1 to " + MAX_TEXT_LENGTH + " characters");
        }
        if (note.endDate().isBefore(note.startDate())) {
            throw new IllegalArgumentException("endDate must not be before startDate");
        }
        if (ChronoUnit.DAYS.between(note.startDate(), note.endDate()) > MAX_SPAN_DAYS) {
            throw new IllegalArgumentException("endDate must be at most " + MAX_SPAN_DAYS + " days after startDate");
        }
        return new PlanNote(note.id(), note.householdId(), note.startDate(), note.endDate(), text, note.createdAt());
    }
}
