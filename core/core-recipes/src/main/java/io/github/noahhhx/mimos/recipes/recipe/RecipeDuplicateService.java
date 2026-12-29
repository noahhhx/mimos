package io.github.noahhhx.mimos.recipes.recipe;

import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Duplicating a recipe: a personal copy of any recipe the household may
 * see, to edit into a similar one. The copy keeps the ingredient and
 * sub-recipe links as they are, since the household is the same, and does
 * not take the rating, the share link, or the tabs the recipe was picked
 * for. A recipe the household cannot see is a {@link NoSuchElementException}
 * (404).
 */
@Service
@Transactional
public class RecipeDuplicateService {

    private final RecipeService recipes;
    private final RecipeRepository repository;
    private final RecipePictureService pictures;

    public RecipeDuplicateService(RecipeService recipes, RecipeRepository repository, RecipePictureService pictures) {
        this.recipes = recipes;
        this.repository = repository;
        this.pictures = pictures;
    }

    /** Copies the recipe into the household, titled with the next free copy number, pictures included. */
    public Recipe duplicate(UUID householdId, UUID profileId, UUID recipeId) {
        Recipe original = recipes.findVisible(recipeId, householdId)
                .orElseThrow(() -> new NoSuchElementException("recipe not found: " + recipeId));
        Recipe copy = recipes.create(
                householdId,
                profileId,
                new RecipeDraft(
                        CopyTitle.of(original.title(), repository.findTitlesOwnedBy(householdId)),
                        original.description(),
                        original.servings(),
                        original.prepMinutes(),
                        original.cookMinutes(),
                        original.tags(),
                        original.nutrition(),
                        original.nutritionSource(),
                        original.ingredients(),
                        original.steps()));
        pictures.copyAll(householdId, original.id(), copy.id());
        return copy;
    }
}
