package io.github.noahhhx.mimos.recipes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.noahhhx.mimos.api.models.RecipeOption
import io.github.noahhhx.mimos.api.models.RecipeOptionGroup
import io.github.noahhhx.mimos.ui.MimosTheme
import io.github.noahhhx.mimos.ui.ScrollingTabs
import io.github.noahhhx.mimos.ui.SelectField
import io.github.noahhhx.mimos.ui.Text
import kotlin.math.roundToLong

/** How a recipe's versions are chosen: tabs where there is room, a select where it is tight. */
enum class VersionsAs {
    Tabs,
    Select,
}

/** What a version's choice says for no version. */
private const val ORIGINAL = "Original"

/**
 * A recipe's options to pick from (ADR-0045), as the web's `RecipeChoices`: versions as "Original"
 * and one tab each, or as a select, and every other group as tiles under its name and rule, "Pick
 * one" or "Pick any". A tap is a pick: the group's rules are [togglePick]'s, and [onChange] gets
 * the picks that follow. [compact] leaves out the "Build your own" heading, where the screen around
 * already says what these are.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeChoices(
    groups: List<RecipeOptionGroup>,
    picked: List<String>,
    onChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    versionsAs: VersionsAs = VersionsAs.Tabs,
    compact: Boolean = false,
) {
    val spacing = MimosTheme.spacing
    val tiled = groups.filterNot(::isVersions)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.l)) {
        for (group in groups.filter(::isVersions)) {
            VersionChoice(group, picked, versionsAs) { onChange(togglePick(groups, picked, it)) }
        }
        if (tiled.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.m)) {
                if (!compact) {
                    Text(
                        "Build your own",
                        Modifier.semantics { heading() },
                        style = MimosTheme.typography.heading,
                    )
                }
                for (group in tiled) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing.m),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Text(
                                groupName(group),
                                Modifier.semantics { heading() },
                                style = MimosTheme.typography.subheading,
                            )
                            Text(
                                pickRule(group),
                                style = MimosTheme.typography.small,
                                color = MimosTheme.colors.muted,
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(spacing.s),
                            verticalArrangement = Arrangement.spacedBy(spacing.s),
                        ) {
                            for (option in group.options) {
                                OptionTile(option, option.id in picked) {
                                    onChange(togglePick(groups, picked, option.id))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The picked version's id, if one is. */
private fun pickedIn(group: RecipeOptionGroup, picked: List<String>): String? =
    group.options.find { it.id in picked }?.id

/**
 * Original is "nothing picked": picking the picked version again clears it, so that is how Original
 * is chosen.
 */
@Composable
private fun VersionChoice(
    group: RecipeOptionGroup,
    picked: List<String>,
    versionsAs: VersionsAs,
    toggle: (String) -> Unit,
) {
    val current = pickedIn(group, picked)
    val choose: (String?) -> Unit = { id ->
        // Choosing what is already chosen changes nothing; Original clears the picked version.
        val change = id ?: current
        if (id != current && change != null) toggle(change)
    }
    when (versionsAs) {
        VersionsAs.Tabs ->
            ScrollingTabs(
                listOf(ORIGINAL) + group.options.map { it.name },
                selected = group.options.indexOfFirst { it.id == current } + 1,
                onSelect = { choose(group.options.getOrNull(it - 1)?.id) },
            )
        VersionsAs.Select ->
            SelectField(
                "Version",
                selected = current,
                options = listOf<String?>(null) + group.options.map { it.id },
                optionLabel = { id -> group.options.find { it.id == id }?.name ?: ORIGINAL },
                onSelect = choose,
            )
    }
}

@Composable
private fun OptionTile(option: RecipeOption, picked: Boolean, onToggle: () -> Unit) {
    val colors = MimosTheme.colors
    val kcal = addedKcal(option)?.let { "+${it.roundToLong()} kcal" }
    // Picked is a 2dp amber rule, as the web's, in place of the hairline: the padding gives the
    // difference back, so a tile keeps its size and its text its place.
    val border = if (picked) 2.dp else MimosTheme.spacing.hairline
    Column(
        Modifier.defaultMinSize(minHeight = 44.dp)
            .background(if (picked) colors.hover else colors.surface)
            .border(border, if (picked) colors.accent else colors.line)
            .toggleable(value = picked, role = Role.Checkbox, onValueChange = { onToggle() })
            .clearAndSetSemantics {
                contentDescription = if (kcal == null) option.name else "${option.name}, $kcal"
            }
            .padding(
                horizontal = MimosTheme.spacing.m + MimosTheme.spacing.hairline - border,
                vertical = MimosTheme.spacing.s + MimosTheme.spacing.hairline - border,
            ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(option.name, style = MimosTheme.typography.body)
        if (kcal != null) {
            Text(kcal, style = MimosTheme.typography.small, color = colors.muted)
        }
    }
}
