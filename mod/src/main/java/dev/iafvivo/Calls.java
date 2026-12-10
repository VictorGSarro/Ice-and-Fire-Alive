package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The flute, bound to one dragon (right click it with the flute; the flute takes its name): played, that dragon comes
 * (in the same dimension). Close by it follows; far off with its chunk loaded it flies over; out where nothing is
 * loaded it is fetched (its chunk loaded for a moment), appears out of sight about 60 blocks away and flies in.
 * Where every tamed dragon was last is kept in the world's saved data.
 */
public final class Calls {
    private Calls() {}

    record Spot(UUID owner, String dim, BlockPos pos) {}

    public static final class Book extends SavedData {
        final Map<UUID, Spot> spots = new HashMap<>();

        static Book load(CompoundTag t, HolderLookup.Provider p) {
            Book b = new Book();
            for (Tag e : t.getList("dragons", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) e;
                b.spots.put(c.getUUID("id"), new Spot(c.getUUID("owner"), c.getString("dim"), BlockPos.of(c.getLong("pos"))));
            }
            return b;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
            ListTag l = new ListTag();
            spots.forEach((id, s) -> {
                CompoundTag c = new CompoundTag();
                c.putUUID("id", id); c.putUUID("owner", s.owner()); c.putString("dim", s.dim()); c.putLong("pos", s.pos().asLong());
                l.add(c);
            });
            t.put("dragons", l);
            return t;
        }
        static Book of(ServerLevel any) {
            return any.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Book::new, Book::load, null), "iafvivo_dragons");
        }
        void note(EntityDragonBase d) {
            UUID o = d.getOwnerUUID();
            if (o == null || !d.isTame()) { if (spots.remove(d.getUUID()) != null) setDirty(); return; }
            Spot s = new Spot(o, d.level().dimension().location().toString(), d.blockPosition());
            if (!s.equals(spots.put(d.getUUID(), s))) setDirty();
        }
    }

    // ---------------------------------------------------------------- keeping the book
    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void join(EntityJoinLevelEvent e) {
            if (e.getLevel() instanceof ServerLevel sl && e.getEntity() instanceof EntityDragonBase d) Book.of(sl).note(d);
        }
        @SubscribeEvent
        public static void leave(EntityLeaveLevelEvent e) {
            if (!(e.getLevel() instanceof ServerLevel sl) || !(e.getEntity() instanceof EntityDragonBase d)) return;
            Entity.RemovalReason r = d.getRemovalReason();
            Book b = Book.of(sl);
            if (r != null && r.shouldDestroy()) { if (b.spots.remove(d.getUUID()) != null) b.setDirty(); }
            else b.note(d);
        }
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) { dev.iafvivo.Safe.run("Calls.tick", () -> tick$(e)); }
        static void tick$(EntityTickEvent.Post e) {
            if (e.getEntity() instanceof EntityDragonBase d && d.level() instanceof ServerLevel sl && d.tickCount % 100 == 3 && d.isTame()) Book.of(sl).note(d);
        }
        @SubscribeEvent
        public static void server(ServerTickEvent.Post e) { dev.iafvivo.Safe.run("Calls.server", () -> server$(e)); }
        static void server$(ServerTickEvent.Post e) { fetchTick(); }
    }

    // ---------------------------------------------------------------- the flute
    private static final TicketType<ChunkPos> FETCH = TicketType.create("iafvivo_fetch", Comparator.comparingLong(ChunkPos::toLong), 300);

    private record Fetch(UUID dragon, ServerPlayer player, ServerLevel level, long until) {}
    private static final List<Fetch> FETCHING = new ArrayList<>();

    // ---------------------------------------------------------------- one flute, one dragon
    static final String KEY = "iafvivo_dragon";

    /** the dragon this flute is bound to, or null */
    public static UUID bound(ItemStack st) {
        CustomData c = st.get(DataComponents.CUSTOM_DATA);
        if (c == null) return null;
        CompoundTag t = c.copyTag();
        return t.hasUUID(KEY) ? t.getUUID(KEY) : null;
    }

    /** bind the flute to this dragon: it takes the dragon's name */
    public static void bind(ItemStack st, EntityDragonBase d, Player p) {
        CustomData.update(DataComponents.CUSTOM_DATA, st, t -> t.putUUID(KEY, d.getUUID()));
        rename(st, d);
        p.displayClientMessage(Component.translatable("iafvivo.flute.bound", d.getDisplayName()), true);
        d.level().playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.PLAYERS, 1f, 1.2f);
    }
    static void rename(ItemStack st, EntityDragonBase d) {
        Component n = Component.translatable("iafvivo.flute.named", d.getDisplayName().getString()).withStyle(s -> s.withItalic(false));
        if (!n.equals(st.get(DataComponents.CUSTOM_NAME))) st.set(DataComponents.CUSTOM_NAME, n);
    }

    /**
     * A bound flute: only its dragon hears it. Played: flying close by it comes down (as Ice and Fire's flute does),
     * and it comes and follows (fetched out of unloaded chunks: it shows up out of sight and flies in). Shift: the
     * staff's menu for it, from anywhere (if it is loaded).
     */
    public static void flute(ServerPlayer p, ItemStack st, UUID id) {
        ServerLevel lvl = p.serverLevel();
        Entity e = lvl.getEntity(id);
        if (e instanceof EntityDragonBase d && d.isAlive()) {
            if (!d.isOwnedBy(p)) { p.displayClientMessage(Component.translatable("iafvivo.flute.not_yours"), true); return; }
            rename(st, d);
            if (p.isShiftKeyDown()) { Orders.openMenu(d, p); return; }
            if (d.isVehicle()) return;
            double r = 16.0 * com.github.alexthe666.iceandfire.IafConfig.dragonFluteDistance;
            if ((d.isFlying() || d.isHovering()) && d.distanceToSqr(p) < r * r) d.onHearFlute(p);
            come(d, p, false);
            p.displayClientMessage(Component.translatable("iafvivo.flute.coming_one", d.getDisplayName()), true);
            return;
        }
        Spot s = Book.of(lvl).spots.get(id);
        if (s == null) { p.displayClientMessage(Component.translatable("iafvivo.flute.lost_bond"), true); return; }
        if (!s.owner().equals(p.getUUID())) { p.displayClientMessage(Component.translatable("iafvivo.flute.not_yours"), true); return; }
        if (!s.dim().equals(lvl.dimension().location().toString())) { p.displayClientMessage(Component.translatable("iafvivo.flute.other_dim"), true); return; }
        if (p.isShiftKeyDown()) { p.displayClientMessage(Component.translatable("iafvivo.flute.far"), true); return; }
        ChunkPos cp = new ChunkPos(s.pos());
        lvl.getChunkSource().addRegionTicket(FETCH, cp, 2, cp);
        FETCHING.removeIf(f -> f.dragon().equals(id));
        FETCHING.add(new Fetch(id, p, lvl, lvl.getGameTime() + 240));
        p.displayClientMessage(Component.translatable("iafvivo.flute.calling"), true);
    }

    static void fetchTick() {
        for (Iterator<Fetch> it = FETCHING.iterator(); it.hasNext(); ) {
            Fetch f = it.next();
            if (f.player().isRemoved() || f.player().level() != f.level()) { it.remove(); continue; }
            Entity e = f.level().getEntity(f.dragon());
            if (e instanceof EntityDragonBase d && d.isAlive()) {
                it.remove();
                if (!d.isVehicle()) {
                    come(d, f.player(), true);
                    f.player().displayClientMessage(Component.translatable("iafvivo.flute.coming_one", d.getDisplayName()), true);
                }
            } else if (f.level().getGameTime() > f.until()) {
                it.remove();
                f.player().displayClientMessage(Component.translatable("iafvivo.flute.lost"), true);
            }
        }
    }

    /** to the player and after them; from far away (or unloaded) it shows up out of sight first and flies in */
    static void come(EntityDragonBase d, ServerPlayer p, boolean fetched) {
        Orders.setToNest(d, false);
        d.setCommand(2);
        d.setInSittingPose(false);
        d.setTarget(null);
        if (d.isSleeping()) d.setInSittingPose(false);
        double far = d.distanceTo(p);
        if (fetched || far > 160) {
            // behind the player, out of the way of their look, about 60 blocks off and high up
            ServerLevel lvl = p.serverLevel();
            int view = lvl.getServer().getPlayerList().getViewDistance();
            double r = Math.min(60, Math.max(24, (view - 1) * 16 - 8));
            Vec3 look = p.getLookAngle().multiply(1, 0, 1);
            if (look.lengthSqr() < 1e-4) look = new Vec3(0, 0, 1);
            look = look.normalize();
            boolean grown = !d.isBaby() && d.getDragonStage() >= 2;
            double x = p.getX() - look.x * r, z = p.getZ() - look.z * r;
            int g = lvl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
            double y = grown ? Math.min(lvl.getMaxBuildHeight() - 8, Math.max(g + 18, p.getY() + 20)) : g + 0.5;
            d.getNavigation().stop();
            d.teleportTo(x, y, z);
            if (grown) { d.setHovering(true); d.setFlying(true); d.flightManager.setFlightTarget(p.position().add(0, 4, 0)); }
        }
    }
}
