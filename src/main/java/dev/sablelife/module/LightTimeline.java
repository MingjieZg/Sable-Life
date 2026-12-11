package dev.sablelife.module;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public record LightTimeline(List<Stop> stops) {
    public static final int MIN_STOPS = 2;
    public static final int MAX_STOPS = 12;
    public static final int MAX_TIME_TICKS = 1200;
    public static final int MAX_TEXT = MAX_STOPS * 17 - 1;
    public static final LightTimeline DEFAULT = new LightTimeline(List.of(
            new Stop(0xFFC788, 0, 20), new Stop(0x807BFF, 0, 20)));

    public record Stop(int rgb, int holdTicks, int fadeTicks) {
        public Stop {
            if (rgb < 0 || rgb > 0xFFFFFF || holdTicks < 0 || holdTicks > MAX_TIME_TICKS
                    || fadeTicks < 0 || fadeTicks > MAX_TIME_TICKS) {
                throw new IllegalArgumentException("Invalid light gradient stop");
            }
        }
    }

    public LightTimeline {
        stops = List.copyOf(stops);
        if (stops.size() < MIN_STOPS || stops.size() > MAX_STOPS)
            throw new IllegalArgumentException("Invalid light gradient stop count");
    }

    public String encode() {
        var result = new StringBuilder();
        for (var stop : stops) {
            if (!result.isEmpty()) result.append(';');
            result.append(String.format(Locale.ROOT, "%06x", stop.rgb()))
                    .append(',').append(stop.holdTicks()).append(',').append(stop.fadeTicks());
        }
        return result.toString();
    }

    public static LightTimeline decode(String text) {
        var parsed = parse(text);
        return parsed == null ? DEFAULT : parsed;
    }

    static LightTimeline parse(String text) {
        if (text.length() > MAX_TEXT) return null;
        var rows = text.split(";", -1);
        if (rows.length < MIN_STOPS || rows.length > MAX_STOPS) return null;
        var stops = new ArrayList<Stop>(rows.length);
        try {
            for (String row : rows) {
                var columns = row.split(",", -1);
                if (columns.length != 3 || !columns[0].matches("[0-9a-fA-F]{6}")
                        || !columns[1].matches("[0-9]{1,4}") || !columns[2].matches("[0-9]{1,4}"))
                    return null;
                stops.add(new Stop(Integer.parseInt(columns[0], 16), Integer.parseInt(columns[1]), Integer.parseInt(columns[2])));
            }
            return new LightTimeline(stops);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    public int colorAt(double elapsedTicks, boolean loop) {
        double remaining = Math.max(0, elapsedTicks);
        if (loop) {
            int period = 0;
            for (var stop : stops) period += stop.holdTicks() + stop.fadeTicks();
            if (period == 0) return stops.getFirst().rgb();
            remaining %= period;
        }
        int transitions = loop ? stops.size() : stops.size() - 1;
        for (int i = 0; i < transitions; i++) {
            var stop = stops.get(i);
            if (remaining < stop.holdTicks()) return stop.rgb();
            remaining -= stop.holdTicks();
            if (remaining < stop.fadeTicks())
                return interpolate(stop.rgb(), stops.get((i + 1) % stops.size()).rgb(), remaining / stop.fadeTicks());
            remaining -= stop.fadeTicks();
        }
        return stops.getLast().rgb();
    }

    private static int interpolate(int from, int to, double fraction) {
        int red = channel(from >> 16, to >> 16, fraction);
        int green = channel(from >> 8, to >> 8, fraction);
        int blue = channel(from, to, fraction);
        return red << 16 | green << 8 | blue;
    }

    private static int channel(int from, int to, double fraction) {
        int start = from & 255;
        return (int) Math.round(start + ((to & 255) - start) * fraction);
    }
}
