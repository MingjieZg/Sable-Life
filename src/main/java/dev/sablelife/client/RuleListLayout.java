package dev.sablelife.client;

/** Position list entries on the same baselines as the adjacent editor controls. */
final class RuleListLayout {
    private final int[] controls;
    private final int pitch;

    RuleListLayout(int pitch, int... controls) {
        this.controls = controls;
        this.pitch = pitch;
    }

    int y(int index) {
        int anchor = Math.min(index, controls.length - 1);
        return controls[anchor] + (index - anchor) * pitch;
    }

    int capacity(int pagerY) {
        int count = 0;
        while (y(count) + 18 + 4 <= pagerY) count++;
        return Math.max(1, count);
    }
}
