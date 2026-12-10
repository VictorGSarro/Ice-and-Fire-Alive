package dev.iafvivo;

import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.ai.goal.Goal;
import org.slf4j.Logger;

import java.util.HashSet;
import java.util.Set;

/**
 * Nothing the dragons do may take the game down: when a behaviour runs into something it did not expect (the nest
 * removed on the way, an owner gone, a partner unloaded), it gives up instead. The error is written to the log once.
 */
public final class Safe {
    private Safe() {}
    private static final Logger LOG = LogUtils.getLogger();
    private static final Set<String> SAID = new HashSet<>();

    static void report(String what, Throwable t) {
        synchronized (SAID) { if (!SAID.add(what + ":" + t.getClass().getName())) return; }
        LOG.warn("[IaF Vivo] {} gave up after an error (the game goes on)", what, t);
    }

    /** a step of behaviour (an event): an error ends it here */
    public static void run(String what, Runnable r) {
        try { r.run(); } catch (RuntimeException | LinkageError t) { report(what, t); }
    }

    /** a goal that stops (and rests a few seconds) instead of crashing when it fails */
    public static Goal wrap(Goal g) { return new Wrapped(g); }

    private static final class Wrapped extends Goal {
        final Goal g; long pause;
        Wrapped(Goal g) { this.g = g; setFlags(g.getFlags()); }
        private boolean fail(Throwable t) {
            report(g.getClass().getSimpleName(), t);
            pause = 100;
            try { g.stop(); } catch (RuntimeException ignored) {}
            return false;
        }
        @Override public boolean canUse() {
            if (pause > 0) { pause--; return false; }
            try { return g.canUse(); } catch (RuntimeException t) { return fail(t); }
        }
        @Override public boolean canContinueToUse() {
            if (pause > 0) return false;
            try { return g.canContinueToUse(); } catch (RuntimeException t) { return fail(t); }
        }
        @Override public boolean isInterruptable() { return g.isInterruptable(); }
        @Override public boolean requiresUpdateEveryTick() { return g.requiresUpdateEveryTick(); }
        @Override public void start() { try { g.start(); } catch (RuntimeException t) { fail(t); } }
        @Override public void stop() { try { g.stop(); } catch (RuntimeException t) { report(g.getClass().getSimpleName(), t); } }
        @Override public void tick() { try { g.tick(); } catch (RuntimeException t) { fail(t); } }
    }
}
