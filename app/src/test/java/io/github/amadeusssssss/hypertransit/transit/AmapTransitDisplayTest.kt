package io.github.amadeusssssss.hypertransit.transit

import io.github.amadeusssssss.hypertransit.TransitContract
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AmapTransitDisplayTest {
    private fun display(model: AmapTransitFocus.Model, kind: String = AmapTransitCard.Card.KIND_WAITING,
                        param: JSONObject = JSONObject()) =
        JSONObject(requireNotNull(AmapTransitDisplay.encode(kind, model, param)))

    @Test fun preservesWaitingAndAlternativeBus() {
        val d = display(AmapTransitFocus.Model(
            title = "南门站", eta = "10:15", iconMain = "886", iconBus = true, contentPre = "往花城",
            subText1 = "2分钟", subText2 = "距1站",
            footerPill = AmapTransitFocus.PillSpec("45", 0, true), footerDir = "往花城",
            footerCountdown = AmapTransitFocus.Countdown(text1 = "5分钟", text2 = "距3站")))
        assertEquals("10:15", d.getString("eta"))
        assertEquals("886", d.getString("iconMain"))
        assertEquals("距1站", d.getString("subText2"))
        assertEquals("45", d.getJSONObject("footerPill").getString("text"))
        assertEquals("往花城", d.getString("footerDir"))
        assertEquals("5分钟", d.getJSONObject("footerCountdown").getString("text1"))
        assertEquals("距3站", d.getJSONObject("footerCountdown").getString("text2"))
    }

    @Test fun preservesServiceMessageAndMissingValues() {
        val d = display(AmapTransitFocus.Model(
            subText1 = "已停运(首06:20)", subWarn1 = true, subText2 = "3,16,26站台门"))
        assertEquals("已停运(首06:20)", d.getString("subText1"))
        assertTrue(d.getBoolean("subWarn1"))
        assertEquals("3,16,26站台门", d.getString("subText2"))
        assertEquals("", d.getString("eta"))
        assertFalse(d.has("footerPill"))
        assertFalse(d.has("progress"))
    }

    @Test fun passesThroughAllBadges() {
        for (badge in AmapTransitFocus.BadgeKind.values()) {
            val d = display(AmapTransitFocus.Model(badgeKind = badge), AmapTransitCard.Card.KIND_WALK)
            assertEquals(badge.name, d.getString("badgeKind"))
            assertEquals(AmapTransitCard.Card.KIND_WALK, d.getString("kind"))
        }
    }

    @Test fun keepsLegProgressSeparateFromTrackAndLeavesTemplateUntouched() {
        val legs = listOf(AmapTransitFocus.TrackSegment("102路", 0, 6, true),
            AmapTransitFocus.TrackSegment("2号线", 0, 5, false))
        val param = JSONObject().put("progressInfo", JSONObject().put("progress", 85))
        val original = param.toString()
        val d = display(AmapTransitFocus.Model(track = AmapTransitFocus.TrackSpec(legs, 5.1f, false)),
            AmapTransitCard.Card.KIND_RIDING, param)
        assertEquals(85, d.getInt("progress"))
        val track = d.getJSONObject("track")
        assertEquals(5.1, track.getDouble("doneStops"), 0.001)
        assertEquals(6, track.getJSONArray("segments").getJSONObject(0).getInt("stops"))
        assertEquals("2号线", track.getJSONArray("segments").getJSONObject(1).getString("shortName"))
        assertEquals("ht_transit_display", TransitContract.EXTRA_DISPLAY)
        assertNull(AmapTransitDisplay.encode(AmapTransitCard.Card.KIND_RIDING, null, param))
        assertEquals(original, param.toString())
    }

    @Test fun distinguishesMissingProgressFromTheRealEndpoints() {
        val model = AmapTransitFocus.Model()
        assertFalse(display(model).has("progress"))
        assertFalse(display(model, param = JSONObject().put("progressInfo", JSONObject())).has("progress"))
        for (percent in listOf(0, 1, 50, 99, 100)) {
            val p = JSONObject().put("progressInfo", JSONObject().put("progress", percent))
            assertEquals(percent, display(model, param = p).getInt("progress"))
        }
        for (invalid in listOf(-1, 101)) {
            val p = JSONObject().put("progressInfo", JSONObject().put("progress", invalid))
            assertFalse(display(model, param = p).has("progress"))
        }
    }

    @Test fun onlyExportsDisplayFieldsAndNeverMirrorsTheInputPayload() {
        val marker = "unused-by-display-sentinel"
        val p = JSONObject()
            .put("rawNavigation", JSONObject().put("lat", marker).put("routeId", marker))
            .put("privateFutureField", marker)
            .put("progressInfo", JSONObject().put("progress", 0).put("lng", marker))
        val displayModel = AmapTransitFocus.Model(
            title = "station", titlePill = AmapTransitFocus.PillSpec("exit", 1, false),
            contentPill = AmapTransitFocus.PillSpec("next", 2, true),
            footerPill = AmapTransitFocus.PillSpec("bus", 3, true),
            footerCountdown = AmapTransitFocus.Countdown(text1 = "arriving"),
            track = AmapTransitFocus.TrackSpec(
                listOf(AmapTransitFocus.TrackSegment("A", 4, 3, true)), 2f, false))
        val d = display(displayModel, param = p)
        val allowed = setOf(
            "v", "kind", "badgeKind", "iconMain", "iconSub", "iconBus", "iconColor",
            "pillLeftText", "prefix", "title", "titlePill", "eta", "contentPre",
            "contentPill", "contentPost", "contentWarn", "contentDanger", "subText1",
            "subText2", "subWarn1", "footerPill", "footerDir", "footerCountdown", "progress", "track")
        assertEquals(allowed, d.keys().asSequence().toSet())
        for (key in listOf("titlePill", "contentPill", "footerPill")) {
            assertEquals(setOf("text", "color", "isBus"), d.getJSONObject(key).keys().asSequence().toSet())
        }
        assertEquals(setOf("text1", "text2", "warn1"), d.getJSONObject("footerCountdown").keys().asSequence().toSet())
        val track = d.getJSONObject("track")
        assertEquals(setOf("segments", "doneStops", "atTransfer"), track.keys().asSequence().toSet())
        assertEquals(setOf("shortName", "color", "stops", "isBus"),
            track.getJSONArray("segments").getJSONObject(0).keys().asSequence().toSet())
        assertFalse(d.toString().contains(marker))
    }
}
