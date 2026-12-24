package io.github.noahhhx.mimos.api.planning;

import io.github.noahhhx.mimos.api.household.HouseholdMember;
import io.github.noahhhx.mimos.api.household.HouseholdService;
import io.github.noahhhx.mimos.api.household.HouseholdService.Membership;
import io.github.noahhhx.mimos.api.identity.CurrentUserService;
import io.github.noahhhx.mimos.api.identity.UserProfileRecord;
import io.github.noahhhx.mimos.planning.plan.MealPlan;
import io.github.noahhhx.mimos.planning.plan.MealPlanService;
import io.github.noahhhx.mimos.planning.plan.MealType;
import io.github.noahhhx.mimos.planning.plan.PlanNote;
import io.github.noahhhx.mimos.planning.plan.PlanNoteService;
import io.github.noahhhx.mimos.planning.plan.PlannedItem;
import io.github.noahhhx.mimos.planning.plan.PlannedMeal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.openapitools.api.PlanningApi;
import org.openapitools.model.MealPlanEntry;
import org.openapitools.model.MealPlanEntryInput;
import org.openapitools.model.MealPlanEntryPatch;
import org.openapitools.model.Person;
import org.openapitools.model.PlanNoteInput;
import org.openapitools.model.PlanNotePatch;
import org.openapitools.model.PlannedFood;
import org.openapitools.model.PlannedFoodInput;
import org.openapitools.model.PlannedOption;
import org.openapitools.model.PlannedTotals;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RestController;

/**
 * Meal planning endpoints over the core-planning domain (ADR-0003), with
 * diners from the household (ADR-0019). A write that names diners holds
 * the household's membership for its whole transaction, so the diners are
 * still members when it commits.
 */
@RestController
public class MealPlansController implements PlanningApi {

    private final MealPlanService mealPlanService;
    private final PlanNoteService planNotes;
    private final CurrentUserService currentUser;
    private final HouseholdService households;

    public MealPlansController(
            MealPlanService mealPlanService,
            PlanNoteService planNotes,
            CurrentUserService currentUser,
            HouseholdService households) {
        this.mealPlanService = mealPlanService;
        this.planNotes = planNotes;
        this.currentUser = currentUser;
        this.households = households;
    }

    @Override
    public ResponseEntity<org.openapitools.model.MealPlan> getMealPlan(LocalDate startDate) {
        UserProfileRecord caller = currentUser.requireProfile();
        MealPlan plan = mealPlanService.planFor(caller.householdId(), startDate);
        List<HouseholdMember> members = households.members(caller.householdId());
        List<MealPlanEntry> entries = plan.entries().stream()
                .map(entry -> toApiEntry(entry, members, caller.id()))
                .toList();
        List<org.openapitools.model.PlanNote> notes =
                planNotes
                        .overlapping(
                                caller.householdId(),
                                plan.startDate(),
                                plan.startDate().plusDays(6))
                        .stream()
                        .map(MealPlansController::toApiNote)
                        .toList();
        return ResponseEntity.ok(new org.openapitools.model.MealPlan()
                .startDate(plan.startDate())
                .entries(entries)
                .notes(notes));
    }

    @Override
    public ResponseEntity<org.openapitools.model.PlanNote> addPlanNote(PlanNoteInput input) {
        // The generated model does not enforce `required`, so a missing field is checked here.
        if (input.getText() == null || input.getStartDate() == null) {
            throw new IllegalArgumentException("A note needs text and a startDate.");
        }
        UUID householdId = currentUser.requireProfile().householdId();
        PlanNote note = planNotes.add(householdId, input.getText(), input.getStartDate(), input.getEndDate());
        return ResponseEntity.status(201).body(toApiNote(note));
    }

    @Override
    public ResponseEntity<org.openapitools.model.PlanNote> updatePlanNote(UUID noteId, PlanNotePatch patch) {
        if (patch.getText() == null && patch.getStartDate() == null && patch.getEndDate() == null) {
            throw new IllegalArgumentException("Send text, startDate, endDate, or any of them.");
        }
        UUID householdId = currentUser.requireProfile().householdId();
        PlanNote note =
                planNotes.update(householdId, noteId, patch.getText(), patch.getStartDate(), patch.getEndDate());
        return ResponseEntity.ok(toApiNote(note));
    }

    @Override
    public ResponseEntity<Void> deletePlanNote(UUID noteId) {
        planNotes.remove(currentUser.requireProfile().householdId(), noteId);
        return ResponseEntity.noContent().build();
    }

    private static org.openapitools.model.PlanNote toApiNote(PlanNote note) {
        return new org.openapitools.model.PlanNote()
                .id(note.id())
                .startDate(note.startDate())
                .endDate(note.endDate())
                .text(note.text())
                .createdAt(OffsetDateTime.ofInstant(note.createdAt(), ZoneOffset.UTC));
    }

