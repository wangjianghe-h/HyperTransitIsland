package io.github.amadeusssssss.hypertransit.transit

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AmapTransitRearTest {
    private fun details(kind: String, m: AmapTransitFocus.Model): JSONObject {
        val p = JSONObject().put("ticker", "unchanged")
        val c = AmapTransitCard.Card().also { it.kind = kind }
        AmapTransitRear.attach(p, c, m)
        assertEquals("unchanged", p.getString("ticker"))
        return p.getJSONObject("htiRear")
    }

    @Test fun preciseTransferTrack() {
        val legs = listOf(AmapTransitFocus.TrackSegment("102路", 0xff246bff.toInt(), 6, true),
            AmapTransitFocus.TrackSegment("2号线", 0xff0065b3.toInt(), 5, false))
        fun route(done: Float, transfer: Boolean = false) =
            details(if (transfer) "transfer" else "riding", AmapTransitFocus.Model(
                track = AmapTransitFocus.TrackSpec(legs, done, transfer)))
        val d = route(5.1f)
        assertEquals("102路 → 2号线", d.getString("header"))
        assertEquals("46", d.getString("progress"))
        val track = d.getJSONObject("track")
        assertEquals(8500, track.getInt("basisPoints"))
        assertEquals(0, track.getInt("active"))
        assertEquals(6, track.getJSONObject("first").getInt("stops"))
        assertEquals(1, track.getJSONObject("first").getInt("bus"))
        assertEquals(5, track.getJSONObject("second").getInt("stops"))
        assertEquals("#0065B3", track.getJSONObject("second").getString("color"))
        val junction = route(6f, true).getJSONObject("track")
        assertEquals(1, junction.getInt("transfer"))
        assertEquals(10000, junction.getInt("basisPoints"))
        val after = route(10.4f).getJSONObject("track")
        assertEquals(1, after.getInt("active"))
        assertEquals(8800, after.getInt("basisPoints"))
        assertEquals(10000, route(12f).getJSONObject("track").getInt("basisPoints"))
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
        AmapTransitRear.attach(param, AmapTransitCard.Card(), null)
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
        assertEquals("50", d.getString("progress"))
        assertFalse(d.has("track"))
        assertEquals("danger", details("off_route", AmapTransitFocus.Model(contentDanger = true)).getString("warning"))
    }
}
