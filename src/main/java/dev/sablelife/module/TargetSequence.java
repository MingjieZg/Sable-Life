package dev.sablelife.module;

import dev.sablelife.heart.CoreRelations;
import dev.sablelife.heart.HeartWireless;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/** Authored rows are immutable. Only the live sensor owns a playback cursor. */
public record TargetSequence(int mode, int channel, List<Step> steps) {
    public static final String KEY = "targetSequence";
    public static final int OFF = 0, TIME = 1, SIGNAL = 2, MAX_STEPS = 8, MAX_TICKS = 12000;
    public static final TargetSequence NONE = new TargetSequence(OFF, 0, List.of());

    public record Step(int priority, int ticks, int channel, int randomTicks, int randomMax) {
        public Step(int priority, int ticks, int channel, int randomTicks) { this(priority,ticks,channel,randomTicks,randomTicks); }
        public Step(int priority, int ticks, int channel) { this(priority, ticks, channel, CoreRelations.DEFAULT_RANDOM_TICKS); }
        public Step(int priority, int ticks) { this(priority, ticks, -1); }
    }

    public TargetSequence {
        steps = steps.stream().map(s -> s.channel == -1 ? new Step(s.priority, s.ticks, channel, s.randomTicks, s.randomMax) : s).toList();
        if (mode < OFF || mode > SIGNAL || channel < 0 || channel > HeartWireless.CHANNELS
                || !steps.isEmpty() && steps.getFirst().channel != channel
                || mode == SIGNAL && channel == 0 || steps.size() > MAX_STEPS || mode != OFF && steps.isEmpty())
            throw new IllegalArgumentException("Invalid target sequence");
        for (var step : steps)
            if (step.randomTicks < 1 || step.randomMax < step.randomTicks || step.randomMax > CoreRelations.MAX_RANDOM_TICKS || step.channel < (mode == SIGNAL ? 1 : 0) || step.channel > HeartWireless.CHANNELS
                    || step.priority < 0 || step.priority > CoreRelations.RANDOM_SORT || step.ticks < 1 || step.ticks > MAX_TICKS)
                throw new IllegalArgumentException("Invalid target step");
    }

    public static final int MAX_TEXT = 98;
    public String encode() {
        if (steps.stream().anyMatch(s -> s.randomMax != s.randomTicks)) {
            var data = java.nio.ByteBuffer.allocate(9 * steps.size());
            for (var s : steps) data.put((byte)s.priority).putShort((short)s.ticks)
                    .putShort((short)s.channel).putShort((short)s.randomTicks).putShort((short)s.randomMax);
            return mode + "!" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(data.array());
        }
        // Seven bytes per row, at most 77 ASCII characters including mode and marker.
        if (steps.stream().anyMatch(s -> s.randomTicks != CoreRelations.DEFAULT_RANDOM_TICKS)) {
            var data = java.nio.ByteBuffer.allocate(7 * steps.size());
            for (var s : steps) data.put((byte)s.priority).putShort((short)s.ticks)
                    .putShort((short)s.channel).putShort((short)s.randomTicks);
            return mode + "~" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(data.array());
        }
        // Keep the old representation for shared channels. Mixed rows fit in 74 of 80 wire characters.
        if (steps.stream().anyMatch(s -> s.channel != channel)) {
            var hex = java.util.HexFormat.of();
            var text = new StringBuilder().append(mode).append('@');
            for (var step : steps)
                text.append(step.priority).append(hex.toHexDigits((short) step.ticks)).append(hex.toHexDigits((short) step.channel));
            return text.toString();
        }
        var rows = new StringJoiner(";");
        for (var step : steps) rows.add(step.priority + "," + step.ticks);
        return mode + ":" + channel + ":" + rows;
    }

    public static TargetSequence parse(String text) {
        if (text == null || text.length() > MAX_TEXT) return null;
        if (text.length() > 2 && (text.charAt(1) == '~' || text.charAt(1) == '!')) {
            boolean range = text.charAt(1) == '!';
            try {
                var data = java.nio.ByteBuffer.wrap(java.util.Base64.getUrlDecoder().decode(text.substring(2)));
                if (data.remaining() == 0 || data.remaining() % (range ? 9 : 7) != 0) return null;
                var rows = new ArrayList<Step>();
                while (data.hasRemaining()) {
                    int priority = data.get(), ticks = Short.toUnsignedInt(data.getShort());
                    int channel = Short.toUnsignedInt(data.getShort()), min = Short.toUnsignedInt(data.getShort());
                    rows.add(new Step(priority, ticks, channel, min, range ? Short.toUnsignedInt(data.getShort()) : min));
                }
                var parsed = new TargetSequence(text.charAt(0)-'0', rows.getFirst().channel, rows);
                return parsed.encode().equals(text) ? parsed : null;
            } catch (IllegalArgumentException invalid) {
                return null;
            }
        }
        if (text.length() >= 11 && text.charAt(1) == '@' && (text.length()-2)%9 == 0) {
            try {
                var rows = new ArrayList<Step>();
                for (int i = 2; i < text.length(); i += 9)
                    rows.add(new Step(text.charAt(i)-'0', Integer.parseInt(text,i+1,i+5,16),
                            Integer.parseInt(text,i+5,i+9,16)));
                var parsed = new TargetSequence(text.charAt(0)-'0', rows.getFirst().channel, rows);
                return parsed.encode().equals(text) ? parsed : null;
            } catch (IllegalArgumentException invalid) {
                return null;
            }
        }
        var parts = text.split(":", -1);
        if (parts.length != 3) return null;
        try {
            var rows = new ArrayList<Step>();
            if (!parts[2].isEmpty()) for (var row : parts[2].split(";", -1)) {
                var pair = row.split(",", -1);
                if (pair.length != 2) return null;
                rows.add(new Step(Integer.parseInt(pair[0]), Integer.parseInt(pair[1])));
            }
            var parsed = new TargetSequence(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), rows);
            return parsed.encode().equals(text) ? parsed : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    TargetSequence removeChannel(int index) {
        if (steps.stream().noneMatch(s -> s.channel > index)) return this;
        var rows = steps.stream().map(s -> s.channel <= index ? s :
                new Step(s.priority, s.ticks, s.channel == index + 1 ? 0 : s.channel - 1, s.randomTicks, s.randomMax)).toList();
        int nextMode = mode == SIGNAL && rows.stream().anyMatch(s -> s.channel == 0) ? OFF : mode;
        return new TargetSequence(nextMode, rows.getFirst().channel, rows);
    }

    TargetSequence disabled() {
        return mode == OFF ? this : new TargetSequence(OFF, channel, steps);
    }

    static final class Cursor {
        final TargetSequence program;
        private int index;
        private long tick = Long.MIN_VALUE, deadline;

        Cursor(TargetSequence program) { this.program = program; }

        // No powered override means the sensor keeps its configured priority and interval.
        Step current() { return index < 0 ? null : program.steps.get(index); }

        boolean update(long now, HeartWireless wireless) {
            if (tick == now) return false;
            boolean start = tick == Long.MIN_VALUE || now != tick + 1;
            tick = now;
            if (program.mode == SIGNAL) {
                int previous = index;
                index = -1;
                for (int i = 0; i < program.steps.size(); i++) {
                    if (wireless.resetStrength(program.steps.get(i).channel - 1) > 0) {
                        index = i;
                        break;
                    }
                }
                return start || previous != index;
            }
            if (!start && now < deadline) return false;
            index = start ? 0 : (index + 1) % program.steps.size();
            deadline = now + program.steps.get(index).ticks;
            return start || program.steps.size() > 1;
        }
    }
}
