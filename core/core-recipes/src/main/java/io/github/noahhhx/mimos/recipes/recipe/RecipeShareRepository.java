package io.github.noahhhx.mimos.recipes.recipe;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Which recipes are shared, and by which token, in recipe_share (V25). */
@Repository
class RecipeShareRepository {

    private final JdbcTemplate jdbc;

    RecipeShareRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Shares the recipe under the token unless it is already shared. */
    void insertIfAbsent(UUID recipeId, String token, Instant createdAt) {
        jdbc.update("""
                insert into recipe_share (recipe_id, token, created_at) values (?, ?, ?)
                on conflict (recipe_id) do nothing
                """, recipeId, token, Timestamp.from(createdAt));
    }

    Optional<RecipeShare> findByRecipe(UUID recipeId) {
        return jdbc.query("select token, created_at from recipe_share where recipe_id = ?", SHARE, recipeId).stream()
                .findFirst();
    }

    /** The recipe a token shares, if the token is live. */
    Optional<UUID> findRecipe(String token) {
        return jdbc
                .query(
                        "select recipe_id from recipe_share where token = ?",
                        (rs, row) -> rs.getObject(1, UUID.class),
                        token)
                .stream()
                .findFirst();
    }

    void delete(UUID recipeId) {
        jdbc.update("delete from recipe_share where recipe_id = ?", recipeId);
    }

    private static final RowMapper<RecipeShare> SHARE = (rs, row) ->
            new RecipeShare(rs.getString("token"), rs.getTimestamp("created_at").toInstant());
}
