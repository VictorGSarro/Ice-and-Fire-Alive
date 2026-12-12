package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Numbers per dragon species and age, on top of config/iafvivo-numeros.toml. In config/iafvivo-dragoes.json each
 * block changes only the numbers it names and inherits the rest, from the most general to the most particular:
 * the .toml value, then "todos", then the age ("estagio_3"), then the species ("fogo", "gelo", "raio"), then the
 * species at that age ("fogo.estagio_5"). Any number of the .toml can go in a block, by its name. The file is read
 * again when it changes, so it can be tuned with the game running.
 */
public final class Tune {
    private Tune() {}

    static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("iafvivo-dragoes.json");
    private static Map<String, Map<String, Double>> blocks = new HashMap<>();
    private static long stamp = Long.MIN_VALUE, checked;

    public static String species(EntityDragonBase d) {
        String n = d.getClass().getSimpleName();
        return n.contains("Ice") ? "gelo" : n.contains("Lightning") ? "raio" : n.contains("Fire") ? "fogo" : n.toLowerCase();
    }

    /** the number `key` for this dragon (base: the .toml value) */
    public static double of(EntityDragonBase d, String key, double base) {
        load();
        if (blocks.isEmpty()) return base;
        String sp = species(d), st = "estagio_" + d.getDragonStage();
        double v = base;
        for (String b : new String[]{"todos", st, sp, sp + "." + st}) {
            Map<String, Double> m = blocks.get(b);
            if (m != null && m.containsKey(key)) v = m.get(key);
        }
        return v;
    }
    public static float of(EntityDragonBase d, String key, float base) { return (float) of(d, key, (double) base); }

    static synchronized void load() {
        long now = System.currentTimeMillis();
        if (now - checked < 2000) return;
        checked = now;
        try {
            if (!Files.exists(FILE)) { Files.writeString(FILE, EXAMPLE); }
            long t = Files.getLastModifiedTime(FILE).toMillis();
            if (t == stamp) return;
            stamp = t;
            Map<String, Map<String, Double>> out = new HashMap<>();
            JsonObject o = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
            for (var e : o.entrySet()) {
                if (!e.getValue().isJsonObject() || e.getKey().startsWith("_")) continue;
                Map<String, Double> m = new HashMap<>();
                for (Map.Entry<String, JsonElement> v : e.getValue().getAsJsonObject().entrySet())
                    if (v.getValue().isJsonPrimitive() && v.getValue().getAsJsonPrimitive().isNumber()) m.put(v.getKey(), v.getValue().getAsDouble());
                    else if (v.getValue().isJsonPrimitive() && v.getValue().getAsJsonPrimitive().isBoolean()) m.put(v.getKey(), v.getValue().getAsBoolean() ? 1.0 : 0.0);
                out.put(e.getKey(), m);
            }
            blocks = out;
        } catch (Exception ex) {
            org.slf4j.LoggerFactory.getLogger("iafvivo").warn("[IaF Vivo] iafvivo-dragoes.json could not be read ({})", ex.toString());
        }
    }

    static final String EXAMPLE = """
            {
              "_leia": "Cada bloco muda só os números que cita e herda o resto. Ordem: iafvivo-numeros.toml, depois 'todos', depois a idade ('estagio_1' a 'estagio_5'), depois a espécie ('fogo', 'gelo', 'raio'), depois a espécie naquela idade ('fogo.estagio_5'). Vale qualquer número do .toml pelo nome.",
              "todos": {},
              "estagio_2": { "dragao_irritacao_golpe": 0.25, "escalada_altura_entrada": 2.5 },
              "estagio_5": { "dragao_irritacao_golpe": 0.08, "dragao_irritacao_passa": 0.05 },
              "gelo": {},
              "raio": { "dragao_irritacao_passa": 0.02 },
              "fogo.estagio_5": {}
            }
            """;
}
