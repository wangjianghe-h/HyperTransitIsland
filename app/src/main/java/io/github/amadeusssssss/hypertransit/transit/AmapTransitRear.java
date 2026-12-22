package io.github.amadeusssssss.hypertransit.transit;

import org.json.JSONException;
import org.json.JSONObject;

/** Compact display-only extension for template_v2. Never forward raw navigation data. */
final class AmapTransitRear {
    private AmapTransitRear() {}

    private static JSONObject leg(AmapTransitFocus.TrackSegment s) throws JSONException {
        return new JSONObject()
                .put("name", s.getShortName())
                .put("stops", s.getStops())
                .put("bus", s.isBus() ? 1 : 0)
                .put("color", String.format(java.util.Locale.ROOT, "#%06X", s.getColor() & 0xffffff));
    }

    // Keep the original header and progress for older templates. Only the two-leg
    // layout needs this extra data. Progress within the active leg is in basis points.
    private static JSONObject twoLegTrack(AmapTransitFocus.TrackSpec track) throws JSONException {
        if (track == null || track.getSegments().size() != 2) return null;
        AmapTransitFocus.TrackSegment a = track.getSegments().get(0);
        AmapTransitFocus.TrackSegment b = track.getSegments().get(1);
        float done = track.getDoneStops();
        if (a.getStops() <= 0 || b.getStops() <= 0 || !Float.isFinite(done)) return null;
        boolean transfer = track.getAtTransfer();
        boolean second = !transfer && done > a.getStops();
        float fraction = transfer ? 1f : second
                ? (done - a.getStops()) / b.getStops() : done / a.getStops();
        return new JSONObject()
                .put("first", leg(a)).put("second", leg(b))
                .put("active", second ? 1 : 0)
                .put("transfer", transfer ? 1 : 0)
                .put("basisPoints", Math.round(10000f * Math.max(0f, Math.min(1f, fraction))));
    }

    private static String join(String separator, String... values) {
        StringBuilder s = new StringBuilder();
        for (String value : values) {
            if (value == null || value.trim().isEmpty()) continue;
            if (s.length() > 0) s.append(separator);
            s.append(value.trim().replace('\n', ' '));
        }
        return s.toString();
    }

    static void attach(JSONObject param, AmapTransitCard.Card card, AmapTransitFocus.Model m) {
        if (m == null) return;
        try {
            String kind = card.kind;
            boolean waiting = "waiting".equals(kind);
            String art;
            switch (kind) {
                case "waiting":
                case "riding": art = m.getIconBus() ? "bus" : "metro"; break;
                case "transfer": art = "transfer"; break;
                case "arrival": art = "exit"; break;
                case "final": art = "arrive"; break;
                default: art = "map";
            }
            String title = join(" ", m.getTitle(), m.getTitlePill() == null ? "" : m.getTitlePill().getText());
            String content = join(" ", m.getContentPre(),
                    m.getContentPill() == null ? "" : m.getContentPill().getText(), m.getContentPost());
            String primary = m.getSubText1();
            String secondary = m.getSubText2();
            // Keep the alert large and put service hours next to the platform hint.
            if (waiting && primary.startsWith("已停运(首") && primary.endsWith(")")) {
                secondary = join(" · ", primary.substring(4, primary.length() - 1), secondary);
                primary = "已停运";
            }
            AmapTransitFocus.PillSpec next = m.getFooterPill();
            AmapTransitFocus.Countdown cd = m.getFooterCountdown();
            String nextLine = next == null ? "" : next.getText();
            String eta = m.getEta();
            if (eta.matches("[0-9]{1,2}:[0-9]{2}")) eta += "到达";
            String route = "";
            int progress = card.progress;
            AmapTransitFocus.TrackSpec track = m.getTrack();
            if (track != null) {
                int count = 0;
                StringBuilder names = new StringBuilder();
                for (AmapTransitFocus.TrackSegment segment : track.getSegments()) {
                    if (names.length() > 0) names.append(" → ");
                    names.append(segment.getShortName());
                    count += segment.getStops();
                }
                route = names.toString();
                if (count > 0) progress = Math.round(100f * track.getDoneStops() / count);
            }
            String prefix = m.getPrefix();
            if ("walk_navi".equals(kind) && prefix.isEmpty()) prefix = m.getPillLeftText();
            JSONObject rear = new JSONObject()
                    .put("v", "1")
                    .put("kind", kind)
                    .put("art", art)
                    .put("header", waiting ? title : route)
                    .put("caption", waiting ? content : prefix)
                    .put("eta", eta)
                    .put("main", waiting ? (primary.isEmpty() ? "候车中" : primary) : title)
                    .put("description", waiting ? secondary : content)
                    .put("note", waiting ? "" : join(" · ", primary, secondary))
                    .put("warning", m.getContentDanger() ? "danger" : m.getContentWarn() ? "text" :
                            m.getSubWarn1() ? (waiting ? "main" : "note") : "")
                    .put("nextLine", nextLine)
                    .put("nextBus", next != null && next.isBus() ? "1" : "0")
                    .put("nextDir", m.getFooterDir())
                    .put("nextInfo", cd == null ? "" : join(" · ", cd.getText1(), cd.getText2()))
                    .put("nextWarn", cd != null && cd.getWarn1() ? "1" : "0")
                    .put("progress", Integer.toString(Math.max(-1, Math.min(progress, 100))));
            param.put("htiRear", rear);
            JSONObject segments = twoLegTrack(track);
            if (segments != null) rear.put("track", segments);
        } catch (JSONException | RuntimeException ignored) {
            // The original capsule, RemoteViews and template must remain usable on their own.
        }
    }
}
