package pl.radiodrive.app.data

import java.text.Normalizer
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.OfflineTrack

/**
 * Pure Kotlin organizer for large multi-folder offline audio libraries.
 * Supports grouping by Albums, Artists, Folders, Singles, and All Tracks,
 * carrying cached cover art paths into Spotify/Tidal-style tiles.
 */
object OfflineLibraryOrganizer {

    private const val UNKNOWN_ARTIST = "Nieznany wykonawca"

    fun allTracks(folders: List<OfflineFolder>): List<OfflineTrack> =
        folders.flatMap { it.tracks }

    fun filterTracks(tracks: List<OfflineTrack>, query: String): List<OfflineTrack> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return tracks
        return tracks.filter { t ->
            t.title.lowercase().contains(q) ||
                t.artist.lowercase().contains(q) ||
                t.album.lowercase().contains(q) ||
                t.folderName.lowercase().contains(q) ||
                t.subFolderName.lowercase().contains(q)
        }
    }

    fun sortFolders(
        folders: List<OfflineFolder>,
        sortOrder: OfflineSortOrder,
        query: String
    ): List<OfflineFolder> {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            folders
        } else {
            folders.mapNotNull { folder ->
                if (folder.displayName.lowercase().contains(q)) {
                    folder
                } else {
                    val matchingTracks = filterTracks(folder.tracks, q)
                    if (matchingTracks.isNotEmpty()) folder.copy(tracks = matchingTracks) else null
                }
            }
        }
        return when (sortOrder) {
            OfflineSortOrder.NAME_DESC -> filtered.sortedByDescending { it.displayName.lowercase() }
            OfflineSortOrder.COUNT_DESC -> filtered.sortedByDescending { it.trackCount }
            else -> filtered.sortedBy { it.displayName.lowercase() }
        }
    }

    fun groupByArtists(
        tracks: List<OfflineTrack>,
        sortOrder: OfflineSortOrder
    ): List<OfflineGroup> {
        val grouped = tracks.groupBy { normalizeArtist(it.artist) }
        val groups = grouped.map { (artist, list) ->
            val albumCount = list.map { it.album.trim() }.filter { it.isNotEmpty() }.distinct().size
            val sortedTracks = list.sortedWith(
                compareBy<OfflineTrack>({ it.album.lowercase() }, { it.trackNumber }, { it.title.lowercase() })
            )
            val subtitle = buildString {
                append("${list.size} ")
                append(polishTrackPlural(list.size))
                if (albumCount > 0) {
                    append(" · $albumCount ")
                    append(if (albumCount == 1) "album" else "albumy")
                }
            }
            OfflineGroup(
                id = "artist:$artist",
                title = artist,
                subtitle = subtitle,
                tracks = sortedTracks,
                artworkPath = sortedTracks.firstOrNull { it.artworkPath.isNotBlank() }?.artworkPath ?: ""
            )
        }
        return sortGroups(groups, sortOrder)
    }

    fun groupByAlbums(
        tracks: List<OfflineTrack>,
        sortOrder: OfflineSortOrder
    ): List<OfflineGroup> {
        val candidates = tracks.filter { t ->
            val albumClean = t.album.trim()
            albumClean.isNotEmpty() && !looksLikeSingleMarker(albumClean)
        }
        val grouped = candidates.groupBy { t ->
            val albumClean = t.album.trim()
            // Keep bare-year albums in separate folders distinct (e.g. two different boxsets having "1985")
            if (ArtworkCacheManager.isGenericOrBareYearAlbumName(albumClean) && t.subFolderName.isNotBlank()) {
                "${t.folderName.lowercase()}|${t.subFolderName.lowercase()}|${albumClean.lowercase()}"
            } else {
                albumClean.lowercase()
            }
        }
        val rawAlbums = grouped.values
            .filter { it.size >= 2 }
            .map { list ->
                val albumTitle = list.first().album.trim()
                val artists = list.map { normalizeArtist(it.artist) }.distinct()
                val artistLabel = if (artists.size == 1) artists.first() else "Różni wykonawcy"
                val sortedTracks = list.sortedWith(
                    compareBy<OfflineTrack>(
                        { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE },
                        { it.title.lowercase() }
                    )
                )
                OfflineGroup(
                    id = "album:${albumTitle.lowercase()}_${list.first().subFolderName.lowercase()}",
                    title = albumTitle,
                    subtitle = "$artistLabel · ${list.size} ${polishTrackPlural(list.size)}",
                    tracks = sortedTracks,
                    artworkPath = sortedTracks.firstOrNull { it.artworkPath.isNotBlank() }?.artworkPath ?: ""
                )
            }
        val collapsed = collapseIntoSeriesCollections(rawAlbums)
        return sortGroups(collapsed, sortOrder)
    }

    private data class SeriesMatch(
        val seriesTitle: String,
        val childLabel: String
    )

    private val TRAILING_EDITION_TOKEN_REGEX = Regex(
        """^(.*?)\s*(?:[-–—·/:|,]\s*|\(\s*|\[\s*|\s+)((?:19|20)\d{2}(?:\s*[-–]\s*(?:19|20)?\d{2})?|cd\s*\d+(?:\s*/\s*\d+)?|disc\s*\d+(?:\s*/\s*\d+)?|disk\s*\d+|p[łl]yta\s*\d+|vol\.?\s*\d+|cz\.?\s*\d+|part\s*\d+|tom\s*\d+|#\d+)\s*[\)\]]?$""",
        RegexOption.IGNORE_CASE
    )
    private val BOXSET_COUNT_SUFFIX_REGEX = Regex(
        """\s*[\(\[]\s*\d+\s*(?:cds?|discs?|p[łl]yt[ay]?|mp3|flac)\s*[\)\]]\s*$|\s*\(\s*box\s*set\s*\)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val DISC_NUMBER_EXTRACT_REGEX = Regex(
        """(?:cd|disc|disk|p[łl]yta|vol\.?|cz\.?|part|tom)\s*0*(\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val YEAR_IN_TEXT_REGEX = Regex("""\b((?:19|20)\d{2})\b""")
    private val YEAR_TOKEN_REGEX = Regex("""^(19|20)\d{2}(\s*[-–]\s*(19|20)?\d{2})?$""")
    private val GENERIC_ROOT_FOLDERS = setOf(
        "music", "muzyka", "audio", "flac", "mp3", "songs", "piosenki", "albums", "albumy",
        "download", "downloads", "pobrane", "internal storage", "sd", "sdcard"
    )
    private val NATURAL_TOKEN_REGEX = Regex("""(\d+|\D+)""")

    /**
     * Strips pack-count decorations like "(25CDs)", "[3CD]", "(Box Set)" from boxset folder names
     * so folders and ID3 tags normalize cleanly to the same series key and match Wikipedia cleanly!
     */
    internal fun cleanBoxsetSeriesName(raw: String): String {
        var s = raw.trim()
        repeat(2) {
            s = BOXSET_COUNT_SUFFIX_REGEX.replace(s, "").trim()
        }
        return s.ifBlank { raw.trim() }
    }

    /**
     * Peels one or more trailing edition/disc/year/volume markers from an ID3 album tag, e.g.:
     *  - "Skladanka 25 lat listy przebojow Trojki CD1 1982" -> series "Skladanka 25 lat listy przebojow Trojki", edition "1982 · CD1"
     *  - "The Wall (CD 2/2)" -> series "The Wall", edition "CD 2/2"
     *  - "Męskie Granie 2022 Vol. 1" -> series "Męskie Granie", edition "2022 · Vol. 1"
     */
    internal fun peelEditionSuffixesFromTitle(rawTitle: String): Pair<String, String>? {
        var base = cleanBoxsetSeriesName(rawTitle)
        val peeled = mutableListOf<String>()
        repeat(3) {
            val m = TRAILING_EDITION_TOKEN_REGEX.matchEntire(base) ?: return@repeat
            val nextBase = m.groupValues[1].trim().trimEnd('-', '–', '—', '·', '/', ':', ',', '(', '[').trim()
            val token = m.groupValues[2].trim()
            if (nextBase.length < 3 || token.isBlank()) return@repeat
            peeled.add(token)
            base = nextBase
        }
        if (peeled.isEmpty()) return null
        // Put year first (e.g. "1982 · CD1") so display is crystal clear
        val ordered = peeled.reversed()
        val years = ordered.filter { YEAR_TOKEN_REGEX.matches(it) }
        val others = ordered.filterNot { YEAR_TOKEN_REGEX.matches(it) }
        val editionLabel = (years + others).joinToString(" · ")
        return base to editionLabel
    }

    private fun normalizeSeriesKey(raw: String): String =
        Normalizer.normalize(cleanBoxsetSeriesName(raw).lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('ł', 'l')
            .replace(Regex("""^(skladanka|various\s+artists)\s+"""), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()

    /**
     * Automatically collapses multi-year boxsets and anthology series (e.g. "25 lat Listy Przebojów Trójki"
     * with yearly folders or mixed ID3 tags "CD1 1982" / "CD2") into ONE clean collection tile in Albums.
     * Tapping the collection tile reveals all its sub-albums in exact disc/chronological order.
     */
    internal fun collapseIntoSeriesCollections(albums: List<OfflineGroup>): List<OfflineGroup> {
        if (albums.size < 2) return albums

        val matchesByKey = linkedMapOf<String, MutableList<Pair<OfflineGroup, SeriesMatch>>>()
        val standalone = mutableListOf<OfflineGroup>()

        for (album in albums) {
            val match = detectSeriesMatch(album)
            if (match != null) {
                val key = normalizeSeriesKey(match.seriesTitle)
                if (key.length >= 3) {
                    matchesByKey.getOrPut(key) { mutableListOf() }.add(album to match)
                } else {
                    standalone.add(album)
                }
            } else {
                standalone.add(album)
            }
        }

        val result = mutableListOf<OfflineGroup>()
        result.addAll(standalone)

        for ((seriesKey, entries) in matchesByKey) {
            if (entries.size < 2) {
                // Single standalone album with a year in title (e.g. "MTV Unplugged 1994") stays standalone!
                result.add(entries.first().first)
                continue
            }
            // Prefer clean Polish-diacritic display title without "(25CDs)" or "Skladanka " noise
            val seriesDisplayName = entries
                .map { cleanBoxsetSeriesName(it.second.seriesTitle) }
                .maxByOrNull { name ->
                    val diacritics = name.count { it > '\u007F' } * 15
                    val prefixPenalty = if (name.startsWith("skladanka ", ignoreCase = true) || name.startsWith("składanka ", ignoreCase = true)) -25 else 0
                    diacritics + prefixPenalty + name.length
                }
                ?: cleanBoxsetSeriesName(entries.first().second.seriesTitle)

            // Infer missing years for chronological yearly boxsets (e.g. "1982 · CD1", "CD2", "1984 · CD03", "CD4"
            // -> "1983 · CD2", "1985 · CD4" ... "2006 · CD25") when >= 2 discs prove a strict 1-year-per-disc invariant.
            val enrichedLabels = inferMissingSeriesYears(entries.map { it.second.childLabel })
            val enrichedEntries = entries.mapIndexed { idx, (album, match) ->
                album to match.copy(childLabel = enrichedLabels[idx])
            }

            // If most children carry a disc/CD number (e.g. "1982 · CD1", "1983 · CD2", "1984 · CD03", "1985 · CD4"),
            // sort numerically by disc number (1, 2, 3, 4 ... 25) so mixed year+CD labels never clump apart!
            val discNumbers = enrichedEntries.map { (_, m) -> extractDiscNumber(m.childLabel) }
            val useDiscOrder = discNumbers.count { it != null } >= (enrichedEntries.size * 2) / 3

            val sortedChildren = enrichedEntries
                .sortedWith { a, b ->
                    if (useDiscOrder) {
                        val da = extractDiscNumber(a.second.childLabel) ?: Int.MAX_VALUE
                        val db = extractDiscNumber(b.second.childLabel) ?: Int.MAX_VALUE
                        if (da != db) da.compareTo(db)
                        else naturalCompare(a.second.childLabel, b.second.childLabel)
                    } else {
                        naturalCompare(a.second.childLabel, b.second.childLabel)
                    }
                }
                .map { (album, match) ->
                    album.copy(title = match.childLabel.ifBlank { album.title })
                }
            val allTracks = sortedChildren.flatMap { it.tracks }
            val cover = sortedChildren.firstOrNull { it.artworkPath.isNotBlank() }?.artworkPath ?: ""
            result.add(
                OfflineGroup(
                    id = "collection:$seriesKey",
                    title = seriesDisplayName,
                    subtitle = "${sortedChildren.size} ${polishDiscPlural(sortedChildren.size)} · ${allTracks.size} ${polishTrackPlural(allTracks.size)}",
                    tracks = allTracks,
                    artworkPath = cover,
                    subGroups = sortedChildren
                )
            )
        }
        return result
    }

    private fun extractDiscNumber(label: String): Int? =
        DISC_NUMBER_EXTRACT_REGEX.find(label)?.groupValues?.getOrNull(1)?.toIntOrNull()

    private fun extractYear(label: String): Int? =
        YEAR_IN_TEXT_REGEX.find(label)?.groupValues?.getOrNull(1)?.toIntOrNull()

    /**
     * Infers missing release years on un-yeared discs inside a chronological yearly boxset.
     * Requires at least 2 distinct anchored discs proving an identical linear offset (`year - discNumber == const`),
     * e.g. `1982 · CD1`, `1984 · CD03`, `1986 · CD05` -> offset `1981` -> `CD2` becomes `1983 · CD2`, `CD4` -> `1985 · CD4`.
     * Never invents years on regular multi-disc albums (`CD1`, `CD2`) or non-linear anthologies.
     */
    internal fun inferMissingSeriesYears(labels: List<String>): List<String> {
        if (labels.size < 2) return labels
        val parsed = labels.map { lbl ->
            Triple(lbl, extractDiscNumber(lbl), extractYear(lbl))
        }
        val anchored = parsed.filter { it.second != null && it.third != null }
        val distinctAnchoredDiscs = anchored.mapNotNull { it.second }.distinct()
        if (distinctAnchoredDiscs.size < 2) return labels

        val offsets = anchored.map { it.third!! - it.second!! }.distinct()
        if (offsets.size != 1) return labels

        val offset = offsets.first()
        if (offset !in 1900..2030) return labels

        return parsed.map { (lbl, disc, year) ->
            if (disc != null && year == null && lbl.isNotBlank()) {
                val inferredYear = disc + offset
                if (inferredYear in 1950..2035) "$inferredYear · $lbl" else lbl
            } else {
                lbl
            }
        }
    }

    private fun detectSeriesMatch(album: OfflineGroup): SeriesMatch? {
        val sample = album.tracks.firstOrNull() ?: return null

        // 1. Nested subfolder path FIRST: if all discs physically live inside one parent boxset folder
        //    (e.g. "25 lat Listy Przebojów Trójki (25CDs) / CD2"), keep EVERY disc in that folder unified
        //    under one clean series even when individual MP3 ID3 tags vary across discs!
        val subPath = sample.subFolderName.trim()
        val pathSep = when {
            subPath.contains(" / ") -> " / "
            subPath.contains(" · ") -> " · "
            else -> null
        }
        if (pathSep != null) {
            val rawParent = subPath.substringBeforeLast(pathSep).trim()
            val cleanParent = cleanBoxsetSeriesName(rawParent)
            val leaf = subPath.substringAfterLast(pathSep).trim()
            if (cleanParent.length >= 3 && leaf.isNotBlank() && normalizeSeriesKey(cleanParent) !in GENERIC_ROOT_FOLDERS) {
                val peeled = peelEditionSuffixesFromTitle(album.title)
                val baseLabel = when {
                    peeled != null -> peeled.second
                    ArtworkCacheManager.isGenericOrBareYearAlbumName(album.title) -> leaf
                    else -> extractShortChildLabel(album.title, cleanParent).ifBlank { leaf }
                }
                val childLabel = if (extractYear(baseLabel) == null) {
                    val leafYear = extractYear(leaf)
                    if (leafYear != null) "$leafYear · $baseLabel" else baseLabel
                } else {
                    baseLabel
                }
                return SeriesMatch(seriesTitle = cleanParent, childLabel = childLabel)
            }
        }

        // 2. ID3 Album Title multi-suffix peeling (handles "Skladanka 25 lat listy przebojow Trojki CD1 1982",
        //    "The Wall (CD 1/2)", "Męskie Granie 2021 Vol. 2" even when files sit flat without nested folders!)
        val peeled = peelEditionSuffixesFromTitle(album.title)
        if (peeled != null) {
            val (series, edition) = peeled
            if (series.length >= 3 && normalizeSeriesKey(series) !in GENERIC_ROOT_FOLDERS) {
                return SeriesMatch(seriesTitle = series, childLabel = edition)
            }
        }

        // 3. Dedicated non-generic root folder containing bare-year / volume albums (e.g. folder "25 lat..." -> "1982", "1983")
        val rawRoot = sample.folderName.trim()
        val cleanRoot = cleanBoxsetSeriesName(rawRoot)
        if (cleanRoot.length >= 3 && normalizeSeriesKey(cleanRoot) !in GENERIC_ROOT_FOLDERS) {
            val allInSameRoot = album.tracks.all { it.folderName.equals(rawRoot, ignoreCase = true) }
            if (allInSameRoot && (
                    ArtworkCacheManager.isGenericOrBareYearAlbumName(album.title) ||
                        ArtworkCacheManager.isGenericOrBareYearAlbumName(subPath)
                    )
            ) {
                val childLabel = if (ArtworkCacheManager.isGenericOrBareYearAlbumName(album.title)) {
                    album.title.trim()
                } else {
                    subPath.ifBlank { album.title.trim() }
                }
                return SeriesMatch(seriesTitle = cleanRoot, childLabel = childLabel)
            }
        }

        return null
    }

    private fun extractShortChildLabel(fullTitle: String, parentPrefix: String): String {
        val peeled = peelEditionSuffixesFromTitle(fullTitle)
        if (peeled != null) return peeled.second
        val stripped = if (fullTitle.startsWith(parentPrefix, ignoreCase = true)) {
            fullTitle.substring(parentPrefix.length).trim().trimStart('-', '–', '—', '·', '/', ':').trim()
        } else fullTitle
        return stripped.ifBlank { fullTitle }
    }

    private fun naturalCompare(a: String, b: String): Int {
        val ta = NATURAL_TOKEN_REGEX.findAll(a.lowercase()).map { it.value }.toList()
        val tb = NATURAL_TOKEN_REGEX.findAll(b.lowercase()).map { it.value }.toList()
        val len = minOf(ta.size, tb.size)
        for (i in 0 until len) {
            val na = ta[i].toLongOrNull()
            val nb = tb[i].toLongOrNull()
            val cmp = if (na != null && nb != null) na.compareTo(nb) else ta[i].compareTo(tb[i])
            if (cmp != 0) return cmp
        }
        return ta.size.compareTo(tb.size)
    }

    private fun polishDiscPlural(count: Int): String {
        val mod10 = count % 10
        val mod100 = count % 100
        return when {
            count == 1 -> "płyta"
            mod10 in 2..4 && mod100 !in 12..14 -> "płyty"
            else -> "płyt"
        }
    }

    fun extractSingles(
        tracks: List<OfflineTrack>,
        sortOrder: OfflineSortOrder
    ): List<OfflineTrack> {
        val albumCounts = tracks
            .map { it.album.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()

        val singles = tracks.filter { t ->
            val albumKey = t.album.trim().lowercase()
            albumKey.isEmpty() ||
                looksLikeSingleMarker(albumKey) ||
                looksLikeSingleMarker(t.folderName) ||
                looksLikeSingleMarker(t.subFolderName) ||
                (albumCounts[albumKey] ?: 0) == 1
        }
        return sortTracks(singles, sortOrder)
    }

    fun sortTracks(
        tracks: List<OfflineTrack>,
        sortOrder: OfflineSortOrder
    ): List<OfflineTrack> {
        return when (sortOrder) {
            OfflineSortOrder.NAME_ASC -> tracks.sortedBy { it.title.lowercase() }
            OfflineSortOrder.NAME_DESC -> tracks.sortedByDescending { it.title.lowercase() }
            OfflineSortOrder.ARTIST_ASC -> tracks.sortedWith(
                compareBy({ normalizeArtist(it.artist).lowercase() }, { it.album.lowercase() }, { it.title.lowercase() })
            )
            OfflineSortOrder.ALBUM_ASC -> tracks.sortedWith(
                compareBy({ it.album.ifBlank { "zzz" }.lowercase() }, { it.trackNumber }, { it.title.lowercase() })
            )
            OfflineSortOrder.DURATION_DESC -> tracks.sortedByDescending { it.durationMs }
            OfflineSortOrder.COUNT_DESC -> tracks.sortedBy { it.title.lowercase() }
        }
    }

    private fun sortGroups(
        groups: List<OfflineGroup>,
        sortOrder: OfflineSortOrder
    ): List<OfflineGroup> {
        return when (sortOrder) {
            OfflineSortOrder.NAME_DESC -> groups.sortedByDescending { it.title.lowercase() }
            OfflineSortOrder.COUNT_DESC -> groups.sortedByDescending { it.trackCount }
            OfflineSortOrder.ARTIST_ASC -> groups.sortedBy { it.subtitle.lowercase() }
            OfflineSortOrder.DURATION_DESC -> groups.sortedByDescending { g -> g.tracks.sumOf { it.durationMs } }
            else -> groups.sortedBy { it.title.lowercase() }
        }
    }

    private fun normalizeArtist(raw: String): String =
        raw.trim().ifBlank { UNKNOWN_ARTIST }

    private fun looksLikeSingleMarker(text: String): Boolean {
        val lower = text.lowercase()
        return lower == "single" ||
            lower == "singles" ||
            lower.contains("single") ||
            lower.contains("singiel") ||
            lower.contains("luźne") ||
            lower.contains("luzne")
    }

    private fun polishTrackPlural(count: Int): String {
        val mod10 = count % 10
        val mod100 = count % 100
        return when {
            count == 1 -> "utwór"
            mod10 in 2..4 && mod100 !in 12..14 -> "utwory"
            else -> "utworów"
        }
    }
}
