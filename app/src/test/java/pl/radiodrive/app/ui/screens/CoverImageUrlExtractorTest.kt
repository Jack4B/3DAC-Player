package pl.radiodrive.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.data.ArtworkCacheManager

class CoverImageUrlExtractorTest {

    @Test
    fun extractsDirectImageUrlFromGoogleImgresAndBlocksStoreLinks() {
        val imgres = "https://www.google.com/imgres?imgurl=https%3A%2F%2Fwoblink.com%2Fcover.jpg&imgrefurl=https%3A%2F%2Fwww.empik.com%2Fksiazka&tbnid=123"
        assertEquals("https://woblink.com/cover.jpg", GoogleImagesUrlGuard.extractDirectImageUrl(imgres))
        assertFalse(GoogleImagesUrlGuard.isAllowedSearchNavigation(imgres))
    }

    @Test
    fun blocksExternalStoreDomainsAndAllowsGoogleSearch() {
        assertFalse(GoogleImagesUrlGuard.isAllowedSearchNavigation("https://www.empik.com/ostatnie-zyczenie,p1234"))
        assertFalse(GoogleImagesUrlGuard.isAllowedSearchNavigation("https://allegro.pl/oferta/wiedzmin-123"))
        assertFalse(GoogleImagesUrlGuard.isAllowedSearchNavigation("https://lubimyczytac.pl/ksiazka/1234"))
        assertTrue(GoogleImagesUrlGuard.isAllowedSearchNavigation("https://www.google.com/search?udm=2&q=wiedzmin"))
        assertTrue(GoogleImagesUrlGuard.isAllowedSearchNavigation("https://consent.google.com/m?continue=..."))
    }

    @Test
    fun parsesBingDirectImageUrlsIgnoringStorePageLinks() {
        val sampleHtml = """
            m="{&quot;purl&quot;:&quot;https://www.empik.com/store-page&quot;,&quot;murl&quot;:&quot;https://woblink.com/cover1.jpeg&quot;,&quot;turl&quot;:&quot;https://tse1.mm.bing.net/th/id/1&quot;}"
            m="{&quot;purl&quot;:&quot;https://allegro.pl/oferta&quot;,&quot;murl&quot;:&quot;https://a.allegroimg.com/original/cover2.jpg&quot;,&quot;turl&quot;:&quot;https://tse2.mm.bing.net/th/id/2&quot;}"
        """.trimIndent()

        val candidates = ArtworkCacheManager.parseBingDirectImageCandidates(sampleHtml, 10)
        assertEquals(2, candidates.size)
        assertEquals("https://woblink.com/cover1.jpeg", candidates[0].url)
        assertEquals("https://tse1.mm.bing.net/th/id/1", candidates[0].thumbnailUrl)
        assertEquals("https://a.allegroimg.com/original/cover2.jpg", candidates[1].url)
    }
}
