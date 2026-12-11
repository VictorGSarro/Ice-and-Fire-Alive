package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.util.HomePosition;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The staff's orders (radial menu): sit / follow / wander, the home, going to the nest, how it wanders (walking,
 * flying, as it likes), its temper (passive, neutral, territorial) and how close it follows (near, middle, patrol).
 * Kept in the dragon's own saved data; acted on by goals put in front of Ice and Fire's (Goals).
 */
public final class Orders {
    private Orders() {}

    public static final int WANDER_WALK = 0, WANDER_FLY = 1, WANDER_FREE = 2;
    public static final int PASSIVE = 0, NEUTRAL = 1, TERRITORIAL = 2;
    public static final int NEAR = 0, MIDDLE = 1, PATROL = 2;
    public static final double[] FOLLOW = {6, 15, 30};

    // ---------------------------------------------------------------- saved on the dragon
    static CompoundTag tag(EntityDragonBase d) {
        CompoundTag root = d.getPersistentData();
        if (!root.contains("iafvivo")) root.put("iafvivo", new CompoundTag());
        return root.getCompound("iafvivo");
    }
    public static int wander(EntityDragonBase d) { CompoundTag t = tag(d); return t.contains("wander") ? t.getByte("wander") : WANDER_FREE; }
    public static int temper(EntityDragonBase d) { CompoundTag t = tag(d); return t.contains("temper") ? t.getByte("temper") : NEUTRAL; }
    public static int follow(EntityDragonBase d) { CompoundTag t = tag(d); return t.contains("follow") ? t.getByte("follow") : NEAR; }
    public static boolean toNest(EntityDragonBase d) { return tag(d).getBoolean("toNest"); }
    static void setToNest(EntityDragonBase d, boolean b) { tag(d).putBoolean("toNest", b); }

