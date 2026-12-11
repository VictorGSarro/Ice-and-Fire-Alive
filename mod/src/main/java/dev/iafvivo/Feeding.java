package dev.iafvivo;

import com.github.alexthe666.iceandfire.api.FoodUtils;
import com.github.alexthe666.iceandfire.entity.DragonType;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.ChatFormatting;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.List;
import java.util.Set;

/**
 * Feeding and growing. A tamed dragon grows only a day at a time: when its day (24000 ticks) is over, if it ate enough
 * that day it is a day older, otherwise it stays as it was. What it needs grows with its age (a hatchling a few bits of
 * meat, an old adult stacks of it). Each dragon has a favourite (an animal, and that animal's meat; ice dragons may love
 * fish, lightning dragons copper), shown in its inventory.
 * Points: food 1 an item; its favourite meat 5; a whole animal it kills 5 (not monsters, dragons or golems); its
 * favourite animal 10; raw dragon meal 10; roasted dragon meal 20 and one double day (a fed day counts as two),
 * at most 4 kept.
 */
public final class Feeding {
    private Feeding() {}

    public static final DeferredHolder<Item, Item> ROASTED = Saddle.ITEMS.register("roasted_dragon_meal", () -> new Item(new Item.Properties()) {
        @Override public void appendHoverText(ItemStack st, Item.TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
            tip.add(Component.translatable("item.iafvivo.roasted_dragon_meal.desc").withStyle(ChatFormatting.GRAY));
        }
    });

    /** loads the class (and so registers its item) while the register is still open */
    static void init() {}

    public record Fav(String key, Item icon, Set<Item> items, Set<EntityType<?>> animals) {}
    static final Fav COW = new Fav("cow", Items.BEEF, Set.of(Items.BEEF, Items.COOKED_BEEF), Set.of(EntityType.COW, EntityType.MOOSHROOM)),
            PIG = new Fav("pig", Items.PORKCHOP, Set.of(Items.PORKCHOP, Items.COOKED_PORKCHOP), Set.of(EntityType.PIG)),
            SHEEP = new Fav("sheep", Items.MUTTON, Set.of(Items.MUTTON, Items.COOKED_MUTTON), Set.of(EntityType.SHEEP)),
            CHICKEN = new Fav("chicken", Items.CHICKEN, Set.of(Items.CHICKEN, Items.COOKED_CHICKEN), Set.of(EntityType.CHICKEN)),
            RABBIT = new Fav("rabbit", Items.RABBIT, Set.of(Items.RABBIT, Items.COOKED_RABBIT), Set.of(EntityType.RABBIT)),
            COD = new Fav("cod", Items.COD, Set.of(Items.COD, Items.COOKED_COD), Set.of(EntityType.COD)),
            SALMON = new Fav("salmon", Items.SALMON, Set.of(Items.SALMON, Items.COOKED_SALMON), Set.of(EntityType.SALMON)),
            COPPER = new Fav("copper", Items.COPPER_INGOT, Set.of(Items.COPPER_INGOT, Items.RAW_COPPER), Set.of());
    static final List<Fav> ALL = List.of(COW, PIG, SHEEP, CHICKEN, RABBIT, COD, SALMON, COPPER);
    static List<Fav> choices(EntityDragonBase d) {
        if (d.dragonType == DragonType.ICE) return List.of(COW, PIG, SHEEP, CHICKEN, RABBIT, COD, SALMON);
        if (d.dragonType == DragonType.LIGHTNING) return List.of(COW, PIG, SHEEP, CHICKEN, RABBIT, COPPER);
        return List.of(COW, PIG, SHEEP, CHICKEN, RABBIT);
    }
    public static Fav byKey(String k) { for (Fav f : ALL) if (f.key.equals(k)) return f; return COW; }

    static CompoundTag tag(EntityDragonBase d) { return Orders.tag(d); }

