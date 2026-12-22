package pl.radiodrive.app.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.model.GlassEffects
import pl.radiodrive.app.ui.components.LocalGlassEffects

/** How the floating bars look. On an older phone it says what it can show. */
@Composable
internal fun GlassEffectsRow(onChange: (GlassEffects) -> Unit, sdk: Int = Build.VERSION.SDK_INT) {
    val current = LocalGlassEffects.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Efekty szkła", style = MaterialTheme.typography.labelLarge)
        Text(
            text = when {
                sdk < Build.VERSION_CODES.S -> "Ten telefon ma za starego Androida na szkło i rozmycie (potrzebny jest 12), więc paski są jednolite."
                sdk < Build.VERSION_CODES.TIRAMISU -> "Dolny pasek i przyciski odtwarzacza. Pełne szkło wymaga Androida 13, tu zamiast niego jest rozmycie."
                else -> "Dolny pasek i przyciski odtwarzacza. Gdy przewijanie nie jest płynne, wybierz lekkie."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (sdk >= Build.VERSION_CODES.S) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassEffects.entries.forEach { choice ->
                    FilterChip(selected = current == choice, onClick = { onChange(choice) }, label = { Text(choice.labelPl) })
                }
            }
        }
    }
}
