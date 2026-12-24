package io.github.noahhhx.mimos.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.noahhhx.mimos.api.models.RecipeHistory
import io.github.noahhhx.mimos.api.models.RecipeSummary
import io.github.noahhhx.mimos.ui.Label
import io.github.noahhhx.mimos.ui.MimosTheme
import io.github.noahhhx.mimos.ui.Rule
import io.github.noahhhx.mimos.ui.Text
import kotlinx.datetime.LocalDate

/** A recipe in the picker under a filter: when it was last eaten. */
@Composable
fun HistoryRow(
    recipe: RecipeSummary,
    detail: String,
    eaten: RecipeHistory?,
    today: LocalDate,
    onClick: () -> Unit,
) {
    val colors = MimosTheme.colors
    val small = MimosTheme.typography.small
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = MimosTheme.spacing.page, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(MimosTheme.spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(recipe.title)
                Text(detail, style = small, color = colors.muted)
            }
            Text(lastEatenText(eaten, today), style = small)
        }
        Rule()
    }
}

/** A planned recipe's inspector section: when it was last eaten. */
@Composable
fun HistorySection(eaten: RecipeHistory?, today: LocalDate, modifier: Modifier = Modifier) {
    Column(modifier) {
        Label("Last eaten")
        Text(lastEatenText(eaten, today), style = MimosTheme.typography.subheading)
    }
}

private fun lastEatenText(eaten: RecipeHistory?, today: LocalDate): String =
    eaten?.let { agoText(it.lastEaten, today) } ?: "Not logged"
