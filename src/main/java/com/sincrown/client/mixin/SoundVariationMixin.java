package com.sincrown.client.mixin;

import com.sincrown.SinCrown;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractSoundInstance.class)
abstract class SoundVariationMixin {
    @Shadow @Final protected ResourceLocation location;
    @Shadow protected RandomSource random;
    @Unique private float sincrown$gain = 1;
    @Unique private float sincrown$tuning = 1;

    // Roll once after vanilla picks a file. Tickable sounds read both getters repeatedly.
    @Inject(method = "resolve", at = @At("RETURN"))
    private void sincrown$vary(SoundManager manager, CallbackInfoReturnable<WeighedSoundEvents> result) {
        if (!location.getNamespace().equals(SinCrown.MODID) || result.getReturnValue() == null) return;
        String cue = location.getPath();
        boolean timed = cue.startsWith("asmodeus_") || cue.startsWith("lucifer_")
                || cue.startsWith("beelzebub_") || cue.contains("boss_")
                || cue.endsWith("_ambient") || cue.endsWith("_charge") || cue.endsWith("_chant")
                || cue.startsWith("garden_") || cue.startsWith("belphegor_");
        sincrown$tuning = 1 + (random.nextFloat() * 2 - 1) * (timed ? .003f : .045f);
        sincrown$gain = .9f + random.nextFloat() * .1f;
    }

    @Inject(method = "getVolume", at = @At("RETURN"), cancellable = true)
    private void sincrown$volume(CallbackInfoReturnable<Float> result) {
        if (sincrown$gain != 1) result.setReturnValue(result.getReturnValueF() * sincrown$gain);
    }

    @Inject(method = "getPitch", at = @At("RETURN"), cancellable = true)
    private void sincrown$pitch(CallbackInfoReturnable<Float> result) {
        if (sincrown$tuning != 1) result.setReturnValue(result.getReturnValueF() * sincrown$tuning);
    }
}