    public static Fav favourite(EntityDragonBase d) {
        CompoundTag t = tag(d);
        if (!t.contains("fav")) {
            List<Fav> c = choices(d);
            t.putString("fav", c.get(Math.floorMod(d.getUUID().hashCode() * 31 + 7, c.size())).key);
        }
        return byKey(t.getString("fav"));
    }

    /** this system decides its growing (tamed dragons; the wild grow as Ice and Fire has them) */
    public static boolean controls(EntityDragonBase d) { return d.isTame(); }

    /** what it must eat in a day, by its age in days */
    public static int need(EntityDragonBase d) {
        double a = Math.max(0, d.getAgeInDays());
        return (int) Math.round(Num.comida_por_dia_base + Math.pow(a, 1.5) / Num.comida_por_dia_divisor);
    }
    public static int eaten(EntityDragonBase d) { return Math.round(tag(d).getFloat("eaten")); }
    public static int bonus(EntityDragonBase d) { return tag(d).getInt("bonusDays"); }

    /** points of one item (0: not its food) */
    static int points(EntityDragonBase d, ItemStack st) {
        Item it = st.getItem();
        if (it == ROASTED.get()) return Num.comida_assada;
        if (it == IafItemRegistry.DRAGON_MEAL.get()) return Num.comida_racao;
        if (favourite(d).items.contains(it)) return Num.comida_favorita;
        if (it == Items.COPPER_INGOT || it == Items.RAW_COPPER) return 0;
        if (FoodUtils.getFoodPoints(st, true, d.dragonType.isPiscivore()) > 0 || st.getFoodProperties(null) != null) return Num.comida_comum;
        return 0;
    }

    static void add(EntityDragonBase d, float pts) {
        CompoundTag t = tag(d);
        t.putFloat("eaten", Math.min(need(d), t.getFloat("eaten") + pts));
    }

    /**
     * from the hand (its owner): true when it was food and was dealt with here (eaten or refused).
     * Sickly / creative dragon meals are left to Ice and Fire.
     */
    public static boolean feed(EntityDragonBase d, Player p, ItemStack st) {
        if (st.isEmpty() || st.getItem() == IafItemRegistry.SICKLY_DRAGON_MEAL.get() || st.getItem() == IafItemRegistry.CREATIVE_DRAGON_MEAL.get()) return false;
        int pts = points(d, st);
        if (pts <= 0) return false;
        boolean roast = st.getItem() == ROASTED.get();
        boolean wants = eaten(d) < need(d) || d.getHunger() < 100 || d.getHealth() < d.getMaxHealth() || (roast && bonus(d) < Num.comida_dias_bonus_max);
        if (!wants) {
            Acts.play(d, Acts.REFUSE, 0, 40);
            p.displayClientMessage(Component.translatable("iafvivo.food.full", d.getDisplayName()), true);
            return true;
        }
        Acts.play(d, Acts.EAT, 0, 30);
        Bond.fed(d);
        boolean fav = favourite(d).items.contains(st.getItem());
        if (fav) Bond.add(d, Num.comida_vinculo_favorita);
        add(d, pts);
        if (roast) tag(d).putInt("bonusDays", Math.min(Num.comida_dias_bonus_max, bonus(d) + 1));
        int fill = Math.max(FoodUtils.getFoodPoints(st, true, d.dragonType.isPiscivore()), pts * 5);
        d.setHunger(Math.min(100, d.getHunger() + fill));
        d.heal(Math.min(Num.comida_cura_max, pts));
        d.level().playSound(null, d.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 1.2f, 0.6f + d.getRandom().nextFloat() * 0.2f);
        if (!p.getAbilities().instabuild) st.shrink(1);
        p.displayClientMessage(Component.translatable(fav ? "iafvivo.food.ate_fav" : "iafvivo.food.ate", d.getDisplayName(), eaten(d), need(d)), true);
        if (p instanceof ServerPlayer sp) sync(d, sp);
        return true;
    }