    // ---------------------------------------------------------------- network
    /** server -> owner: open the staff's menu, with what the dragon is set to now */
    /** bond: (value + 100) << 3 | tier, packed (value -100..100) */
    public record Menu(int dragon, String name, int command, boolean home, int wander, int temper, int follow, int bond) implements CustomPacketPayload {
        public static final Type<Menu> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "staff_menu"));
        public static final StreamCodec<ByteBuf, Menu> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Menu::dragon, ByteBufCodecs.STRING_UTF8, Menu::name, ByteBufCodecs.VAR_INT, Menu::command, ByteBufCodecs.BOOL, Menu::home,
                ByteBufCodecs.VAR_INT, m -> m.wander() | m.temper() << 4 | m.follow() << 8, ByteBufCodecs.VAR_INT, Menu::bond,
                (dragon, name, command, home, set, bond) -> new Menu(dragon, name, command, home, set & 15, set >> 4 & 15, set >> 8 & 15, bond));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** owner -> server: the staff pointed at a dragon of theirs far off (the crosshair, not a click on it) */
    public record Aim(int dragon) implements CustomPacketPayload {
        public static final Type<Aim> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "staff_aim"));
        public static final StreamCodec<ByteBuf, Aim> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Aim::dragon, Aim::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public static final double STAFF_RANGE = 128;

    public static final int A_COMMAND = 0, A_HOME = 1, A_NEST = 2, A_WANDER = 3, A_TEMPER = 4, A_FOLLOW = 5, A_INVENTORY = 6;

    /** owner -> server: one choice in the menu */
    public record Order(int dragon, int action, int value) implements CustomPacketPayload {
        public static final Type<Order> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "staff_order"));
        public static final StreamCodec<ByteBuf, Order> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Order::dragon, ByteBufCodecs.VAR_INT, Order::action, ByteBufCodecs.VAR_INT, Order::value, Order::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Net {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            var r = e.registrar("1");
            r.playToClient(Menu.TYPE, Menu.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.iafvivo.client.StaffScreen.open(p)));
            r.playToServer(Order.TYPE, Order.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer sp && sp.level().getEntity(p.dragon()) instanceof EntityDragonBase d
                        && d.isOwnedBy(sp)) apply(d, sp, p.action(), p.value());     // its owner, from anywhere (staff in sight, or its flute)
            }));
            r.playToServer(Aim.TYPE, Aim.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer sp && sp.level().getEntity(p.dragon()) instanceof EntityDragonBase d
                        && d.isOwnedBy(sp) && d.distanceToSqr(sp) < (STAFF_RANGE + 16) * (STAFF_RANGE + 16)
                        && (sp.getMainHandItem().getItem() == com.github.alexthe666.iceandfire.item.IafItemRegistry.DRAGON_STAFF.get()
                            || sp.getOffhandItem().getItem() == com.github.alexthe666.iceandfire.item.IafItemRegistry.DRAGON_STAFF.get())) openMenu(d, sp);
            }));
            r.playToClient(Acts.Play.TYPE, Acts.Play.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.iafvivo.client.ActClient.play(p)));
        }
    }

    public static void openMenu(EntityDragonBase d, ServerPlayer p) {
        PacketDistributor.sendToPlayer(p, new Menu(d.getId(), d.getDisplayName().getString(), d.getCommand(), d.hasHomePosition, wander(d), temper(d), follow(d), Math.round(Bond.get(d)) << 3 | Bond.tier(d)));
    }

    static void say(Player p, String key, Object... args) { p.displayClientMessage(Component.translatable(key, args), true); }

    static void apply(EntityDragonBase d, ServerPlayer p, int action, int value) {
        CompoundTag t = tag(d);
        if ((action == A_COMMAND || action == A_NEST) && !Bond.obeys(d)) {     // a dragon that dislikes its owner may not listen
            say(p, "iafvivo.bond.ignores", d.getDisplayName());
            Acts.play(d, Acts.REFUSE, 0, 40);
            return;
        }
        switch (action) {
            case A_COMMAND -> {
                int c = Math.floorMod(value, 3);
                setToNest(d, false);
                d.setCommand(c);
                if (c != 1) d.setInSittingPose(false);
                say(p, "dragon.command." + (c == 0 ? "stand" : c == 1 ? "sit" : "escort"));
            }
            case A_HOME -> {
                if (d.hasHomePosition) {
                    d.hasHomePosition = false;
                    setToNest(d, false);
                    say(p, "dragon.command.remove_home");
                } else {
                    var at = d.blockPosition();
                    d.homePos = new HomePosition(at, d.level());
                    d.hasHomePosition = true;
                    say(p, "dragon.command.new_home", at.getX(), at.getY(), at.getZ(), d.homePos.getDimension());
                }
            }
            case A_NEST -> {
                if (!d.hasHomePosition || d.homePos == null) { say(p, "iafvivo.staff.no_home"); return; }
                if (!d.homePos.getDimension().equals(d.level().dimension().location().toString())) { say(p, "iafvivo.staff.nest_other_dim"); return; }
                d.setCommand(0); d.setInSittingPose(false);
                setToNest(d, true);
                say(p, "iafvivo.staff.to_nest");
            }
            case A_WANDER -> { t.putByte("wander", (byte) Math.floorMod(value, 3)); say(p, "iafvivo.staff.wander." + Math.floorMod(value, 3)); }
            case A_TEMPER -> {
                t.putByte("temper", (byte) Math.floorMod(value, 3));
                if (Math.floorMod(value, 3) == PASSIVE) d.setTarget(null);
                say(p, "iafvivo.staff.temper." + Math.floorMod(value, 3));
            }
            case A_FOLLOW -> { t.putByte("follow", (byte) Math.floorMod(value, 3)); say(p, "iafvivo.staff.follow." + Math.floorMod(value, 3)); }
            case A_INVENTORY -> { if (d.distanceToSqr(p) < 12 * 12 + d.getBbWidth() * d.getBbWidth()) { d.openInventory(p); Feeding.sync(d, p); } else say(p, "iafvivo.staff.inventory_far"); }
            default -> {}
        }
    }

    // ---------------------------------------------------------------- the goals, put in front of Ice and Fire's
    private static final Set<EntityDragonBase> GOALS = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new WeakHashMap<>()));

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void join(EntityJoinLevelEvent e) {
            if (e.getLevel().isClientSide() || !(e.getEntity() instanceof EntityDragonBase d)) return;
            if (GOALS.add(d)) {
                d.goalSelector.addGoal(0, Safe.wrap(new Goals.Flee(d)));
                d.goalSelector.addGoal(0, Safe.wrap(new Goals.Nest(d)));
                d.goalSelector.addGoal(0, Safe.wrap(new Goals.Ask(d)));       // asking to be stroked interrupts following
                d.goalSelector.addGoal(0, Safe.wrap(new Goals.Sniff(d)));
                d.goalSelector.addGoal(1, Safe.wrap(new Goals.Follow(d)));
                d.goalSelector.addGoal(2, Safe.wrap(new Pair.Nuzzle(d)));       // now and then: a head bump with its partner (before keeping with it)
                d.goalSelector.addGoal(3, Safe.wrap(new Pair.FollowMate(d)));   // both wandering: now and then the younger keeps with the older
                Roam.replace(d);                                                // where it goes on its own: open, level ground, as far as its size takes it
            }
        }

        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) { dev.iafvivo.Safe.run("Orders.tick", () -> tick$(e)); }
        static void tick$(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide) return;
            if (d.isTame() && d.getTarget() == null && !d.isVehicle() && d.tickCount % 20 == 7) territory(d);
            if (d.isTame() && d.getTarget() == null && !d.isVehicle() && d.tickCount % 10 == 3) assist(d);
            if (d.isTame() && wander(d) == WANDER_FLY && d.getCommand() == 0 && d.getTarget() == null && !toNest(d)
                    && d.onGround() && !d.isVehicle() && d.isAllowedToTriggerFlight() && d.getRandom().nextInt(240) == 0)
                d.setHovering(true);
        }

        /** the temper decides what it may go after */
        @SubscribeEvent
        public static void target(LivingChangeTargetEvent e) { dev.iafvivo.Safe.run("Orders.target", () -> target$(e)); }
        static void target$(LivingChangeTargetEvent e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || !d.isTame() || d.level().isClientSide) return;
            LivingEntity t = e.getNewAboutToBeSetTarget();
            if (t == null || d.isVehicle()) return;
            if (!mayAttack(d, t)) e.setCanceled(true);
        }

        /** a passive dragon (or a territorial one hit by a bigger wild dragon) runs from what hurt it */
        @SubscribeEvent
        public static void hurt(LivingDamageEvent.Post e) { dev.iafvivo.Safe.run("Orders.hurt", () -> hurt$(e)); }
        static void hurt$(LivingDamageEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || !d.isTame() || d.level().isClientSide || d.isVehicle()) return;
            if (!(e.getSource().getEntity() instanceof LivingEntity a) || a == d.getOwner()) return;
            int tp = temper(d);
            if (tp == PASSIVE || (tp == TERRITORIAL && a instanceof EntityDragonBase w && !w.isTame() && bigger(w, d)))
                Goals.Flee.from(d, a);
        }
    }

    static boolean bigger(EntityDragonBase a, EntityDragonBase b) { return a.getRenderSize() > b.getRenderSize() * 1.1f; }

    static boolean attackedBy(EntityDragonBase d, LivingEntity t) {
        if (d.getLastHurtByMob() == t) return true;
        LivingEntity o = d.getOwner();
        return o != null && o.getLastHurtByMob() == t;
    }
    /** what its owner is fighting: struck by the owner lately */
    static boolean ownersFight(EntityDragonBase d, LivingEntity t) {
        LivingEntity o = d.getOwner();
        return o != null && o.getLastHurtMob() == t && o.tickCount - o.getLastHurtMobTimestamp() < 300;
    }

    public static boolean mayAttack(EntityDragonBase d, LivingEntity t) {
        if (t == d.getOwner()) return false;
        // hungry, it still hunts (any temper): wild animals smaller than itself, nobody's pet
        if (d.getHunger() < 50 && t instanceof Animal a && !(a instanceof TamableAnimal ta && ta.isTame())
                && t.getBbWidth() * t.getBbHeight() < d.getBbWidth() * d.getBbHeight()) return true;
        return switch (temper(d)) {
            case PASSIVE -> false;
            case NEUTRAL -> attackedBy(d, t) || ownersFight(d, t);
            default -> attackedBy(d, t) || ownersFight(d, t) || (t instanceof EntityDragonBase w ? !w.isTame() && !bigger(w, d)
                    : t instanceof Enemy && !(t instanceof TamableAnimal ta && ta.isTame()));
        };
    }

    /** (neutral, territorial) what its owner strikes, or what strikes its owner, it goes for too */
    static void assist(EntityDragonBase d) {
        if (temper(d) == PASSIVE || d.isOrderedToSit() || toNest(d) || Goals.Flee.fleeing(d) || Acts.stunned(d)) return;
        LivingEntity o = d.getOwner();
        if (o == null || o.level() != d.level() || o.distanceToSqr(d) > 48 * 48) return;
        LivingEntity t = null;
        if (o.getLastHurtMob() != null && o.tickCount - o.getLastHurtMobTimestamp() < 200) t = o.getLastHurtMob();
        else if (o.getLastHurtByMob() != null && o.tickCount - o.getLastHurtByMobTimestamp() < 200) t = o.getLastHurtByMob();
        if (t == null || !t.isAlive() || t == d || t.distanceToSqr(d) > 48 * 48) return;
        if (t instanceof net.minecraft.world.entity.TamableAnimal ta && ta.isTame() && o.getUUID().equals(ta.getOwnerUUID())) return;
        d.setTarget(t);
    }

    /** territorial: hostile creatures near it (or near its nest) are driven off, a smaller wild dragon too; a bigger one is fled from */
    static void territory(EntityDragonBase d) {
        if (temper(d) != TERRITORIAL || d.getCommand() == 1 || toNest(d) || Goals.Flee.fleeing(d)) return;
        double r = 20 + d.getBbWidth();
        AABB box = d.getBoundingBox().inflate(r, 12, r);
        LivingEntity best = null; double bd = Double.MAX_VALUE;
        for (LivingEntity e : d.level().getEntitiesOfClass(LivingEntity.class, box, x -> x != d && x.isAlive() && !x.isInvisible())) {
            if (e instanceof EntityDragonBase w && !w.isTame() && bigger(w, d) && d.hasLineOfSight(w)) { Goals.Flee.from(d, w); return; }
            boolean foe = e instanceof EntityDragonBase w ? !w.isTame() && !bigger(w, d) : e instanceof Enemy && !(e instanceof Animal);
            if (!foe || !d.hasLineOfSight(e)) continue;
            double dd = e.distanceToSqr(d);
            if (dd < bd) { bd = dd; best = e; }
        }
        if (best != null) d.setTarget(best);
    }

    /** walk-only wandering keeps it on the ground (while it is out on its own, not following, fleeing or going home) */
    public static boolean mayFly(EntityDragonBase d) {
        if (d.level().isClientSide) return true;
        if (Acts.locked(d)) return false;
        // just landed on its own: it stays down a while (unless it has to go after something or away from it)
        if (!d.isVehicle() && Flight.sinceLanding(d) < 200 && d.getTarget() == null && !toNest(d) && !Goals.Flee.fleeing(d)) return false;
        return !(d.isTame() && wander(d) == WANDER_WALK && d.getCommand() == 0 && d.getTarget() == null && !toNest(d) && !Goals.Flee.fleeing(d));
    }

    static Vec3 ground(EntityDragonBase d, double x, double z) {
        int y = d.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
        return new Vec3(x, y, z);
    }

    static boolean seenByAnyone(Entity d) {
        for (Player p : d.level().players()) {
            if (p.isSpectator()) continue;
            double dd = p.distanceToSqr(d);
            if (dd < 24 * 24) return true;
            if (dd < 160 * 160 && p.hasLineOfSight(d)) return true;
        }
        return false;
    }
}
