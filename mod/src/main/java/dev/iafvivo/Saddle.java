package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.ItemDragonArmor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * The dragon saddle: goes in the body armour slot (no armour of its own, drawn as a brown leather saddle). With a
 * saddle (or any body armour) the rider can't be thrown off in a fight in the air.
 */
public final class Saddle {
    private Saddle() {}

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, IafVivo.MODID);
    public static final DeferredHolder<Item, Item> SADDLE = ITEMS.register("dragon_saddle", () -> new SaddleItem());

    public static final class SaddleItem extends ItemDragonArmor {
        SaddleItem() { super(ItemDragonArmor.DragonArmorType.IRON, 2); }
        @Override public String getDescriptionId() { return "item.iafvivo.dragon_saddle"; }
        @Override public void appendHoverText(ItemStack st, Item.TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
            tip.add(Component.translatable("item.iafvivo.dragon_saddle.desc").withStyle(ChatFormatting.GRAY));
        }
    }

    /** a saddle (ours or a plain one), or armour on its body: the rider is strapped in. Ice and Fire keeps its armour
     *  in the dragon's own inventory, not in the equipment slots */
    public static boolean strapped(EntityDragonBase d) {
        if (d.dragonInventory != null)
            for (int i = 0; i < d.dragonInventory.getContainerSize(); i++) {
                Item it = d.dragonInventory.getItem(i).getItem();
                if (it instanceof ItemDragonArmor a && a.dragonSlot == 2) return true;
                if (it instanceof net.minecraft.world.item.SaddleItem) return true;
            }
        for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            Item it = d.getItemBySlot(s).getItem();
            if (it instanceof ItemDragonArmor a && a.dragonSlot == 2) return true;
        }
        return false;
    }
    public static boolean saddled(EntityDragonBase d) {
        for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET})
            if (d.getItemBySlot(s).getItem() instanceof SaddleItem) return true;
        return false;
    }

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Tabs {
        @SubscribeEvent
        public static void tabs(BuildCreativeModeTabContentsEvent e) {
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(SADDLE.get());
            if (e.getTabKey() == CreativeModeTabs.OP_BLOCKS || e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(Despawner.ITEM.get());
        }
    }
}
