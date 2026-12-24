package com.hlysine.create_connected.mixin;

import com.hlysine.create_connected.compat.ModMixin;
import com.llamalad7.mixinextras.MixinExtrasBootstrap;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;
import org.spongepowered.asm.util.Annotations;

import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LoggerFactory.getLogger("create_connected");
    private boolean isFrameworkInstalled;

    @Override
    public void onLoad(String mixinPackage) {
        MixinExtrasBootstrap.init();
        try {
            Class.forName("com.hlysine.create_connected.CreateConnected", false, this.getClass().getClassLoader());
            isFrameworkInstalled = true;
        } catch (Exception e) {
            isFrameworkInstalled = false;
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    /**
     * Create Fly fixes that Create Fly has since fixed itself, by the method they inject into. When
     * the target no longer has that method, the fix is upstream and the mixin is skipped; without
     * this, {@code defaultRequire: 1} would crash the game on start-up on the newer Create Fly.
     * Checked against the bytecode, not a version number, so it also holds for any later build.
     */
    private static final Map<String, String[]> ONLY_WHILE_TARGET_HAS = Map.of(
            // Create Fly 26.2-6.0.9-3 rewrote extract (ZurrTum/Create-Fly#370) and dropped this signature.
            "com.hlysine.create_connected.mixin.createfixes.ArmInteractionPointExtractMixin",
            new String[] { "extract", "(Lcom/zurrtum/create/content/kinetics/mechanicalArm/ArmBlockEntity;IIZ)Lnet/minecraft/world/item/ItemStack;" }
    );

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String[] needed = ONLY_WHILE_TARGET_HAS.get(mixinClassName);
        if (needed != null && !targetHasMethod(targetClassName, needed[0], needed[1])) {
            LOGGER.info("Create Fly already fixes what {} patched: skipping it", mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1));
            return false;
        }
        try {
            List<AnnotationNode> annotationNodes = MixinService.getService().getBytecodeProvider().getClassNode(mixinClassName).visibleAnnotations;
            if (annotationNodes == null) return true;

            boolean shouldApply = true;
            for (AnnotationNode node : annotationNodes) {
                if (node.desc.equals(Type.getDescriptor(ModMixin.class))) {
                    List<String> mods = Annotations.getValue(node, "mods", true);
                    boolean applyIfPresent = Annotations.getValue(node, "applyIfPresent", Boolean.TRUE);
                    boolean anyModsLoaded = anyModsLoaded(mods);
                    shouldApply = anyModsLoaded == applyIfPresent;
                }
            }
            return shouldApply;
        } catch (ClassNotFoundException | IOException ignored) {
        }
        return isFrameworkInstalled; // this makes sure that forge's helpful mods not found screen shows up
    }

    private static boolean targetHasMethod(String targetClassName, String name, String desc) {
        try {
            ClassNode target = MixinService.getService().getBytecodeProvider().getClassNode(targetClassName);
            for (MethodNode method : target.methods) {
                if (method.name.equals(name) && method.desc.equals(desc)) return true;
            }
            return false;
        } catch (ClassNotFoundException | IOException e) {
            return true; // cannot tell: apply it, and let Mixin report a real mismatch
        }
    }

    /**
     * Was {@code FMLLoader.getLoadingModList()}, which reads the list being assembled during
     * loading. Fabric's loader is already queryable at mixin-plugin time, so this is a direct
     * lookup instead.
     */
    private static boolean anyModsLoaded(List<String> mods) {
        for (String mod : mods) {
            if (FabricLoader.getInstance().isModLoaded(mod)) return true;
        }
        return false;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {

    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

    }
}