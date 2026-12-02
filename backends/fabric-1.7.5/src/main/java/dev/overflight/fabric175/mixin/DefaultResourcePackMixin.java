package dev.overflight.fabric175.mixin;

import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.resource.DefaultResourcePack;
import net.minecraft.util.Identifier;

import dev.overflight.fabric175.Overflight175;

/**
 * 1.7.5 serves only the minecraft namespace from the classpath, and Legacy Fabric API (which would add mod resource
 * packs) does not exist for it. The game's own pack is taught the mod's namespace instead, so its textures load like
 * vanilla ones, .mcmeta included.
 */
@Mixin(DefaultResourcePack.class)
public class DefaultResourcePackMixin {

    @Inject(method = "openClassLoader", at = @At("HEAD"), cancellable = true)
    private void overflight$open(Identifier id, CallbackInfoReturnable<InputStream> cir) {
        if (Overflight175.MODID.equals(id.getNamespace())) {
            cir.setReturnValue(Overflight175.class.getResourceAsStream("/assets/" + Overflight175.MODID + "/" + id.getPath()));
        }
    }

    @Inject(method = "getNamespaces", at = @At("RETURN"), cancellable = true)
    private void overflight$namespaces(CallbackInfoReturnable<Set<String>> cir) {
        Set<String> namespaces = new HashSet<String>(cir.getReturnValue());
        namespaces.add(Overflight175.MODID);
        cir.setReturnValue(namespaces);
    }
}
