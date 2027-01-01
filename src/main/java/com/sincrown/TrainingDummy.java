package com.sincrown;

import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

public final class TrainingDummy extends PathfinderMob implements GeoEntity {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, SinCrown.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SinCrown.MODID);
    public static final Supplier<EntityType<TrainingDummy>> TYPE = TYPES.register("training_dummy", () ->
            EntityType.Builder.of(TrainingDummy::new, MobCategory.MISC).sized(.9f, 1.94f)
                    .build("sincrown:training_dummy"));
    public static final Supplier<Item> ITEM = ITEMS.register("training_dummy", () -> new Item(new Item.Properties().stacksTo(16)) {
        @Override public InteractionResult useOn(UseOnContext ctx) {
            Level level = ctx.getLevel();
            var base = ctx.getClickedPos();
            var pos = base.above();
            Player player = ctx.getPlayer();
            if (player == null || ctx.getClickedFace() != Direction.UP || !player.mayBuild()
                    || !level.mayInteract(player, pos) || !level.getBlockState(base).isFaceSturdy(level, base, Direction.UP))
                return InteractionResult.FAIL;
            if (level.isClientSide) return InteractionResult.SUCCESS;
            var dummy = new TrainingDummy(TYPE.get(), level);
            float yaw = player.getYRot() + 180;
            dummy.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, yaw, 0);
            dummy.setYHeadRot(yaw);
            dummy.setYBodyRot(yaw);
            var box = dummy.getBoundingBox();
            if (!level.noCollision(dummy, box) || !level.getEntities(dummy, box, Entity::isPickable).isEmpty()
                    || !level.addFreshEntity(dummy)) return InteractionResult.FAIL;
            ctx.getItemInHand().consume(1, player);
            dummy.playSound(SoundEvents.WOOD_PLACE, 1, .8f);
            return InteractionResult.CONSUME;
        }
    });

    static void register(IEventBus bus) {
        TYPES.register(bus);
        ITEMS.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(TYPE.get(), Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 100).add(Attributes.KNOCKBACK_RESISTANCE, 1).build()));
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post event) -> {
            if (event.getEntity() instanceof TrainingDummy dummy && !dummy.level().isClientSide
                    && event.getNewDamage() > 0 && Float.isFinite(event.getNewDamage())) {
                // Post runs after mitigation and health subtraction, before the death check.
                dummy.setHealth(dummy.getMaxHealth());
                dummy.recordHit(event.getNewDamage());
            }
        });
    }

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private static final RawAnimation HIT = RawAnimation.begin().thenPlay("animation.training_dummy.hit");
    private long start, last;
    private double total;

    public TrainingDummy(EntityType<? extends TrainingDummy> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoAi(true);
    }

    private void recordHit(float damage) {
        long now = level().getGameTime();
        if (total == 0 || now - last >= 100) {
            start = now;
            total = 0;
        }
        total += damage;
        last = now;
        double seconds = Math.max(1, (now - start) / 20.0);
        setCustomName(Component.translatable("sincrown.dummy.stats", format(damage), format(total), format(total / seconds)));
        setCustomNameVisible(true);
        triggerAnim("post", "hit");
    }

    private static String format(double value) { return String.format(Locale.ROOT, "%.2f", value); }

    @Override public void tick() {
        super.tick();
        if (!level().isClientSide && (total == 0 || level().getGameTime() - last >= 100) && hasCustomName()) {
            total = 0;
            setCustomName(null);
            setCustomNameVisible(false);
        }
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!player.isShiftKeyDown() || !player.getItemInHand(hand).isEmpty() || !player.mayBuild()
                || !level().mayInteract(player, blockPosition())) return InteractionResult.PASS;
        if (!level().isClientSide && !isRemoved()) {
            playSound(SoundEvents.WOOD_BREAK, 1, .9f);
            discard();
            if (!player.isCreative()) player.getInventory().placeItemBackInInventory(ITEM.get().getDefaultInstance());
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override public boolean isPushable() { return false; }
    @Override protected int decreaseAirSupply(int air) { return air; }
    @Override public boolean causeFallDamage(float distance, float multiplier, DamageSource source) { return false; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.WOOD_HIT; }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "post", 0, state -> PlayState.STOP).triggerableAnim("hit", HIT));
    }
}
