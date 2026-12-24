package io.github.noahhhx.mimos.planning.plan;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * JDBC persistence for meal plans and their entries. Titles are not
 * stored here — core-planning resolves them through core-recipes'
 * public interface (ADR-0001) — so entries keep only the recipe id, or
 * the planned food's slug and unit (ADR-0026).
 */
@Repository
public class MealPlanRepository {

    private static final String SELECT_ENTRIES = """
            select e.id, e.entry_date, e.meal_type, e.recipe_id, e.food_slug, e.food_unit, e.servings,
                   array(select d.profile_id from meal_plan_entry_diner d where d.entry_id = e.id) as diners,
                   array(select o.option_id from meal_plan_entry_option o where o.entry_id = e.id) as options
            from meal_plan_entry e
            join meal_plan p on p.id = e.meal_plan_id
            where p.household_id = ? and %s
            order by e.entry_date,
                     case e.meal_type
                         when 'BREAKFAST' then 0
                         when 'LUNCH' then 1
                         when 'DINNER' then 2
                         when 'SNACK' then 3
                     end,
                     e.created_at,
                     e.id
            """;
    private static final String SELECT_WEEK_ENTRIES = SELECT_ENTRIES.formatted("p.start_date = ?");
    // A plan's Monday is at most six days before its entries; bounding it lets the plan index narrow the read.
    private static final String SELECT_ENTRIES_BETWEEN =
            SELECT_ENTRIES.formatted("p.start_date between ? and ? and e.entry_date between ? and ?");

    private final JdbcTemplate jdbc;

    public MealPlanRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Returns the plan id for the owner's week, creating the (empty) plan if absent. */
    public UUID ensurePlan(UUID ownerId, LocalDate startDate) {
        jdbc.update("""
                insert into meal_plan (household_id, start_date)
                values (?, ?)
                on conflict (household_id, start_date) do nothing
                """, ownerId, Date.valueOf(startDate));
        return java.util.Objects.requireNonNull(
                jdbc.queryForObject(
                        "select id from meal_plan where household_id = ? and start_date = ?",
                        UUID.class,
                        ownerId,
                        Date.valueOf(startDate)),
                "plan row must exist after ensure");
    }

