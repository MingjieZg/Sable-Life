package dev.sablelife.module;

/** Ephemeral attack results for one execution of a move. */
public final class MoveOutcome {
    private MoveOutcome() {}

    public static boolean uncertainAttack(String type) {
        return switch (type) {
            case "arrow", "flame", "gun", "energy_orb", "homing", "melee", "mortar", "pulse" -> false;
            case "summoned_weapon", "surface_field" -> true;
            default -> ModuleHitCounter.ATTACKS.contains(type);
        };
    }

    public static final class Run {
        private int pending;
        private boolean evaluated, hit, unconfirmed;

        public boolean hit() { return hit; }
        public boolean miss() { return evaluated && !hit && !unconfirmed && pending == 0; }
        public boolean pending() { return pending > 0; }

        /** A synchronous attack actually evaluated a loaded damaging region. */
        public void evaluated() { evaluated = true; }
        public void recordHit() { hit = true; }
        public void markUnconfirmed() { unconfirmed = true; }

        /** Capture ownership before spawning, but count the attempt only after a successful spawn. */
        public Attempt attempt() { return new Attempt(this); }
    }

    public static final class Attempt {
        private final Run run;
        private boolean started, finished;

        private Attempt(Run run) { this.run = run; }

        public void start() {
            if (started || finished) return;
            started = true;
            run.pending++;
        }

        public void recordHit() {
            if (started && !finished) run.recordHit();
        }

        public void resolve() { finish(true); }
        public void abandon() { finish(false); }

        private void finish(boolean resolved) {
            if (finished) return;
            finished = true;
            if (!started) return;
            run.pending--;
            if (resolved) run.evaluated();
            else run.markUnconfirmed();
        }
    }
}
