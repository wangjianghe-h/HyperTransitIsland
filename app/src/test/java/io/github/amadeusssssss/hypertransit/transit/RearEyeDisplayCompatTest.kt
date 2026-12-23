package io.github.amadeusssssss.hypertransit.transit

import io.github.amadeusssssss.hypertransit.TransitContract
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RearEyeDisplayCompatTest {
    private fun focus() = JSONObject().put("scene", "template_v2")
    private fun wrap(f: JSONObject = focus(), display: String? = "{\"v\":1,\"title\":\"station\"}",
                     enabled: Boolean = true, pkg: String = TransitContract.PKG_AMAP,
                     owner: String? = TransitContract.OWNER_VALUE, channel: String = TransitContract.CHANNEL_ID,
                     present: Boolean = false): String? =
        RearEyeDisplayCompat.envelope(enabled, pkg, channel, owner, present, f, display)
    private fun body(value: String?) = JSONObject(requireNotNull(value)).getJSONObject("rear_param_v1")

    @Test fun exactEnvelopeNoRouteOverrideOrOfficialJsonModification() {
        val f = focus().put("ticker", "unchanged")
        val before = f.toString()
        val r = body(wrap(f))
        assertEquals(setOf("ht_transit_display"), r.keys().asSequence().toSet())
        assertEquals("station", r.getJSONObject("ht_transit_display").getString("title"))
        assertEquals(before, f.toString())
        assertFalse(r.has("business"))
    }

    @Test fun disabledOrNotOurNotificationOrAnyExistingRearAlwaysSkips() {
        assertNull(wrap(enabled = false)); assertNull(wrap(pkg = "not.amap"))
        assertNull(wrap(channel = "another")); assertNull(wrap(owner = null))
        assertNull(wrap(owner = "someone_else")); assertNull(wrap(present = true))
        assertNull(wrap(focus().put("scene", "other")))
        assertNull(wrap(focus().put("business", "other")))
        assertNull(wrap(focus().put("business", JSONObject.NULL)))
        assertNotNull(wrap(focus().put("business", "")))
        val own = body(wrap(focus().put("business", "hyper_transit_island")))
        assertFalse(own.has("business"))
    }

    @Test fun missingBadOrUnsupportedDisplayGivesExplicitEmptyObject() {
        for (d in listOf(null, "", "bad", "[]", "{}", "{\"v\":2}", "{\"v\":\"1\"}", "{\"v\":1.5}")) {
            assertEquals(0,body(wrap(display = d)).getJSONObject("ht_transit_display").length())
        }
    }

    // Model of the four controls read by the inspected rear host, not a device test.
    private fun host(focusRoot: JSONObject, rear: JSONObject?): List<Boolean> {
        val p = focusRoot.getJSONObject("param_v2")
        val primary = rear ?: p
        return listOf(primary.optBoolean("disable_popup", false), primary.optBoolean("show_time_tip", true),
            primary.optBoolean("swipe_out_screen_listener", false),
            (rear?.optBoolean("enableFloat", false) ?: false) ||
            (rear?.optBoolean("enablefloat", false) ?: false) ||
            p.optBoolean("enableFloat",false) || focusRoot.optBoolean("enableFloat",false))
    }
    @Test fun hostControlStateAndFocusRootFallbackRemainEquivalent() {
        val keys = listOf("disable_popup", "show_time_tip", "swipe_out_screen_listener", "enableFloat", "enablefloat")
        val states = listOf<Boolean?>(null, false, true)
        for (a in states) for (b in states) for (c in states) for (d in states) for (e in states) for (top in states) {
            val f = focus(); keys.zip(listOf(a,b,c,d,e)).forEach { (k,v) -> if(v != null) f.put(k,v) }
            val outer=JSONObject().put("param_v2", f); if(top != null) outer.put("enableFloat",top)
            assertEquals(host(outer,null),host(outer,body(wrap(f))))
        }
        val malformed = focus().put("show_time_tip","bogus").put("disable_popup","true")
        val outer = JSONObject().put("param_v2",malformed)
        assertEquals(host(outer,null),host(outer,body(wrap(malformed))))
    }

    @Test fun explicitRouteOptInChangesExactlyOneRearMemberAndPreservesFocus() {
        fun run(f: JSONObject, payload: String?, enabled: Boolean = true, existing: Boolean = false, bind: Boolean): JSONObject? {
            return RearEyeDisplayCompat.envelope(enabled, TransitContract.PKG_AMAP, TransitContract.CHANNEL_ID,
                TransitContract.OWNER_VALUE, existing, f, payload, bind)?.let { JSONObject(it).getJSONObject("rear_param_v1") }
        }
        for (display in listOf(null, JSONObject().put("v",1).put("title","synthetic").toString())) {
            val f = focus().put("show_time_tip",false).put("enableFloat",true)
            val before=f.toString()
            val a = requireNotNull(run(f,display,bind=false)); val b = requireNotNull(run(f,display,bind=true))
            assertFalse(a.has("business"))
            assertEquals("hyper_transit_island", b.remove("business"))
            assertEquals(a.toString(), b.toString())
            assertEquals(before,f.toString())
            assertNull(run(f,display,enabled=false,bind=true))
            assertNull(run(f,display,existing=true,bind=true))
            assertNull(run(focus().put("business","other"), display,bind=true))
            assertNull(run(focus().put("scene","wrong_scene"), display,bind=true))
        }
    }
}
