package io.github.amadeusssssss.hypertransit.transit

import io.github.amadeusssssss.hypertransit.TransitContract
import org.json.JSONException
import org.json.JSONObject

/** Personal build-time opt-in. Never takes ownership of another notification or its rear route. */
internal object RearEyeDisplayCompat {
    const val EXTRA = "miui.rear.param"
    private const val CARD = "hyper_transit_island" // registered non-renameable card; never override an existing route

    // encodedDisplay is produced locally by AmapTransitDisplay; never read it from a third-party bundle.
    fun envelope(enabled: Boolean, pkg: String, channel: String, owner: String?,
                 existingRearKey: Boolean, focus: JSONObject, encodedDisplay: String?, bindTargetForAB: Boolean = false): String? {
        if (!enabled || existingRearKey || pkg != TransitContract.PKG_AMAP ||
            channel != TransitContract.CHANNEL_ID || owner != TransitContract.OWNER_VALUE ||
            focus.opt("scene") != "template_v2") return null
        if (focus.has("business")) {
            val explicit = focus.opt("business") as? String ?: return null
            if (explicit.isNotBlank() && explicit != CARD) return null
        }
        val parsed = try { encodedDisplay?.let { JSONObject(it) } } catch (_: JSONException) { null }
        val version = parsed?.opt("v")
        val display = if (version is Number && version.toDouble() == 1.0) parsed else JSONObject()
        val rear = JSONObject().put(TransitContract.EXTRA_DISPLAY, display)
        if (bindTargetForAB) rear.put("business", CARD)
        // With a valid rear envelope the host stops inheriting these three flags from param_v2.
        // Mirror their effective values (including optBoolean defaults) only if they existed.
        fun copy(key: String, default: Boolean) {
            if (focus.has(key)) rear.put(key, focus.optBoolean(key, default))
        }
        copy("disable_popup", false)
        copy("show_time_tip", true)
        copy("swipe_out_screen_listener", false)
        // Do not promote a lowercase enablefloat from the focus payload: in r409 that spelling
        // is only recognized in a rear payload. With both rear spellings absent, the original
        // param_v2.enableFloat and outer focus.enableFloat remain authoritative.
        return JSONObject().put("rear_param_v1", rear).toString()
    }
}
