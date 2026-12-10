package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.util.HomePosition;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Set;
import java.util.UUID;

/**
 * The bond between a dragon and its owner, -100..100 (a new owner starts over at 20).
 * Up: its favourite food from the hand, prey caught with its owner near, metal blocks heaped about its nest, being
 * stroked, flying together. Down: kept fighting with its life low under a rider, being hit by its owner, starving,
 * a hard fall under a rider, being woken again and again.
 * Hate (< -60) it leaves its nest (until it is made up to); dislike (< -20) it may ignore orders and riders;
 * affection (> 40) it comes asking to be stroked; love (> 80) the ground around its nest gives its owner and their
 * tamed animals resistance, regeneration and fire resistance.
 */
public final class Bond {
    private Bond() {}

    public static final int HATE = 0, DISLIKE = 1, NEUTRAL = 2, AFFECTION = 3, LOVE = 4;

    static CompoundTag tag(EntityDragonBase d) { return Orders.tag(d); }

    public static float get(EntityDragonBase d) {
        CompoundTag t = tag(d);
        UUID o = d.getOwnerUUID();
        if (o == null) return 0f;
        if (!t.hasUUID("bondOwner") || !t.getUUID("bondOwner").equals(o)) { t.putUUID("bondOwner", o); t.putFloat("bond", Num.vinculo_inicial); }
        return t.getFloat("bond");
    }

    public static int tier(EntityDragonBase d) { return tierOf(get(d)); }
    static int tierOf(float b) { return b < Num.vinculo_faixa_odio ? HATE : b < Num.vinculo_faixa_antipatia ? DISLIKE : b > Num.vinculo_faixa_amor ? LOVE : b > Num.vinculo_faixa_carinho ? AFFECTION : NEUTRAL; }

    public static void add(EntityDragonBase d, float v) {
        if (d.level().isClientSide || !d.isTame() || d.getOwnerUUID() == null || v == 0) return;
        float before = get(d), after = Math.max(-100f, Math.min(100f, before + v));
        tag(d).putFloat("bond", after);
        int t0 = tierOf(before), t1 = tierOf(after);
        if (t0 == t1) return;
        if (d.getOwner() instanceof Player p && p.distanceToSqr(d) < 64 * 64)
            p.displayClientMessage(Component.translatable("iafvivo.bond.now", d.getDisplayName(), Component.translatable("iafvivo.bond." + t1)), true);
        if (t1 == HATE) leaveNest(d);
        if (t1 >= NEUTRAL && t0 < NEUTRAL) backToNest(d);
    }

    /** once per `ticks` for this reason (kept on the dragon) */
    static boolean ready(EntityDragonBase d, String key, int ticks) {
        CompoundTag t = tag(d);
        long now = d.level().getGameTime(), at = t.getLong("cd_" + key);
        if (at > now && at - now <= ticks) return false;
        t.putLong("cd_" + key, now + ticks);
        return true;
    }

    /** whether it does what it is told (dislike: sometimes not; hate: mostly not) */
    public static boolean obeys(EntityDragonBase d) {
        int t = tier(d);
        float no = t == HATE ? Num.desobedece_odio : t == DISLIKE ? Num.desobedece_antipatia : 0f;
        return no == 0f || d.getRandom().nextFloat() >= no;
    }

    static void leaveNest(EntityDragonBase d) {
        if (!d.hasHomePosition || d.homePos == null) return;
        BlockPos h = d.homePos.getPosition();
        CompoundTag t = tag(d);
        t.putLong("lostHome", h.asLong());
        t.putString("lostHomeDim", d.homePos.getDimension());
        d.hasHomePosition = false;
        Orders.setToNest(d, false);
        if (d.getOwner() instanceof Player p) p.displayClientMessage(Component.translatable("iafvivo.bond.left_nest", d.getDisplayName()), false);
    }
    static void backToNest(EntityDragonBase d) {
        CompoundTag t = tag(d);
        if (!t.contains("lostHome") || d.hasHomePosition) return;
        if (t.getString("lostHomeDim").equals(d.level().dimension().location().toString())) {
            d.homePos = new HomePosition(BlockPos.of(t.getLong("lostHome")), d.level());
            d.hasHomePosition = true;
            if (d.getOwner() instanceof Player p) p.displayClientMessage(Component.translatable("iafvivo.bond.back_nest", d.getDisplayName()), false);
        }
        t.remove("lostHome"); t.remove("lostHomeDim");
    }

