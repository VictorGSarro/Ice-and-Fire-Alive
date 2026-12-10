package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Flight;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** The elytra wind while the dragon you ride glides (louder the faster it goes). */
final class GlideSound extends AbstractTickableSoundInstance {
    private final EntityDragonBase d;
    private int quiet;

    GlideSound(EntityDragonBase d) {
        super(SoundEvents.ELYTRA_FLYING, SoundSource.NEUTRAL, RandomSource.create());
        this.d = d; this.looping = true; this.delay = 0; this.volume = 0.05f;
        this.x = d.getX(); this.y = d.getY(); this.z = d.getZ();
    }

    @Override public void tick() {
        if (d.isRemoved() || !(d.isFlying() || d.isHovering())) { stop(); return; }
        boolean g = Flight.state(d).gliding || Flight.state(d).diving;
        quiet = g ? 0 : quiet + 1;
        if (quiet > 10) { stop(); return; }
        this.x = d.getX(); this.y = d.getY(); this.z = d.getZ();
        float sp = (float) d.getDeltaMovement().length();
        this.volume = g ? Mth.clamp(sp * 0.6f, 0.1f, 1.0f) : Math.max(0f, this.volume - 0.1f);
        this.pitch = 0.8f + Mth.clamp(sp * 0.2f, 0f, 0.5f);
    }

    static GlideSound current;
    static void update(EntityDragonBase d) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        boolean want = d != null && (d.isFlying() || d.isHovering()) && (Flight.state(d).gliding || Flight.state(d).diving);
        if (want && (current == null || current.isStopped())) { current = new GlideSound(d); mc.getSoundManager().play(current); }
    }
}
