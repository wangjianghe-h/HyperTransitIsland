package io.github.amadeusssssss.hypertransit.transit

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AmapTransitRearTest {
    private fun details(kind: String, m: AmapTransitFocus.Model): JSONObject {
        val p = JSONObject().put("ticker", "unchanged")
        val c = AmapTransitCard.Card().also { it.kind = kind }
        AmapTransitRear.attach(p, c, m, null)
        assertEquals("unchanged", p.getString("ticker"))
        return p.getJSONObject("htiRear")
    }

    private fun leg(stops: Int, type: String, name: String, current: Boolean) = JSONObject()
        .put("transportType", type).put("lineName", name).put("isCurrent", current).put("rearStopsKnown", true)
        .put("lineBgColor", "#0065B3")
        .put("via_st_list", JSONArray().apply {
            repeat(stops - 1) { put(JSONObject().put("name", "中间站")) }
        })

    private fun payload(legs: JSONArray, kind: String = "3", pct: Double? = null,
                        observed: Any? = null) = JSONObject()
        .put("status", kind).put("naviInfo", legs).apply {
            if (pct != null) put("legPercent", pct)
            if (observed != null) put("rearObservedRemain", observed)
        }

    private fun render(raw: JSONObject): Pair<JSONObject, String> {
        val t = AmapTransitCard.Trip.parse(raw)
        val c = requireNotNull(AmapTransitCard.of(t))
        val model = requireNotNull(AmapTransitFocus.modelOf(t, c))
        val p = JSONObject().put("ticker", "unchanged")
        AmapTransitRear.attach(p, c, model, t)
        assertEquals("unchanged", p.getString("ticker"))
        return p.getJSONObject("htiRear") to AmapTransitRear.progressKey(t, model.track)
    }

    @Test fun entityPropagatesOnlyCorroboratedCounts() {
        val caps = JSONArray().put(JSONObject().put("capsuleType", "2").put("text", "3号线"))
        val plan = JSONObject().put("segmentlist", JSONArray().put(JSONObject()
            .put("bus_key_name", "3号线").put("bustype", "2")
            .put("via_st_list", JSONArray().put(JSONObject().put("name", "中间站")))))
        fun build(live: AmapTransitEntity.Live?) = AmapTransitEntity.build(
            plan, caps, null, 0, "3", live, null, "", "", "test")
        assertTrue(AmapTransitEntity.fits(plan, caps))
        assertEquals(2, build(null).getJSONArray("naviInfo").getJSONObject(0).getInt("remainStations"))
        assertEquals("-1", render(build(null)).first.getString("progress"))
        assertEquals("-1", render(build(AmapTransitEntity.Live(2, -1.0, "", JSONArray()))).first.getString("progress"))
        val live = AmapTransitEntity.Live(1, -1.0, "", JSONArray(), 1)
        assertEquals("50", render(build(live)).first.getString("progress"))
    }

    @Test fun rawCardOrReminderMustConfirmAWholeCount() {
        val legs = JSONArray().put(leg(2, "1", "18路", true))
        fun check(raw: Any, resolved: Int, fromCard: Boolean): String {
            val source = JSONObject().put(if (fromCard) "remainStations" else "remainStopNum", raw)
            val observed = AmapTransitEntity.rearObservedRemain(resolved, true,
                source.takeIf { fromCard }, source.takeUnless { fromCard }, -1, -1)
            return render(payload(legs, observed = observed)).first.getString("progress")
        }
        for (fromCard in listOf(true, false)) {
            assertEquals("-1", check(0.7, 0, fromCard))
            assertEquals("-1", check(1.6, 1, fromCard))
            assertEquals("-1", check("0.7", 0, fromCard))
            assertEquals("-1", check("", 0, fromCard))
            assertEquals("-1", check(JSONObject.NULL, 0, fromCard))
            assertEquals("-1", check(4294967296L, 0, fromCard))
            assertEquals("100", check(0, 0, fromCard))
            assertEquals("50", check("1", 1, fromCard))
        }
        assertEquals(-1, AmapTransitEntity.rearObservedRemain(0, false,
            JSONObject().put("remainStations", 0), null, -1, -1))
    }

    @Test fun missingPlanIsNotAOneStopPlan() {
        fun capsule(type: String, name: String) = JSONObject().put("capsuleType", type).put("text", name)
        val one = JSONArray().put(capsule("1", "18路"))
        val two = JSONArray().put(capsule("1", "18路")).put(capsule("2", "2号线"))
        val wrongPlan = JSONObject().put("segmentlist", JSONArray()
            .put(JSONObject().put("bustype", "1").put("bus_key_name", "其他线")))
        fun d(caps: JSONArray, cur: Int, ratio: Double, plan: JSONObject? = null) =
            render(AmapTransitEntity.build(plan, caps, null, cur, "3",
                AmapTransitEntity.Live(1, ratio, "", JSONArray(), 1), null, "", "", "test")).first
        assertEquals("50", d(one, 0, 0.5).getString("progress"))
        assertEquals("-1", d(one, 0, -1.0).getString("progress"))
        for (plan in listOf(null, wrongPlan)) {
            val half = d(two, 0, 0.5, plan)
            assertEquals("18路 → 2号线", half.getString("header"))
            assertEquals("-1", half.getString("progress"))
            assertFalse(half.has("track"))
            assertEquals("0", d(two, 0, 0.0, plan).getString("progress"))
            assertEquals("-1", d(two, 1, 0.0, plan).getString("progress"))
            assertEquals("100", d(two, 1, 1.0, plan).getString("progress"))
        }
        // Genuinely one stop per leg: complete, empty intermediate lists from matching plans.
        val plan = JSONObject().put("segmentlist", JSONArray()
            .put(JSONObject().put("bustype", "1").put("bus_key_name", "18路").put("via_st_list", JSONArray()))
            .put(JSONObject().put("bustype", "2").put("bus_key_name", "2号线").put("via_st_list", JSONArray())))
        val half = d(two, 0, 0.5, plan)
        assertEquals("25", half.getString("progress"))
        assertEquals(5000, half.getJSONObject("track").getInt("basisPoints"))
    }

    @Test fun showcasePublishesItsRealSyntheticItinerary() {
        // Use the same public showcase sequence, entities and zero-based indices as the phone.
        data class Sample(val index: Int, val label: String, val percent: Int, val active: Int,
                          val transfer: Int, val within: Int, val first: Int = 6, val second: Int = 5)
        val samples = listOf(
            Sample(5, "06 ", 14, 0, 0, 2500),
            Sample(6, "07 ", 46, 0, 0, 8500),
            Sample(7, "08 ", 95, 1, 0, 8800),
            Sample(8, "09a ", 55, 0, 1, 10000),
            Sample(9, "09b ", 45, 0, 1, 10000, first = 5, second = 6),
        )
        for (s in samples) {
            val step = AmapTransitShowcase.steps[s.index]
            assertTrue(step.label, step.label.startsWith(s.label))
            val raw = JSONObject(step.entity)
            val rear = render(raw).first
            val track = rear.getJSONObject("track")
            assertEquals(step.label, s.percent.toString(), rear.getString("progress"))
            assertEquals(step.label, s.first, track.getJSONObject("first").getInt("stops"))
            assertEquals(step.label, s.second, track.getJSONObject("second").getInt("stops"))
            assertEquals(step.label, s.active, track.getInt("active"))
            assertEquals(step.label, s.transfer, track.getInt("transfer"))
            assertEquals(step.label, s.within, track.getInt("basisPoints"))
            // A non-empty via_st_list alone is not evidence a real external list is complete.
            val legs = raw.getJSONArray("naviInfo")
            for (i in 0 until legs.length()) legs.getJSONObject(i).remove("rearStopsKnown")
            val unmarked = render(raw).first
            assertFalse(step.label, unmarked.has("track"))
            assertEquals(step.label, "-1", unmarked.getString("progress"))
            assertEquals(rear.getString("header"), unmarked.getString("header"))
        }
    }

    @Test fun endpointsAndMissingTelemetryAreNotDrawingCoordinates() {
        val legs = JSONArray().put(leg(1, "2", "3号线", true).put("remainStations", 1))
        fun renderAt(pct: Double? = null, count: Any? = null) = render(payload(legs, pct = pct, observed = count))
        val missing = renderAt()
        assertEquals("-1", missing.first.getString("progress")) // plan inserted remainStations=1
        assertEquals("0", renderAt(0.0).first.getString("progress"))
        assertEquals("100", renderAt(1.0).first.getString("progress"))
        assertEquals("50", renderAt(0.5).first.getString("progress"))
        assertNotEquals(missing.second, renderAt(0.0).second)
        assertNotEquals(renderAt(0.999).second, renderAt(1.0).second)
        for (bad in listOf(-1, 2, "", "0", 0.5, JSONObject.NULL))
            assertEquals("-1", renderAt(-1.0, bad).first.getString("progress"))
        assertEquals("100", renderAt(1.1, 0).first.getString("progress"))
        assertEquals("0", renderAt(count = 1).first.getString("progress"))
        assertEquals("50", renderAt(0.5, 0).first.getString("progress")) // live ratio wins
    }

    @Test fun preciseTransferTrackFromTrip() {
        fun route(second: Boolean, status: String = "3", pct: Double? = null, count: Int? = null): JSONObject {
            val legs = JSONArray().put(leg(6, "1", "102路", !second))
                .put(leg(1, "0", "", false))
                .put(leg(5, "2", "2号线", second))
            return render(payload(legs, status, pct, count)).first
        }
        val d = route(false, pct = 0.85)
        assertTrue(d.get("progress") is String)
        assertEquals("102路 → 2号线", d.getString("header"))
        assertEquals("46", d.getString("progress"))
        val track = d.getJSONObject("track")
        assertTrue(track.get("basisPoints") is Number)
        assertEquals(8500, track.getInt("basisPoints"))
        assertEquals(0, track.getInt("active"))
        assertEquals(6, track.getJSONObject("first").getInt("stops"))
        assertEquals(1, track.getJSONObject("first").getInt("bus"))
        assertEquals(5, track.getJSONObject("second").getInt("stops"))
        assertTrue(track.getJSONObject("second").getString("color").matches(Regex("#[0-9A-F]{6}")))
        val junction = route(false, "6").getJSONObject("track")
        assertEquals(1, junction.getInt("transfer"))
        assertEquals(0, junction.getInt("active"))
        assertEquals(10000, junction.getInt("basisPoints"))
        val endFirst = route(false, pct = 1.0)
        val startSecond = route(true, pct = 0.0)
        assertEquals("55", endFirst.getString("progress"))
        assertEquals("55", startSecond.getString("progress"))
        assertEquals(0, endFirst.getJSONObject("track").getInt("active"))
        assertEquals(1, startSecond.getJSONObject("track").getInt("active"))
        assertEquals(0, startSecond.getJSONObject("track").getInt("basisPoints"))
        assertEquals(8800, route(true, pct = 0.88).getJSONObject("track").getInt("basisPoints"))
        assertEquals("100", route(true, pct = 1.0).getString("progress"))
        assertEquals(6000, route(true, count = 2).getJSONObject("track").getInt("basisPoints"))
        val absent = route(true)
        assertFalse(absent.has("track"))
        assertEquals("102路 → 2号线", absent.getString("header"))
        assertEquals("-1", absent.getString("progress"))
    }

    @Test fun anonymousLegsKeepTheirWeightAndHaveReadableLabels() {
        val legs = JSONArray().put(leg(2, "1", "  ", true))
            .put(leg(3, "2", "", false).put("lineName", JSONObject.NULL))
        val result = render(payload(legs, pct = 1.0)).first
        assertEquals("公交 → 地铁", result.getString("header"))
        assertEquals("40", result.getString("progress"))
        assertEquals("地铁", result.getJSONObject("track").getJSONObject("second").getString("name"))
        legs.put(leg(1, "1", "18路", false))
        val three = render(payload(legs, pct = 1.0)).first
        assertEquals("公交 → 地铁 → 18路", three.getString("header"))
        assertEquals("33", three.getString("progress"))
        assertFalse(three.has("track"))
    }

    @Test fun multiBus() {
        val d = details("waiting", AmapTransitFocus.Model(
            title = "南门站", eta = "10:15", iconBus = true, contentPre = "往花城",
            subText1 = "2分钟", subText2 = "距1站",
            footerPill = AmapTransitFocus.PillSpec("45", 0, true), footerDir = "往花城",
            footerCountdown = AmapTransitFocus.Countdown(text1 = "5分钟", text2 = "距3站")))
        assertEquals(listOf("南门站","往花城","10:15到达","2分钟","距1站","45","往花城","5分钟 · 距3站"),
            listOf("header","caption","eta","main","description","nextLine","nextDir","nextInfo").map { d.getString(it) })
    }

    @Test fun noSyntheticTimes() {
        val d = details("waiting", AmapTransitFocus.Model(title = "青松站(C口)",
            subText1 = "已停运(首06:20)", subWarn1 = true, subText2 = "3,16,26站台门"))
        assertEquals("已停运", d.getString("main"))
        assertEquals("首06:20 · 3,16,26站台门", d.getString("description"))
        assertEquals("", d.getString("eta"))
        assertEquals("", d.getString("nextLine"))
        assertEquals("候车中", details("waiting", AmapTransitFocus.Model()).getString("main"))
        val param = JSONObject()
        AmapTransitRear.attach(param, AmapTransitCard.Card(), null, null)
        assertFalse(param.has("htiRear"))
    }

    @Test fun ridingAndAlerts() {
        val d = details("riding", AmapTransitFocus.Model(
            prefix = "即将换乘", title = "中心广场", contentPre = "步行至",
            contentPill = AmapTransitFocus.PillSpec("8号线", 0), contentPost = "东门站",
            subText1 = "左侧开门", track = AmapTransitFocus.TrackSpec(
                listOf(AmapTransitFocus.TrackSegment("3号线", 0, 4, false)), 2f, false)))
        assertEquals("步行至 8号线 东门站", d.getString("description"))
        assertEquals("左侧开门", d.getString("note"))
        assertEquals("-1", d.getString("progress"))
        assertFalse(d.has("track"))
        assertEquals("danger", details("off_route", AmapTransitFocus.Model(contentDanger = true)).getString("warning"))
    }
}
