package pl.radiodrive.app.data

import pl.radiodrive.app.model.RadioStation

object DefaultStations {
    const val RADIO_357_ID = "radio_357"

    val list: List<RadioStation> = listOf(
        RadioStation(
            id = RADIO_357_ID,
            code = "357",
            name = "Radio 357",
            // Direct RedCDN stream with preroll=0 (zero pre-roll ad!) + Revma backup
            streamUrl = "https://n-11-21.dcs.redcdn.pl/sc/o2/radio357/live/radio357_pr.livx?preroll=0",
            backupStreamUrl = "https://stream.rcs.revma.com/ye5kghkgcm0uv",
            subtitle = "Domyślna · Bez pre-roll · AAC",
            isAdFree = true,
            isTalkHeavy = true,
            faviconUrl = "https://radio357.pl/wp-content/uploads/2022/04/c5399c0d-1b8e-43d5-b23b-e5cef1857856.png",
            brandColorHex = 0xFFEA580C
        ),
        RadioStation(
            id = "radio_nowy_swiat",
            code = "RNŚ",
            name = "Radio Nowy Świat",
            streamUrl = "https://stream.rcs.revma.com/ypqt40u0x1zuv",
            backupStreamUrl = "https://stream.nowyswiat.online/mp3",
            subtitle = "Bez reklam · MP3",
            isAdFree = true,
            isTalkHeavy = true,
            faviconUrl = "https://dabplus.live/logo/ea4141ebdcca43ef81e6f8e7351b4309.png",
            brandColorHex = 0xFF1E293B
        ),
        RadioStation(
            id = "rmf_classic",
            code = "RMFC",
            name = "RMF Classic",
            // Interia stream emits exact START_AD_BREAK / STOP_AD_BREAK ICY markers!
            streamUrl = "http://rmfstream1.interia.pl:8000/rmf_classic",
            backupStreamUrl = "https://rs9-krk2.rmfstream.pl/RMFCLASSIC48",
            subtitle = "Muzyka filmowa · Sygnał START/STOP reklam",
            isAdFree = false,
            isTalkHeavy = false,
            faviconUrl = "https://www.rmfclassic.pl/dist-v2021/images/logo-ua.png?a",
            brandColorHex = 0xFFB45309
        ),
        RadioStation(
            id = "antyradio",
            code = "ANTY",
            name = "Antyradio",
            streamUrl = "https://n-4-4.dcs.redcdn.pl/sc/o2/Eurozet/live/antyradio.livx?preroll=0",
            backupStreamUrl = "https://an.cdn.eurozet.pl/ant-waw.mp3",
            subtitle = "Rock · Bez pre-roll + Filtr akustyczny",
            isAdFree = false,
            isTalkHeavy = false,
            faviconUrl = "https://gfx.antyradio.pl/design/antyradio/src/images/favicon/favicon_180x180.png",
            brandColorHex = 0xFFDC2626
        ),
        RadioStation(
            id = "pr3_trojka",
            code = "PR3",
            name = "Polskie Radio Trójka",
            streamUrl = "https://stream13.polskieradio.pl/pr3/pr3.sdp/playlist.m3u8",
            subtitle = "Program 3 · HLS · Filtr reklam",
            isAdFree = false,
            isTalkHeavy = true,
            faviconUrl = "https://static2.mytuner.mobi/media/tvos_radios/260/polskie-radio-program-iii-pr3-trojka.00c2edf5.png",
            brandColorHex = 0xFF27272A
        ),
        RadioStation(
            id = "pr2_dwojka",
            code = "PR2",
            name = "Polskie Radio Dwójka",
            streamUrl = "https://stream12.polskieradio.pl/pr2/pr2.sdp/playlist.m3u8",
            subtitle = "Kultura i jazz · HLS",
            isAdFree = false,
            isTalkHeavy = true,
            faviconUrl = "https://static.prsa.pl/images/f6a64c44-8b84-4e3f-8b50-8f03df25884a.jpg",
            brandColorHex = 0xFF1D4ED8
        ),
        RadioStation(
            id = "tok_fm",
            code = "TOK",
            name = "TOK FM",
            streamUrl = "https://radiostream.pl/tuba10-1.mp3",
            subtitle = "Informacje i publicystyka · Filtr reklam",
            isAdFree = false,
            isTalkHeavy = true,
            faviconUrl = "https://static.tokfm.pl/prodstatic360/img/logo_tokfm_fb.png",
            brandColorHex = 0xFFD97706
        ),
        RadioStation(
            id = "radio_zet",
            code = "ZET",
            name = "Radio ZET",
            streamUrl = "https://zt.cdn.eurozet.pl/zet-net.mp3",
            subtitle = "Przeboje · Filtr ICY + akustyczny",
            isAdFree = false,
            isTalkHeavy = false,
            faviconUrl = "https://gfx-player.radiozet.pl/design/player_radiozet/images/favicon/apple-touch-icon.png",
            brandColorHex = 0xFFE11D48
        )
    )

    fun resolveStations(
        patron357Url: String,
        customStations: List<RadioStation>,
        hiddenDefaultIds: Set<String> = emptySet()
    ): List<RadioStation> {
        val base = list
            .filter { it.id !in hiddenDefaultIds }
            .map { station ->
                if (station.id == RADIO_357_ID && patron357Url.isNotBlank()) {
                    station.copy(
                        streamUrl = patron357Url.trim(),
                        subtitle = "Domyślna · Strumień Patrona 357"
                    )
                } else {
                    station
                }
            }
        return base + customStations
    }
}
