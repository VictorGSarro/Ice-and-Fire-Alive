import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Patches the Ice and Fire jar in place (no extra mod):
 *  - DragonTabulaModelAnimator.setRotationAngles: calls Alive.apply(model, dragon, ageInTicks) before returning
 *  - LayerDragonArmor: armour drawn with vanilla armour render type (no depth fight with the skin)
 *  - LayerDragonBanner: banner moved back to the end of the longer chest
 *  and adds the Alive classes to the jar. */
public class Patcher {
    static final String ANIM = "com/github/alexthe666/iceandfire/client/model/animator/DragonTabulaModelAnimator.class";
    static final String ARMOR = "com/github/alexthe666/iceandfire/client/render/entity/layer/LayerDragonArmor.class";
    static final String DRAGON = "com/github/alexthe666/iceandfire/entity/EntityDragonBase.class";
    static final String SKIN = "com/github/alexthe666/iceandfire/client/render/entity/RenderDragonBase.class";
    static final String BANNER = "com/github/alexthe666/iceandfire/client/render/entity/layer/LayerDragonBanner.class";
    static final String SET_DESC = "(Ldev/vladeezyy/rampart/client/model/TabulaModel;Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;FFFFFF)V";
    static final String RENDER_DESC = "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILcom/github/alexthe666/iceandfire/entity/EntityDragonBase;FFFFFF)V";
    static int hits = 0;
    static final boolean FULL = Boolean.getBoolean("full");   // default: armour + banner fixes only

    public static void main(String[] a) throws Exception {
        Path in = Paths.get(a[0]), out = Paths.get(a[1]), extra = Paths.get(a[2]);
        try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(in));
             ZipOutputStream zout = new ZipOutputStream(Files.newOutputStream(out))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                byte[] data = zin.readAllBytes();
                String n = e.getName();
                if (n.equals(ANIM) && FULL) data = patch(data, Patcher::anim);
                else if (n.equals(ARMOR)) data = patch(data, Patcher::armor);
                else if (n.equals(BANNER)) data = patch(data, Patcher::banner);
                else if (n.equals(SKIN)) data = patch(data, Patcher::skin);
                else if (n.equals(DRAGON) && FULL) data = patch(data, Patcher::blink);
                ZipEntry ne = new ZipEntry(n); ne.setTime(e.getTime());
                zout.putNextEntry(ne); zout.write(data); zout.closeEntry();
            }
            // GoT fix classes (armour painted into the skin), always
            Path fix = Paths.get(System.getProperty("fix", "/home/claude/priv/mod/gotfix/build/classes/java/main"));
            try (var walk = Files.walk(fix)) {
                for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                    String n = fix.relativize(p).toString().replace('\\', '/');
                    zout.putNextEntry(new ZipEntry(n)); zout.write(Files.readAllBytes(p)); zout.closeEntry();
                }
            }
            // the Alive classes (only in FULL mode)
            if (FULL) try (var walk = Files.walk(extra)) {
                for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                    String n = extra.relativize(p).toString().replace('\\', '/');
                    zout.putNextEntry(new ZipEntry(n)); zout.write(Files.readAllBytes(p)); zout.closeEntry();
                }
            }
        }
        System.out.println("patches aplicados: " + hits);
        if (hits != (FULL ? 5 : 3)) throw new IllegalStateException("numero de patches inesperado");
    }

    interface Fn { boolean apply(ClassNode c); }
    static byte[] patch(byte[] data, Fn f) {
        ClassNode c = new ClassNode(); new ClassReader(data).accept(c, 0);
        if (f.apply(c)) hits++;
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS); c.accept(w); return w.toByteArray();
    }

    static boolean anim(ClassNode c) {
        for (MethodNode m : c.methods) {
            if (!m.name.equals("setRotationAngles") || !m.desc.equals(SET_DESC)) continue;
            int n = 0;
            for (AbstractInsnNode i : m.instructions.toArray()) {
                if (i.getOpcode() != Opcodes.RETURN) continue;
                InsnList l = new InsnList();
                l.add(new VarInsnNode(Opcodes.ALOAD, 1));
                l.add(new VarInsnNode(Opcodes.ALOAD, 2));
                l.add(new VarInsnNode(Opcodes.FLOAD, 5));
                l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "dev/iafvivo/client/Alive", "apply",
                        "(Ldev/vladeezyy/rampart/client/model/TabulaModel;Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;F)V", false));
                m.instructions.insertBefore(i, l); n++;
            }
            return n > 0;
        }
        return false;
    }

    static boolean armor(ClassNode c) {
        for (MethodNode m : c.methods) {
            if (!m.name.equals("render") || !m.desc.equals(RENDER_DESC)) continue;
            for (AbstractInsnNode i : m.instructions.toArray())
                if (i instanceof MethodInsnNode mi && mi.owner.equals("net/minecraft/client/renderer/RenderType") && mi.name.equals("entityCutoutNoCull")) {
                    mi.name = "armorCutoutNoCull"; return true;
                }
        }
        return false;
    }

    static boolean blink(ClassNode c) {
        for (MethodNode m : c.methods) {
            if (!m.name.equals("isBlinking") || !m.desc.equals("()Z")) continue;
            m.instructions.clear(); m.tryCatchBlocks.clear(); m.localVariables = null;
            m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
            m.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "dev/iafvivo/Blink", "isBlinking",
                    "(Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;)Z", false));
            m.instructions.add(new InsnNode(Opcodes.IRETURN));
            return true;
        }
        return false;
    }

    static boolean skin(ClassNode c) {
        for (MethodNode m : c.methods) {
            if (!m.name.equals("getTextureLocation")
                    || !m.desc.equals("(Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;)Lnet/minecraft/resources/ResourceLocation;")) continue;
            int n = 0;
            for (AbstractInsnNode i : m.instructions.toArray()) {
                if (i.getOpcode() != Opcodes.ARETURN) continue;
                InsnList l = new InsnList();
                l.add(new VarInsnNode(Opcodes.ALOAD, 1));
                l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "com/github/alexthe666/iceandfire/client/texture/GotArmorSkin", "wrap",
                        "(Lnet/minecraft/resources/ResourceLocation;Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;)Lnet/minecraft/resources/ResourceLocation;", false));
                m.instructions.insertBefore(i, l); n++;
            }
            return n > 0;
        }
        return false;
    }

    static boolean banner(ClassNode c) {
        for (MethodNode m : c.methods) {
            if (!m.name.equals("render") || !m.desc.equals(RENDER_DESC)) continue;
            for (AbstractInsnNode i : m.instructions.toArray())
                if (i instanceof LdcInsnNode ld && ld.cst instanceof Float f && f == 0.4f) {
                    ld.cst = 0.4f + 3f / 16f; return true;
                }
        }
        return false;
    }
}
