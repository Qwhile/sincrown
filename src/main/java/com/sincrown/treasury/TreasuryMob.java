package com.sincrown.treasury;

import com.sincrown.SinCrown;
import com.sincrown.greed.GildedSlash;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.registries.DeferredRegister;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.util.GeckoLibUtil;

public abstract class TreasuryMob extends PathfinderMob implements GeoEntity {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, SinCrown.MODID);
    public static final Supplier<EntityType<GildedSlash>> SLASH = TYPES.register("gilded_slash", () ->
            EntityType.Builder.of(GildedSlash::new, MobCategory.MISC).sized(.25f, .25f).noSave().noSummon()
                    .clientTrackingRange(6).updateInterval(1).build("sincrown:gilded_slash"));
    public static final Supplier<EntityType<GildedTaxman>> TAXMAN = TYPES.register("gilded_taxman", () ->
            EntityType.Builder.of(GildedTaxman::new, MobCategory.MONSTER).sized(.7f,2.15f)
                    .clientTrackingRange(8).build("sincrown:gilded_taxman"));
    public static final Supplier<EntityType<VaultWarden>> WARDEN = TYPES.register("vault_warden", () ->
            EntityType.Builder.of(VaultWarden::new, MobCategory.MONSTER).sized(1.05f,2.22f)
                    .clientTrackingRange(8).build("sincrown:vault_warden"));
    public static final Supplier<EntityType<GildedSovereign>> SOVEREIGN = TYPES.register("gilded_sovereign", () ->
            EntityType.Builder.of(GildedSovereign::new, MobCategory.MONSTER).sized(1.55f, 3.5f)
                    .clientTrackingRange(10).updateInterval(2).build("sincrown:gilded_sovereign"));

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        GildedTaxman.listen();
        GildedSovereign.listen();
        bus.addListener((RegisterSpawnPlacementsEvent event) -> {
            event.register(TAXMAN.get(),SpawnPlacementTypes.ON_GROUND,Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    TreasuryNative::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
            event.register(WARDEN.get(),SpawnPlacementTypes.ON_GROUND,Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    TreasuryNative::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
        });
        bus.addListener((EntityAttributeCreationEvent event) -> {
            event.put(TAXMAN.get(), TreasuryNative.attributes(false));
            event.put(WARDEN.get(), TreasuryNative.attributes(true));
            event.put(SOVEREIGN.get(), GildedSovereign.attributes());
        });
    }

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    protected TreasuryMob(EntityType<? extends PathfinderMob> type, Level level) { super(type, level); }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