    /** Inserts an entry, its diners, and the options it is planned with. */
    public void insertEntry(UUID planId, PlannedMealInput entry) {
        UUID recipeId = null;
        String foodSlug = null;
        String foodUnit = null;
        switch (entry.item()) {
            case PlannedItem.Recipe recipe -> recipeId = recipe.recipeId();
            case PlannedItem.Food food -> {
                foodSlug = food.catalogSlug();
                foodUnit = food.unit();
            }
        }
        jdbc.update(
                """
                insert into meal_plan_entry (id, meal_plan_id, entry_date, meal_type, recipe_id, food_slug, food_unit, servings)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                entry.id(),
                planId,
                Date.valueOf(entry.date()),
                entry.mealType().name(),
                recipeId,
                foodSlug,
                foodUnit,
                entry.amount());
        insertDiners(entry.id(), entry.dinerProfileIds());
        if (entry.item() instanceof PlannedItem.Recipe recipe) {
            insertOptions(entry.id(), recipe.optionIds());
        }
    }

    public void updateServings(UUID entryId, double servings) {
        jdbc.update("update meal_plan_entry set servings = ? where id = ?", servings, entryId);
    }

    /** Replaces who eats the entry. */
    public void replaceDiners(UUID entryId, Set<UUID> dinerProfileIds) {
        jdbc.update("delete from meal_plan_entry_diner where entry_id = ?", entryId);
        insertDiners(entryId, dinerProfileIds);
    }

    /** Replaces the options the entry's recipe is planned with. */
    public void replaceOptions(UUID entryId, Set<UUID> optionIds) {
        jdbc.update("delete from meal_plan_entry_option where entry_id = ?", entryId);
        insertOptions(entryId, optionIds);
    }

    private void insertOptions(UUID entryId, Set<UUID> optionIds) {
        jdbc.batchUpdate(
                "insert into meal_plan_entry_option (entry_id, option_id) values (?, ?)",
                optionIds.stream()
                        .map(optionId -> new Object[] {entryId, optionId})
                        .toList());
    }

    private void insertDiners(UUID entryId, Set<UUID> dinerProfileIds) {
        jdbc.batchUpdate(
                "insert into meal_plan_entry_diner (entry_id, profile_id) values (?, ?)",
                dinerProfileIds.stream()
                        .map(profileId -> new Object[] {entryId, profileId})
                        .toList());
    }

    public void deleteEntry(UUID entryId) {
        jdbc.update("delete from meal_plan_entry where id = ?", entryId);
    }

    /** The week's raw entries (used by the shopping list and logging services). */
    public List<PlannedMealInput> loadEntryInputs(UUID ownerId, LocalDate startDate) {
        return jdbc.query(SELECT_WEEK_ENTRIES, ENTRY_INPUT_MAPPER, ownerId, Date.valueOf(startDate)).stream()
                .toList();
    }

    /** The owner's raw entries dated from {@code from} to {@code to}, both included, in display order. */
    public List<PlannedMealInput> loadEntryInputsBetween(UUID ownerId, LocalDate from, LocalDate to) {
        return jdbc.query(
                SELECT_ENTRIES_BETWEEN,
                ENTRY_INPUT_MAPPER,
                ownerId,
                Date.valueOf(from.minusDays(6)),
                Date.valueOf(to),
                Date.valueOf(from),
                Date.valueOf(to));
    }

    /** Every entry the owner has planned, with its week, in week and display order. */
    public List<WeekEntry> loadAllEntryInputs(UUID ownerId) {
        return jdbc.query(
                """
                select p.id as plan_id, p.start_date, e.id, e.entry_date, e.meal_type, e.recipe_id, e.food_slug,
                       e.food_unit, e.servings,
                       array(select d.profile_id from meal_plan_entry_diner d where d.entry_id = e.id) as diners,
                       array(select o.option_id from meal_plan_entry_option o where o.entry_id = e.id) as options
                from meal_plan_entry e
                join meal_plan p on p.id = e.meal_plan_id
                where p.household_id = ?
                order by p.start_date,
                         e.entry_date,
                         case e.meal_type
                             when 'BREAKFAST' then 0
                             when 'LUNCH' then 1
                             when 'DINNER' then 2
                             when 'SNACK' then 3
                         end,
                         e.id
                """,
                (rs, i) -> new WeekEntry(
                        rs.getObject("plan_id", UUID.class),
                        rs.getDate("start_date").toLocalDate(),
                        ENTRY_INPUT_MAPPER.mapRow(rs, i)),
                ownerId);
    }

    public boolean hasEntries(UUID ownerId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (
                    select 1 from meal_plan_entry e
                    join meal_plan p on p.id = e.meal_plan_id
                    where p.household_id = ?)
                """, Boolean.class, ownerId));
    }

    /** Deletes every plan the owner has; entries and their diners go with them. */
    public void deleteAllPlans(UUID ownerId) {
        jdbc.update("delete from meal_plan where household_id = ?", ownerId);
    }

    /** Takes the profile off every entry the owner has planned, then deletes the entries nobody eats. */
    public void removeDiner(UUID ownerId, UUID dinerProfileId) {
        jdbc.update("""
                delete from meal_plan_entry_diner d
                using meal_plan_entry e, meal_plan p
                where d.entry_id = e.id and e.meal_plan_id = p.id
                  and p.household_id = ? and d.profile_id = ?
                """, ownerId, dinerProfileId);
        jdbc.update("""
                delete from meal_plan_entry e
                using meal_plan p
                where e.meal_plan_id = p.id and p.household_id = ?
                  and not exists (select 1 from meal_plan_entry_diner d where d.entry_id = e.id)
                """, ownerId);
    }

    /** A single entry (owner-checked via the plan join), for patch/delete confirmation. */
    public Optional<PlannedMealInput> findEntry(UUID ownerId, UUID entryId) {
        return findEntry(ownerId, entryId, "");
    }

    /**
     * The entry as {@link #findEntry}, its row locked until the transaction ends, so changes to it
     * take turns and each starts from what the one before saved.
     */
    public Optional<PlannedMealInput> lockEntry(UUID ownerId, UUID entryId) {
        return findEntry(ownerId, entryId, " for update of e");
    }

    private Optional<PlannedMealInput> findEntry(UUID ownerId, UUID entryId, String lock) {
        List<PlannedMealInput> rows = jdbc.query("""
                select e.id, e.entry_date, e.meal_type, e.recipe_id, e.food_slug, e.food_unit, e.servings,
                       array(select d.profile_id from meal_plan_entry_diner d where d.entry_id = e.id) as diners,
                       array(select o.option_id from meal_plan_entry_option o where o.entry_id = e.id) as options
                from meal_plan_entry e
                join meal_plan p on p.id = e.meal_plan_id
                where p.household_id = ? and e.id = ?
                """ + lock, ENTRY_INPUT_MAPPER, ownerId, entryId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    /** Raw entry data before title resolution. */
    public record PlannedMealInput(
            UUID id, LocalDate date, MealType mealType, PlannedItem item, double amount, Set<UUID> dinerProfileIds) {}

    /** An entry with its plan and the Monday of the plan's week. */
    public record WeekEntry(UUID planId, LocalDate startDate, PlannedMealInput entry) {}

    private static final RowMapper<PlannedMealInput> ENTRY_INPUT_MAPPER = new EntryInputMapper();

    private static final class EntryInputMapper implements RowMapper<PlannedMealInput> {

        @Override
        public PlannedMealInput mapRow(ResultSet rs, int rowNum) throws SQLException {
            UUID recipeId = rs.getObject("recipe_id", UUID.class);
            PlannedItem item = recipeId != null
                    ? new PlannedItem.Recipe(
                            recipeId, Set.of((UUID[]) rs.getArray("options").getArray()))
                    : new PlannedItem.Food(rs.getString("food_slug"), rs.getString("food_unit"));
            return new PlannedMealInput(
                    rs.getObject("id", UUID.class),
                    rs.getDate("entry_date").toLocalDate(),
                    MealType.valueOf(rs.getString("meal_type")),
                    item,
                    rs.getDouble("servings"),
                    Set.of((UUID[]) rs.getArray("diners").getArray()));
        }
    }
}
