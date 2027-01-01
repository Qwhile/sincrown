package com.sincrown.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.sincrown.config.SinCrownConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Let Iris take its own no-pack branch for skyless realms, without changing the user's active pack. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
abstract class IrisRealmMixin {
    // Use the requested dimension, not Minecraft.level (which can still point to the departure level).
    @ModifyExpressionValue(method = "createPipeline(Lnet/irisshaders/iris/shaderpack/materialmap/NamespacedId;)Lnet/irisshaders/iris/pipeline/WorldRenderingPipeline;",
            at = @At(value = "FIELD", target = "Lnet/irisshaders/iris/Iris;currentPack:Lnet/irisshaders/iris/shaderpack/ShaderPack;", ordinal = 0),
            require = 0)
    @Coerce
    private static Object sincrown$realmPack(@Coerce Object pack, @Coerce Object dimension) {
        if (pack == null || dimension == null) return pack;
        return switch (dimension.toString()) {
            case "sincrown:mirror_rift", "sincrown:sunken_treasury", "sincrown:cinder_fissure",
                    "sincrown:rot_banquet", "sincrown:slumber_realm", "sincrown:crimson_garden",
                    "sincrown:inverted_firmament" -> SinCrownConfig.NATIVE_REALM_SKIES.get() ? null : pack;
            default -> pack;
        };
    }
}
