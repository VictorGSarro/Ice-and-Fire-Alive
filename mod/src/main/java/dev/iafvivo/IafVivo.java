package dev.iafvivo;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(IafVivo.MODID)
public class IafVivo {
    public static final String MODID = "iafvivo";
    public IafVivo(IEventBus bus, net.neoforged.fml.ModContainer mc) {
        Num.register(mc, bus);                    // config/iafvivo-numeros.toml
        Roars.SOUNDS.register(bus);
        Despawner.init();                         // its item joins the register before it is handed over
        Feeding.init();                           // the roasted dragon meal, likewise
        Saddle.ITEMS.register(bus);
    }
}
