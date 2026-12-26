package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.BuildConfig
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.system.AppUpdateUiState
import pl.radiodrive.app.system.DeviceBrand
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.StatusColors
import pl.radiodrive.app.util.plural

/** The list of sections, or what the search found. */
@Composable
internal fun SettingsHub(
    state: PlayerUiState,
    alarmLabel: String,
    appUpdateState: AppUpdateUiState,
    extras: ExtrasSettings,
    salonActions: SalonActions?,
    hearingActions: HearingActions?,
    podcastActions: PodcastActions?,
    brand: DeviceBrand,
    totalTracks: Int,
    cacheLabel: String,
    listeningStatsLabel: String,
    onOpenListeningStats: () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    hiddenSections: Set<SettingsSection>,
    onOpenSection: (SettingsSection) -> Unit,
    onOpenOption: (SettingsSearch.Entry) -> Unit
) {
    SonoraPillSearchBar(query = query, onQueryChange = onQueryChange, placeholder = "Szukaj w ustawieniach")
    if (query.isNotBlank()) {
        SettingsSearchResults(SettingsSearch.find(query, hiddenSections), onOpenOption)
    } else {
        SettingsHubCategoryCard(
        icon = Icons.Rounded.Palette,
        title = SettingsSection.APPEARANCE.titlePl,
        subtitle = buildString {
            append(state.settings.themeMode.labelPl)
            if (state.settings.amoledPureBlack) append(" · AMOLED")
            append(" · ${state.settings.colorPalette.labelPl}")
            append(" · ${state.settings.gridColumns} kol.")
        },
        accentColor = MaterialTheme.colorScheme.primary,
        onClick = { onOpenSection(SettingsSection.APPEARANCE) }
    )

    SettingsHubCategoryCard(
        icon = Icons.Rounded.Equalizer,
        title = SettingsSection.AUDIO.titlePl,
        subtitle = if (state.settings.eqEnabled) {
            "Brzmienie: ${state.settings.eqPreset.labelPl}"
        } else {
            "Korektor wyłączony"
        },
        accentColor = Color(0xFF0EA5E9),
        onClick = { onOpenSection(SettingsSection.AUDIO) }
    )

    SettingsHubCategoryCard(
        icon = Icons.Rounded.Radio,
        title = SettingsSection.RADIO.titlePl,
        subtitle = if (state.settings.adSkipEnabled) {
            "Pomija reklamy · w zamian: ${state.settings.adSkipAction.shortPl}"
        } else "Nie pomija reklam",
        accentColor = Color(0xFFEA580C),
        onClick = { onOpenSection(SettingsSection.RADIO) }
    )

    if (podcastActions != null) {
        SettingsHubCategoryCard(
            icon = Icons.Rounded.Podcasts,
            title = SettingsSection.PODCASTS.titlePl,
            subtitle = podcastHubSubtitle(extras),
            accentColor = Color(0xFFF97316),
            onClick = { onOpenSection(SettingsSection.PODCASTS) }
        )
        SettingsHubCategoryCard(
            icon = Icons.Rounded.FastForward,
            title = SettingsSection.SPONSORBLOCK.titlePl,
            subtitle = sponsorBlockHubSubtitle(extras),
            accentColor = Color(0xFF16A34A),
            onClick = { onOpenSection(SettingsSection.SPONSORBLOCK) }
        )
    }

    SettingsHubCategoryCard(
        icon = Icons.Rounded.LibraryMusic,
        title = SettingsSection.LIBRARY.titlePl,
        subtitle = "${plural(totalTracks, "utwór", "utwory", "utworów")} · ${plural(state.audiobooks.size, "książka", "książki", "książek")}",
        accentColor = Color(0xFF8B5CF6),
        onClick = { onOpenSection(SettingsSection.LIBRARY) }
    )

    SettingsHubCategoryCard(
        icon = Icons.Rounded.BarChart,
        title = "Statystyki słuchania",
        subtitle = listeningStatsLabel.ifBlank { "Czas słuchania, pora dnia, ulubieni wykonawcy" },
        accentColor = Color(0xFF22C55E),
        onClick = onOpenListeningStats
    )

    SettingsHubCategoryCard(
        icon = Icons.Rounded.Alarm,
        title = SettingsSection.ALARM.titlePl,
        subtitle = alarmLabel.ifBlank { "Budzik wyłączony" },
        accentColor = Color(0xFFEAB308),
        onClick = { onOpenSection(SettingsSection.ALARM) }
    )

    SettingsHubCategoryCard(
        icon = Icons.Rounded.DirectionsCar,
        title = SettingsSection.CAR_BATTERY.titlePl,
        subtitle = "${brand.displayName} · " + if (state.isBatteryUnrestricted) {
            "granie w tle bez przeszkód"
        } else "może przerywać granie w tle",
        accentColor = if (state.isBatteryUnrestricted) StatusColors.good else StatusColors.warning,
        alertBadge = !state.isBatteryUnrestricted,
        onClick = { onOpenSection(SettingsSection.CAR_BATTERY) }
    )

    if (salonActions != null) {
        SettingsHubCategoryCard(
            icon = Icons.Rounded.Air,
            title = "Tryb Salon",
            subtitle = salonHubSubtitle(state, extras.salon),
            accentColor = Color(0xFF14B8A6),
            onClick = { onOpenSection(SettingsSection.SALON) }
        )
    }

    if (hearingActions != null) {
        SettingsHubCategoryCard(
            icon = Icons.Rounded.Hearing,
            title = "Test słuchu i korekcja",
            subtitle = hearingHubSubtitle(state, extras.hearing),
            accentColor = Color(0xFFEC4899),
            onClick = { onOpenSection(SettingsSection.HEARING) }
        )
    }

    val hasNewUpdate = appUpdateState is AppUpdateUiState.UpdateAvailable ||
        appUpdateState is AppUpdateUiState.ReadyToInstall
    SettingsHubCategoryCard(
        icon = Icons.Rounded.SystemUpdate,
        title = SettingsSection.UPDATES.titlePl,
        subtitle = when (appUpdateState) {
            is AppUpdateUiState.UpdateAvailable -> "Dostępna nowa wersja ${appUpdateState.release.tagName}!"
            is AppUpdateUiState.ReadyToInstall -> "Pobrano ${appUpdateState.release.tagName} · Gotowe do instalacji"
            is AppUpdateUiState.Downloading -> "Pobieranie aktualizacji (${(appUpdateState.progress * 100).toInt()}%)..."
            is AppUpdateUiState.Installing -> "Instaluję ${appUpdateState.release.tagName}…"
            is AppUpdateUiState.UpToDate -> "Aktualna wersja v${BuildConfig.VERSION_NAME}"
            is AppUpdateUiState.Checking -> "Sprawdzam, czy jest nowa wersja…"
            else -> "Zainstalowana wersja v${BuildConfig.VERSION_NAME}"
        },
        accentColor = if (hasNewUpdate) StatusColors.info else Color(0xFF06B6D4),
        alertBadge = hasNewUpdate,
        onClick = { onOpenSection(SettingsSection.UPDATES) }
    )
    }
}

@Composable
internal fun SettingsHubCategoryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentColor: Color,
    alertBadge: Boolean = false,
    onClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        onClick = onClick,
        shape = AppShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (alertBadge) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
            else if (isDark) Color.White.copy(alpha = 0.1f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(AppShapes.medium)
                    .background(accentColor.copy(alpha = if (isDark) 0.22f else 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (alertBadge) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