    /** server -> owner: what the inventory shows */
    public record Info(int dragon, String fav, int eaten, int need, int bonus) implements CustomPacketPayload {
        public static final Type<Info> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "food_info"));
        public static final StreamCodec<ByteBuf, Info> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Info::dragon, ByteBufCodecs.STRING_UTF8, Info::fav, ByteBufCodecs.VAR_INT, Info::eaten,
                ByteBufCodecs.VAR_INT, Info::need, ByteBufCodecs.VAR_INT, Info::bonus, Info::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public static void sync(EntityDragonBase d, ServerPlayer p) {
        PacketDistributor.sendToPlayer(p, new Info(d.getId(), favourite(d).key, eaten(d), need(d), bonus(d)));
    }

    /** the day is over: a day older if it ate enough (two with a double day kept), then a new day */
    static void dayOver(EntityDragonBase d) {
        CompoundTag t = tag(d);
        boolean fed = t.getFloat("eaten") >= need(d);
        t.putFloat("eaten", 0f);
        if (!fed || d.isAgingDisabled()) {
            if (!fed && d.getOwner() instanceof Player p && p.distanceToSqr(d) < 96 * 96)
                p.displayClientMessage(Component.translatable("iafvivo.food.no_growth", d.getDisplayName()), false);
            return;
        }
        int days = 1, b = bonus(d);
        if (b > 0) { days = 2; t.putInt("bonusDays", b - 1); }
        int stage = d.getDragonStage();
        d.growDragon(days);
        ((dev.iafvivo.mixin.DragonGrowInvoker) d).iafvivo$updateAttributes();
        d.growDragon(0);
        if (d.getOwner() instanceof Player p && p.distanceToSqr(d) < 96 * 96)
            p.displayClientMessage(Component.translatable(d.getDragonStage() != stage ? "iafvivo.food.stage" : days == 2 ? "iafvivo.food.grew2" : "iafvivo.food.grew",
                    d.getDisplayName(), d.getAgeInDays(), d.getDragonStage()), false);
    }

    /** grown at once (the creative dragon meal) */
    public static void growNow(EntityDragonBase d, int days) {
        if (d.isAgingDisabled()) return;
        d.growDragon(days);
        ((dev.iafvivo.mixin.DragonGrowInvoker) d).iafvivo$updateAttributes();
        d.growDragon(0);
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) { dev.iafvivo.Safe.run("Feeding.tick", () -> tick$(e)); }
        static void tick$(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide || d.tickCount % 20 != 7 || !controls(d) || d.isModelDead()) return;
            CompoundTag t = tag(d);
            long now = d.level().getGameTime();
            if (!t.contains("dayAt")) { t.putLong("dayAt", now); favourite(d); return; }
            if (now - t.getLong("dayAt") >= 24000L) { t.putLong("dayAt", now); dayOver(d); }
        }

        /** a whole animal it caught (not monsters, dragons, golems or people) */
        @SubscribeEvent
        public static void kill(LivingDeathEvent e) { dev.iafvivo.Safe.run("Feeding.kill", () -> kill$(e)); }
        static void kill$(LivingDeathEvent e) {
            if (!(e.getSource().getEntity() instanceof EntityDragonBase d) || d.level().isClientSide || !controls(d)) return;
            LivingEntity v = e.getEntity();
            if (v instanceof Enemy || v instanceof EntityDragonBase || v instanceof AbstractGolem || v instanceof Player) return;
            add(d, favourite(d).animals.contains(v.getType()) ? Num.caca_favorita : Num.caca_comum);
        }
    }

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Reg {
        @SubscribeEvent
        public static void net(RegisterPayloadHandlersEvent e) {
            e.registrar("1").playToClient(Info.TYPE, Info.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.iafvivo.client.FoodHud.info(p)));
        }
        @SubscribeEvent
        public static void tabs(BuildCreativeModeTabContentsEvent e) {
            if (e.getTabKey() == CreativeModeTabs.FOOD_AND_DRINKS) e.accept(ROASTED.get());
            // and in Ice and Fire's own items tab
            else if (e.getTab().getDisplayName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                    && tc.getKey().equals("itemGroup.iceandfire.items")) e.accept(ROASTED.get());
        }
    }
}