    /** stroked by its owner: much more when it asked for it; repeated strokes count less */
    public static void stroked(EntityDragonBase d, boolean asked) {
        if (asked) add(d, Num.carinho_pedido);
        else add(d, ready(d, "stroke", 1200) ? Num.carinho_normal : Num.carinho_repetido);
    }
    /** fed from the hand: more when hungry */
    public static void fed(EntityDragonBase d) { add(d, d.getHunger() < 50 ? Num.comida_com_fome : Num.comida_sem_fome); }
    /** something done to it while asleep: woken again and again it gets cross */
    public static void disturbed(EntityDragonBase d) { if (!ready(d, "wake", 2400)) add(d, Num.acordado); }
    /** a hard fall under a rider (driven where it shouldn't go) */
    public static void hardFall(EntityDragonBase d) { if (d.getControllingPassenger() == d.getOwner() && d.getOwner() != null) add(d, Num.queda_forte); }

    private static final Set<Block> METAL = Set.of(Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK, Blocks.COPPER_BLOCK, Blocks.DIAMOND_BLOCK,
            Blocks.EMERALD_BLOCK, Blocks.NETHERITE_BLOCK, Blocks.RAW_GOLD_BLOCK, Blocks.RAW_IRON_BLOCK);

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) { dev.iafvivo.Safe.run("Bond.tick", () -> tick$(e)); }
        static void tick$(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide || !d.isTame() || d.tickCount % 20 != 11) return;
            LivingEntity o = d.getOwner();
            boolean ridden = o != null && d.getControllingPassenger() == o;
            if (ridden && (d.isFlying() || d.isHovering()) && ready(d, "fly", 1200)) add(d, Num.voo_montado);
            if (ridden && d.getHealth() < d.getMaxHealth() * 0.25f && ready(d, "crit", 600)) add(d, Num.vida_critica);
            if (d.getHunger() <= 0 && ready(d, "starve", 1200)) add(d, Num.passando_fome);
            if (d.hasHomePosition && d.homePos != null && d.tickCount % 200 == 11) {
                BlockPos h = d.homePos.getPosition();
                boolean home = d.blockPosition().closerThan(h, 40) && d.homePos.getDimension().equals(d.level().dimension().location().toString());
                if (home && ready(d, "metal", 6000)) {
                    int n = 0;
                    for (BlockPos p : BlockPos.betweenClosed(h.offset(-5, -2, -5), h.offset(5, 3, 5)))
                        if (METAL.contains(d.level().getBlockState(p).getBlock())) n++;
                    if (n > 0) add(d, Math.min(Num.metal_no_ninho_max, n * Num.metal_no_ninho_por_bloco));
                }
                if (home && tier(d) == LOVE) {
                    for (LivingEntity x : d.level().getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(h).inflate(24),
                            x -> x == o || (x instanceof TamableAnimal t && t.isTame() && o != null && o.getUUID().equals(t.getOwnerUUID())))) {
                        x.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 260, 0, true, false, true));
                        x.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 260, 0, true, false, true));
                        x.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 260, 0, true, false, true));
                    }
                }
            }
        }

        /** hit by its owner */
        @SubscribeEvent
        public static void hurt(LivingDamageEvent.Post e) { dev.iafvivo.Safe.run("Bond.hurt", () -> hurt$(e)); }
        static void hurt$(LivingDamageEvent.Post e) {
            if (e.getEntity() instanceof EntityDragonBase d && d.isTame() && !d.level().isClientSide
                    && e.getSource().getEntity() != null && e.getSource().getEntity() == d.getOwner() && ready(d, "hit", 10)) add(d, Num.golpe_do_dono);
        }

        /** prey caught with its owner close by */
        @SubscribeEvent
        public static void kill(LivingDeathEvent e) { dev.iafvivo.Safe.run("Bond.kill", () -> kill$(e)); }
        static void kill$(LivingDeathEvent e) {
            if (e.getSource().getEntity() instanceof EntityDragonBase d && d.isTame() && e.getEntity() instanceof Animal
                    && d.getOwner() != null && d.getOwner().distanceToSqr(d) < 32 * 32) add(d, Num.caca_com_dono_perto);
        }
    }
}
