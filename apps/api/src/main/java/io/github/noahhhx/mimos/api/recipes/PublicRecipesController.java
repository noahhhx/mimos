package io.github.noahhhx.mimos.api.recipes;

import io.github.noahhhx.mimos.recipes.recipe.PictureContent;
import io.github.noahhhx.mimos.recipes.recipe.Recipe;
import io.github.noahhhx.mimos.recipes.recipe.RecipePictureService;
import io.github.noahhhx.mimos.recipes.recipe.RecipeService;
import io.github.noahhhx.mimos.recipes.recipe.RecipeShareService;
import io.github.noahhhx.mimos.recipes.recipe.SharedRecipe;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.openapitools.api.PublicApi;
import org.openapitools.model.RecipeDetail;
import org.openapitools.model.RecipeSummary;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * Unauthenticated read access to the curated library (SEO recipe pages) and
 * to recipes shared by link (ADR-0037). A personal recipe is served here only
 * through the token of its share, never by id or slug.
 */
@RestController
public class PublicRecipesController implements PublicApi {

    /** A share can end at any moment, so a shared picture is checked again on every view. */
    private static final CacheControl REVALIDATE = CacheControl.noCache().cachePrivate();

    private final RecipeService recipeService;
    private final RecipeShareService shares;
    private final RecipePictureService pictures;

    public PublicRecipesController(
            RecipeService recipeService, RecipeShareService shares, RecipePictureService pictures) {
        this.recipeService = recipeService;
        this.shares = shares;
        this.pictures = pictures;
    }

    @Override
    public ResponseEntity<List<RecipeSummary>> listPublicRecipes(@Nullable String q) {
        return ResponseEntity.ok(recipeService.findLibrary(q).stream()
                .map(RecipeApiMapper::toSummary)
                .toList());
    }

    @Override
    public ResponseEntity<RecipeDetail> getPublicRecipe(String slug) {
        RecipeDetail recipe = recipeService
                .findBySlug(slug)
                .map(found -> RecipeApiMapper.toDetail(found, List.of()))
                .orElseThrow(() -> new NoSuchElementException("no library recipe with slug: " + slug));
        return ResponseEntity.ok(recipe);
    }

    @Override
    public ResponseEntity<org.openapitools.model.SharedRecipe> getSharedRecipe(String token) {
        SharedRecipe shared = shares.view(token);
        return ResponseEntity.ok(new org.openapitools.model.SharedRecipe()
                .recipe(sharedDetail(shared.recipe()))
                .subRecipes(shared.subRecipes().stream().map(this::sharedDetail).toList()));
    }

    @Override
    public ResponseEntity<Resource> getSharedRecipePicture(String token, UUID recipeId, UUID pictureId) {
        PictureContent content = shares.picture(token, recipeId, pictureId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.format().mediaType()))
                .contentLength(content.bytes().length)
                .cacheControl(REVALIDATE)
                .header("X-Content-Type-Options", "nosniff")
                .body(new ByteArrayResource(content.bytes()));
    }

    private RecipeDetail sharedDetail(Recipe recipe) {
        return RecipeApiMapper.toDetail(recipe, pictures.list(recipe.id()));
    }
}
