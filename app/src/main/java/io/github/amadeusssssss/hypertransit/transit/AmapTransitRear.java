package io.github.amadeusssssss.hypertransit.transit;

import org.json.JSONException;
import org.json.JSONObject;

/** Compact display-only extension for template_v2. Never forward raw navigation data. */
final class AmapTransitRear {
    private AmapTransitRear() {}

    private static String label(AmapTransitFocus.TrackSegment s) {
        String name = s.getShortName().trim();
        return name.isEmpty() || "null".equalsIgnoreCase(name) ? (s.isBus() ? "公交" : "地铁") : name;
    }

    private static JSONObject leg(AmapTransitFocus.TrackSegment s) throws JSONException {
        return new JSONObject()
                .put("name", label(s))
                .put("stops", s.getStops())
                .put("bus", s.isBus() ? 1 : 0)
                .put("color", String.format(java.util.Locale.ROOT, "#%06X", s.getColor() & 0xffffff));
    }

    // doneStops is an inset drawing coordinate. It is never a source of telemetry.
    private static final class Position {
        final int active;
        final double fraction;
        final int overall;
        final boolean knownWeights;
        Position(int active, double fraction, int overall, boolean knownWeights) {
            this.knownWeights = knownWeights;
            this.active = active;
            this.fraction = fraction;
            this.overall = overall;
        }
    }

    private static Position position(AmapTransitCard.Trip trip, AmapTransitFocus.TrackSpec track) {
        if (trip == null || trip.current == null || track == null) return null;
        int index = 0, active = -1, currentStops = 0;
        long total = 0, before = 0;
        boolean knownWeights = true;
        for (AmapTransitCard.Leg l : trip.navi) {
            if (!l.rides()) continue;
            if (index >= track.getSegments().size()) return null;
            int stops = track.getSegments().get(index).getStops();
            if (stops <= 0 || stops != (long) l.via.size() + 1) return null;
            knownWeights &= l.rearStopsKnown;
            if (l == trip.current) {
                active = index;
                currentStops = stops;
                before = total;
            }
            total += stops;
            index++;
        }
        if (active < 0 || index != track.getSegments().size() || total <= 0) return null;
        final double fraction;
        if (track.getAtTransfer()) {
            fraction = 1d;
        } else if (trip.legPercent >= 0d && trip.legPercent <= 1d) {
            fraction = trip.legPercent;
        } else {
            int remain = trip.rearObservedRemain;
            if (!trip.current.rearStopsKnown || remain < 0 || remain > currentStops) return null;
            fraction = (currentStops - remain) / (double) currentStops;
        }
        // Relative weights of unplanned rides are unknown. Only the itinerary endpoints
        // are exact independent of weights; for one ride the leg ratio is the whole ratio.
        int overall = knownWeights ? (int) Math.round(100d * (before + fraction * currentStops) / total)
                : index == 1 ? (int) Math.round(100d * fraction)
                : active == 0 && fraction == 0d ? 0
                : active == index - 1 && fraction == 1d ? 100 : -1;
        return new Position(active, fraction, overall, knownWeights);
    }

    // Keep noisy sub-percent GPS updates coalesced, but never suppress an actual
    // endpoint or the transition between absent and measured position.
    static String progressKey(AmapTransitCard.Trip trip, AmapTransitFocus.TrackSpec track) {
        if (track == null) return "";
        Position p = position(trip, track);
        if (p == null || p.overall < 0) return "|r?";
        int endpoint = p.fraction == 0d ? 0 : p.fraction == 1d ? 100 : -1;
        return "|r" + p.active + ":" + p.overall + ":" + Math.round(100d * p.fraction) + ":" + endpoint;
    }

    private static JSONObject twoLegTrack(AmapTransitFocus.TrackSpec track, Position p) throws JSONException {
        // Older templates treat any present track as measured and clamp its fraction.
        // With unknown progress, keep the line names in header rather than inventing a position.
        if (p == null || !p.knownWeights || track.getSegments().size() != 2) return null;
        return new JSONObject()
                .put("first", leg(track.getSegments().get(0))).put("second", leg(track.getSegments().get(1)))
                .put("active", p.active)
                .put("transfer", track.getAtTransfer() ? 1 : 0)
                .put("basisPoints", (int) Math.round(10000d * p.fraction));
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

    static void attach(JSONObject param, AmapTransitCard.Card card, AmapTransitFocus.Model m,
                       AmapTransitCard.Trip trip) {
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
            int progress = card.progress >= 0 && card.progress <= 100 ? card.progress : -1;
            AmapTransitFocus.TrackSpec track = m.getTrack();
            Position position = position(trip, track);
            if (track != null) {
                StringBuilder names = new StringBuilder();
                for (AmapTransitFocus.TrackSegment segment : track.getSegments()) {
                    if (names.length() > 0) names.append(" → ");
                    names.append(label(segment));
                }
                route = names.toString();
                if (position != null && position.overall >= 0) progress = position.overall;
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
            JSONObject segments = twoLegTrack(track, position);
            if (segments != null) rear.put("track", segments);
        } catch (JSONException | RuntimeException ignored) {
            // The original capsule, RemoteViews and template must remain usable on their own.
        }
    }
}
