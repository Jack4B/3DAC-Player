package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorBlockTest {
    // the shape sponsor.ajay.app answers a hash-prefix query with (several videos share the prefix)
    private val json = """[
      {"videoID":"otherVideo1","segments":[{"category":"sponsor","actionType":"skip","segment":[0,30.0]}]},
      {"videoID":"xmn88gyFxsk","segments":[
        {"category":"sponsor","actionType":"skip","segment":[52.4,68.9],"UUID":"a"},
        {"category":"intro","actionType":"skip","segment":[0,12.0],"UUID":"b"},
        {"category":"selfpromo","actionType":"mute","segment":[100,120],"UUID":"c"},
        {"category":"interaction","actionType":"skip","segment":[300,300.5],"UUID":"d"}]}
    ]"""

    @Test
    fun onlyThisVideoAndChosenCategories() {
        val segs = SponsorBlock.parse(json, "xmn88gyFxsk", SponsorBlock.DEFAULT_CATEGORIES)
        // intro not chosen, "mute" is not a skip, half a second is too short
        assertEquals(listOf(SponsorBlock.Segment(52_400, 68_900, "sponsor")), segs)
        val withIntro = SponsorBlock.parse(json, "xmn88gyFxsk", SponsorBlock.DEFAULT_CATEGORIES + "intro")
        assertEquals(listOf("intro", "sponsor"), withIntro.map { it.category })
        assertTrue(SponsorBlock.parse("not json", "x", SponsorBlock.DEFAULT_CATEGORIES).isEmpty())
    }

    @Test
    fun skipWindowAndPrivacyPrefix() {
        val segs = listOf(SponsorBlock.Segment(52_400, 68_900, "sponsor"))
        assertEquals(segs[0], SponsorBlock.segmentAt(segs, 53_000))
        // inside its last second there is nothing worth jumping over
        assertNull(SponsorBlock.segmentAt(segs, 68_200))
        assertNull(SponsorBlock.segmentAt(segs, 10_000))
        // only 4 hex characters of the id's SHA-256 are sent
        assertEquals(4, SponsorBlock.hashPrefix("xmn88gyFxsk").length)
        assertEquals("Sponsor", SponsorBlock.label("sponsor"))
    }

    @Test
    fun settingsSurviveEncoding() {
        val e = ExtrasSettings(sponsorBlock = false, sponsorBlockCategories = listOf("sponsor", "intro"))
        val back = ExtrasSettings.decode(e.encode())
        assertEquals(false, back.sponsorBlock)
        assertEquals(listOf("sponsor", "intro"), back.sponsorBlockCategories)
        assertEquals(true, ExtrasSettings.decode("{}").sponsorBlock)
    }

    @Test
    fun touchingPartsBecomeOneJump() {
        // the case from a real log: sponsor 84–171 s, then self-promotion 171–223 s
        val json = """[{"videoID":"LfKEECWV0-A","segments":[
          {"category":"sponsor","actionType":"skip","segment":[84.2,171.0]},
          {"category":"selfpromo","actionType":"skip","segment":[171.4,223.0]},
          {"category":"interaction","actionType":"skip","segment":[600,612]}]}]"""
        val segs = SponsorBlock.parse(json, "LfKEECWV0-A", SponsorBlock.DEFAULT_CATEGORIES)
        assertEquals(2, segs.size)
        assertEquals(84_200L, segs[0].startMs)
        assertEquals(223_000L, segs[0].endMs)
        assertEquals("Sponsor, Autopromocja", SponsorBlock.label(segs[0]))
        assertEquals("Przypomnienia o subskrypcji", SponsorBlock.label(segs[1]))
        // overlapping parts keep the later end; a part inside another changes nothing
        val merged = SponsorBlock.merge(listOf(
            SponsorBlock.Segment(10_000, 50_000, "sponsor"),
            SponsorBlock.Segment(20_000, 30_000, "selfpromo"),
            SponsorBlock.Segment(52_000, 60_000, "intro")
        ))
        assertEquals(listOf(SponsorBlock.Segment(10_000, 50_000, "sponsor", listOf("sponsor", "selfpromo")), SponsorBlock.Segment(52_000, 60_000, "intro")), merged)
    }
}