    @Override
    public ResponseEntity<PlannedTotals> getMyPlannedTotals(LocalDate startDate) {
        UserProfileRecord caller = currentUser.requireProfile();
        List<org.openapitools.model.PlannedDayTotal> days =
                mealPlanService.plannedTotals(caller.householdId(), startDate, caller.id()).stream()
                        .map(PlanningApiMapper::toApiPlannedDay)
                        .toList();
        return ResponseEntity.ok(new PlannedTotals().startDate(startDate).days(days));
    }

    @Override
    @Transactional
    public ResponseEntity<MealPlanEntry> addMealPlanEntry(LocalDate startDate, MealPlanEntryInput mealPlanEntryInput) {
        UserProfileRecord caller = currentUser.requireProfile();
        Membership household = households.holdMembership(caller);
        MealType mealType = MealType.valueOf(mealPlanEntryInput.getMealType().name());
        PlannedMeal entry = mealPlanService.addEntry(
                household.householdId(),
                Diners.forNewEntry(mealType, mealPlanEntryInput.getDiners(), household.memberIds(), caller.id()),
                startDate,
                mealPlanEntryInput.getDate(),
                mealType,
                plannedItemOf(mealPlanEntryInput),
                mealPlanEntryInput.getServings().doubleValue());
        return ResponseEntity.status(201).body(toApiEntry(entry, household.members(), caller.id()));
    }

    /** What the entry plans: exactly one of a recipe and a food (ADR-0026). */
    private static PlannedItem plannedItemOf(MealPlanEntryInput input) {
        UUID recipeId = input.getRecipeId();
        PlannedFoodInput food = input.getFood();
        if ((recipeId == null) == (food == null)) {
            throw new IllegalArgumentException("a planned meal needs exactly one of recipeId and food");
        }
        List<UUID> optionIds = input.getOptionIds();
        if (recipeId != null) {
            return new PlannedItem.Recipe(recipeId, optionIds == null ? Set.of() : Set.copyOf(optionIds));
        }
        if (optionIds != null) {
            throw new IllegalArgumentException("a planned food takes no optionIds");
        }
        if (food == null
                || food.getCatalogSlug() == null
                || food.getCatalogSlug().isBlank()) {
            throw new IllegalArgumentException("a planned food needs a catalogSlug");
        }
        return new PlannedItem.Food(food.getCatalogSlug(), food.getUnit());
    }

    @Override
    @Transactional
    public ResponseEntity<MealPlanEntry> updateMealPlanEntry(
            LocalDate startDate, UUID entryId, MealPlanEntryPatch mealPlanEntryPatch) {
        UserProfileRecord caller = currentUser.requireProfile();
        BigDecimal servings = mealPlanEntryPatch.getServings();
        List<UUID> diners = mealPlanEntryPatch.getDiners();
        List<UUID> optionIds = mealPlanEntryPatch.getOptionIds();
        if (servings == null && diners == null && optionIds == null) {
            throw new IllegalArgumentException("Send servings, diners, optionIds, or any of them.");
        }
        Membership household = households.holdMembership(caller);
        PlannedMeal entry = mealPlanService.updateEntry(
                household.householdId(),
                startDate,
                entryId,
                servings == null ? null : servings.doubleValue(),
                diners == null ? null : Diners.requireMembers(diners, household.memberIds()),
                optionIds == null ? null : Set.copyOf(optionIds));
        return ResponseEntity.ok(toApiEntry(entry, household.members(), caller.id()));
    }

    @Override
    public ResponseEntity<Void> deleteMealPlanEntry(LocalDate startDate, UUID entryId) {
        UUID householdId = currentUser.requireProfile().householdId();
        mealPlanService.removeEntry(householdId, startDate, entryId);
        return ResponseEntity.noContent().build();
    }

    /** The entry with its diners named, in the household's member order. */
    private static MealPlanEntry toApiEntry(PlannedMeal entry, List<HouseholdMember> members, UUID callerId) {
        List<Person> diners = members.stream()
                .filter(member -> entry.dinerProfileIds().contains(member.profileId()))
                .map(member -> new Person()
                        .id(member.profileId())
                        .displayName(member.displayName())
                        .you(member.profileId().equals(callerId)))
                .toList();
        MealPlanEntry api = new MealPlanEntry()
                .id(entry.id())
                .date(entry.date())
                .mealType(
                        org.openapitools.model.MealType.valueOf(entry.mealType().name()))
                .servings(BigDecimal.valueOf(entry.amount()))
                .diners(diners);
        Double share = entry.shareOf(callerId);
        if (share != null) {
            api.yourShare(BigDecimal.valueOf(share));
        }
        switch (entry.item()) {
            case PlannedItem.Recipe recipe ->
                api.recipeId(recipe.recipeId())
                        .recipeTitle(entry.title())
                        .options(entry.options().stream()
                                .map(option ->
                                        new PlannedOption().id(option.id()).name(option.name()))
                                .toList());
            case PlannedItem.Food food ->
                api.food(new PlannedFood()
                        .catalogSlug(food.catalogSlug())
                        .name(entry.title())
                        .unit(food.unit()));
        }
        return api;
    }
}
