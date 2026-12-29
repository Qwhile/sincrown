package com.sincrown.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sincrown.banquet.RotBanquet;
import com.sincrown.network.SlothFieldPayload;
import net.minecraft.world.entity.player.Player;
import com.sincrown.garden.Asmodeus;
import com.sincrown.slumber.Belphegor;
import com.sincrown.slumber.DreamLink;
import com.sincrown.banquet.BanquetLink;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.google.common.collect.MapMaker;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import static net.minecraft.client.renderer.RenderStateShard.*;
import static com.sincrown.banquet.StarEaterBeelzebub.Action.*;
import com.sincrown.banquet.StarEaterBeelzebub;
import com.sincrown.envy.EnvyMirror;
import com.sincrown.envy.FacelessMimic;
import com.sincrown.fissure.BloodFurnaceBehemoth;
import com.sincrown.fissure.BloodLink;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import com.sincrown.treasury.GildedSovereign;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** A single server action drives all strands; no per-pixel network traffic. */
final class SanctumFx {
    private record Field(int radius, long until) {}
    private static final Map<Integer, Field> fields = new java.util.HashMap<>();
    private static final int ICE = 0xFF8EE0FF, DREAM = 0xF0C8A0FF;

    static void clearFields() { fields.clear(); }
    static void field(SlothFieldPayload data) {
        if (data.radius() == 0) fields.remove(data.entity());
        else fields.put(data.entity(), new Field(data.radius(), CombatFx.clock + data.remaining()));
    }
    private static int radius(Player p) {
        if (p == Minecraft.getInstance().player) return SlothHud.radius();
        var f = fields.get(p.getId());
        return f == null || f.until <= CombatFx.clock ? 0 : f.radius;
    }
    private static final DustParticleOptions MINT = dust(0xB8FFF0, .85f), JADE = dust(0x2AD69F, 1.05f),
            PURPLE = dust(0x9357CE, 1.45f);
    private static final DustParticleOptions GOLD = dust(0xEDBF38, 1.12f), RUBY = dust(0xFF443A, 1.3f),
            SPARK = dust(0xFFF6B0, .9f);

    private static DustParticleOptions dust(int rgb, float scale) {
        return new DustParticleOptions(Vec3.fromRGB24(rgb).toVector3f(), scale);
    }

    private static void mote(ClientLevel l, DustParticleOptions color, Vec3 origin, double a, double r, double y) {
        var at = origin.add(Math.cos(a)*r, y, Math.sin(a)*r);
        l.addParticle(color, at.x, at.y, at.z, 0, .004, 0);
    }

    static void tick(EntityTickEvent.Post event) {
        var e = event.getEntity();
        if (!(e.level() instanceof ClientLevel l) || !e.isAlive()) return;
        int t = e.tickCount;
        Vec3 pos = e.position();
        if (e instanceof Player player) {
            if (player == Minecraft.getInstance().player) fields.values().removeIf(f -> f.until <= CombatFx.clock);
            int r = radius(player);
            if (r > 0) for (int i = 0; i < 3; i++) {
                double a = (t*3+i)*2.39996, d = r * (.65 + .35*l.random.nextDouble());
                l.addParticle(ParticleTypes.END_ROD, pos.x + d*Math.cos(a), pos.y + 1 + l.random.nextDouble()*2,
                        pos.z + d*Math.sin(a), 0, -.035, 0);
            }
        }
        if (e instanceof StarEaterBeelzebub boss) banquet(l, boss, t);
        if (e instanceof Asmodeus boss) GardenBossFx.tick(l, boss);
        if (e instanceof com.sincrown.firmament.Lucifer boss) LuciferFx.tick(l, boss);
        if (e instanceof Belphegor boss) sleepers.put(boss, true);
        if (e instanceof DreamLink link && !link.core()) proxies.put(link, true);
        if (e instanceof BanquetLink link && l.getEntity(link.ownerId()) instanceof StarEaterBeelzebub boss) {
            var top = link.getBoundingBox().getCenter();
            for (int i=0; i<14; i++) {
                double y = (i + (t%4)*.25)*.39;
                mote(l, i%3 == 0 ? SPARK : GOLD, top, i*1.8+t*.28, .15, y);
            }
            for (int i=0; i<5; i++) {
                var at = top.lerp(boss.maw(), (i+t%12/12.)/5);
                l.addParticle(GOLD, at.x, at.y, at.z, 0, .003, 0);
            }
        }
        if (e instanceof BloodFurnaceBehemoth boss) furnace(l, boss, t);
        if (e instanceof BloodLink link && l.getEntity(link.ownerId()) instanceof BloodFurnaceBehemoth boss) {
            var top = pos.add(0, link.getBbHeight()*.75, 0);
            for (int i=0; i<24; i++) {
                double f = i/24.;
                var p = top.lerp(boss.heart(), f).add(0, Math.sin(Math.PI*f)*(.6+.2*Math.sin(11*f-t*.35)), 0);
                l.addParticle((i-t/2)%12 == 0 ? SPARK : RUBY, p.x, p.y, p.z, 0, 0, 0);
            }
        }
        if (e instanceof GildedSovereign mammon) treasury(l, mammon, t);
        if (e instanceof EnvyMirror mirror && mirror.isTrueMirror()) {
            for (int i = 0; i < 3; i++) {
                double a = i*2.094 + t*.18;
                mote(l, i == 1 ? MINT : JADE, pos, a, .84+.16*Math.sin(.26*t), 1.35+1.1*Math.sin(a*.98));
            }
            if (t % 4 == 0) l.addParticle(ParticleTypes.GLOW, e.getX(), e.getY(1), e.getZ(), 0, .04, 0);
        }
        if (!(e instanceof FacelessMimic boss)) return;
        if (boss.phase() == 3 || boss.action() == FacelessMimic.Action.ENTRY) {
            for (int i=0; i<4; i++) {
                double a = i*Math.PI/2 + t*.16;
                mote(l, i%2==0 ? PURPLE : JADE, pos, a, 1.82+.26*Math.sin(3*a), 1.65+1.35*Math.sin(a+t*.05));
            }
        }
        if (boss.action() == FacelessMimic.Action.RITUAL || boss.action() == FacelessMimic.Action.ENTRY) {
            for (int i=0; i<7; i++)
                mote(l, i%2==0 ? MINT : JADE, pos, t*.11+i*.9, 1 + .5*Math.cos(t*.16), ((t+i*4)%30)/6.);
        }
        if (boss.action() == FacelessMimic.Action.CHARGE) {
            for (int i=0; i<24; i++) {
                double h = i*.45;
                mote(l, i%3 == 0 ? MINT : PURPLE, pos, h+t*.33, .23+.11*Math.sin(h*4), 3.7+h);
                if (i%2==0) mote(l, JADE, pos, i*Math.PI/12+t*.048, 3.4, .12);
            }
        }
    }

    private static final int RED = 0xFFFF303B, YELLOW = 0xFFFFD346, GREEN = 0xFF2AFFAD;
    private static final RenderType WARNING = RenderType.create("sincrown_warning", DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.LINES, 16384, false, false, RenderType.CompositeState.builder()
                    .setShaderState(RENDERTYPE_LINES_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL)
                    .setLineState(new LineStateShard(java.util.OptionalDouble.of(4))).createCompositeState(false));
    private static final class WarningState {
        final List<Vec3> cover = new ArrayList<>();
        final List<Integer> links = new ArrayList<>(3);
        int nextScan;
        boolean impactShown;
    }
    // Entity.equals compares network IDs. Re-tracking creates a new object with the same ID;
    // weakKeys uses identity so a discarded client entity cannot mask its replacement.
    private static final Map<Belphegor, Boolean> sleepers = new MapMaker().weakKeys().makeMap();
    private static final Map<DreamLink, Boolean> proxies = new MapMaker().weakKeys().makeMap();
    private static final Map<StarEaterBeelzebub, WarningState> warnings = new MapMaker().weakKeys().makeMap();

    static boolean inBelfryFight(Minecraft mc) {
        for (var boss : sleepers.keySet())
            if (boss.level() == mc.level && boss.isAlive() && !boss.paused() && mc.player != null
                    && boss.distanceToSqr(mc.player) <= 49 * 49) return true;
        return false;
    }

    // Render continuous lines even on Minimal particles. All coordinates stay double until camera subtraction.
    record Lines(VertexConsumer vertices, PoseStack.Pose pose, Vec3 camera) {
        void segment(Vec3 a, Vec3 b, int color) {
            Vec3 delta = b.subtract(a).normalize();
            if (delta.lengthSqr() == 0) return;
            vertex(a, delta, color);
            vertex(b, delta, color);
        }
        private void vertex(Vec3 point, Vec3 direction, int color) {
            var v = point.subtract(camera);
            vertices.addVertex(pose.pose(), (float)v.x, (float)v.y, (float)v.z).setColor(color)
                    .setNormal(pose, (float)direction.x, (float)direction.y, (float)direction.z);
        }
        void arc(Vec3 center, Vec3 axis, double half, double radius, int color) {
            if (radius <= .01) return;
            int count = (int)Math.ceil(half*18);
            Vec3 last = center.add(axis.yRot((float)-half).scale(radius));
            for (int i=1; i<=count; i++) {
                var next = center.add(axis.yRot((float)(half*(2.*i/count-1))).scale(radius));
                segment(last, next, color);
                last = next;
            }
        }
        void rectangle(Vec3 center, double x, double z, int color) {
            var a = center.add(-x,0,-z);
            var b = center.add(x,0,-z);
            var c = center.add(x,0,z);
            var d = center.add(-x,0,z);
            segment(a,b,color);
            segment(b,c,color);
            segment(c,d,color);
            segment(d,a,color);
        }
        void circle(Vec3 center, double radius, int color) {
            arc(center, new Vec3(1,0,0), Math.PI, radius, color);
        }
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (warnings.isEmpty() && sleepers.isEmpty() && proxies.isEmpty() && fields.isEmpty() && GardenBossFx.empty() && LuciferFx.empty()
                && SlothHud.radius() == 0 && SlothKeys.preview == null) return;
        var mc = Minecraft.getInstance();
        var camera = event.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        var lines = new Lines(buffers.getBuffer(WARNING), event.getPoseStack().last(), camera);
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double time = CombatFx.clock + partial;
        for (var player : mc.level.players()) {
            int r = radius(player);
            if (r > 0 && player.isAlive() && player.distanceToSqr(camera) < 72*72)
                clockFace(lines, player.getPosition(partial).add(0, .1, 0), r, time);
        }
        var aim = SlothKeys.preview;
        if (aim != null) {
            var at = aim.point().add(0, .06, 0);
            if (aim.valid()) {
                clockFace(lines, at, 1, time);
                lines.segment(at, at.add(0, 2.6, 0), ICE);
                for (int i = 0; i < 4; i++) {
                    var foot = at.add(new Vec3(.22, 0, 0).yRot((float)(time*.08+i*Math.PI/2)));
                    lines.segment(foot, foot.add(0, 1.6, 0), 0x86C8A0FF);
                }
            } else {
                lines.circle(at, .86, 0xFFB12948);
                for (int sign : new int[]{-1,1}) lines.segment(at.add(-.45,0,.45*sign), at.add(.45,0,-.45*sign), 0xFFEA4454);
            }
        }
        GardenBossFx.render(lines, mc, partial);
        LuciferFx.render(lines, mc, partial);
        warnings.forEach((boss, state) -> {
            if (boss.level() == mc.level && boss.isAlive() && boss.distanceToSqr(camera) < 72*72)
                warning(lines, boss, state, partial);
        });
        for (var boss : sleepers.keySet()) if (boss.level()==mc.level && boss.isAlive() && boss.distanceToSqr(camera)<72*72)
            slumber(lines, boss, partial);
        for (var link : proxies.keySet()) if (link.level()==mc.level && link.isAlive() && link.distanceToSqr(camera)<72*72)
            lines.circle(link.position().add(0,-.32,0), Belphegor.FIELD_RADIUS, 0xFF9B7EDE);
        buffers.endBatch(WARNING);
    }

    private static void clockFace(Lines lines, Vec3 at, double r, double time) {
        lines.circle(at, r, ICE);
        lines.circle(at, r*.86, DREAM);
        int ticks = r > 1 ? 60 : 12;
        for (int i = 0; i < ticks; i++) {
            var ray = new Vec3(r, 0, 0).yRot((float)(2*Math.PI*i/ticks));
            boolean hour = i % (ticks/12) == 0;
            lines.segment(at.add(ray.scale(hour ? .78 : .94)), at.add(ray), hour ? 0xFFF0FAFF : DREAM);
        }
        lines.segment(at, at.add(new Vec3(0, 0, -.75*r).yRot((float)(-time*Math.PI/120))), ICE);
        lines.segment(at, at.add(new Vec3(0, 0, -.46*r).yRot((float)(-time*Math.PI/480))), DREAM);
    }

    private static void slumber(Lines lines, Belphegor boss, float partial) {
        if (boss.paused()) return;
        var center = boss.position().add(0,-.88,0);
        var point = boss.warningPoint().add(0,.12,0);
        double left = boss.remaining()-partial;
        switch (boss.action()) {
            case PRESS, SMASH -> {
                double charge = (60-left)/Belphegor.PALM_IMPACT;
                if (charge>1 || charge<0) return;
                if (boss.action()==Belphegor.Action.PRESS) {
                    lines.circle(point, Belphegor.PRESS_RADIUS, RED);
                    lines.circle(point, Belphegor.PRESS_RADIUS*charge, YELLOW);
                } else {
                    double x = boss.halfX(), z = boss.halfZ();
                    lines.rectangle(point, x, z, RED);
                    lines.rectangle(point, x*charge, z*charge, YELLOW);
                    for (int i=-2; i<=2; i++)
                        lines.segment(point.add(-x,0,z*i/3), point.add(x,0,z*i/3), 0x88FF303B);
                }
            }
            case EXHAUSTED, ROLL -> {
                if (boss.phase()!=3) return;
                double until = boss.action()==Belphegor.Action.EXHAUSTED ? left+Belphegor.ROLL_IMPACT
                        : left-(40-Belphegor.ROLL_IMPACT);
                if (until<0) return;
                lines.circle(center, Belphegor.ROLL_RADIUS, YELLOW);
                lines.circle(center, Belphegor.ROLL_RADIUS*until/(50+Belphegor.ROLL_IMPACT), RED);
            }
            default -> { }
        }
    }

    private static void warning(Lines lines, StarEaterBeelzebub b, WarningState state, float partial) {
        var origin = b.getPosition(partial).add(0,.1,0);
        var vector = b.warningVector();
        double left = b.ticksLeft() - partial;
        switch (b.action()) {
            case BITE_SWEEP, ACID_SLAM -> {
                double charge = 1 - (left - b.recoveryTicks()) / b.impactTicks();
                if (b.ticksLeft() < b.recoveryTicks()) return;
                charge = Math.clamp(charge, 0, 1);
                if (b.action() == BITE_SWEEP) {
                    double half = Math.acos(StarEaterBeelzebub.SWEEP_COS), r = StarEaterBeelzebub.BITE_RADIUS;
                    lines.segment(origin, origin.add(vector.yRot((float)half).scale(r)), RED);
                    lines.segment(origin, origin.add(vector.yRot((float)-half).scale(r)), RED);
                    lines.arc(origin, vector, half, r, RED);
                    lines.arc(origin, vector, half, r*charge, YELLOW);
                    lines.arc(origin, vector, half, r*charge-.14, RED);
                } else {
                    var point = vector.add(0,.1,0);
                    lines.circle(point, StarEaterBeelzebub.SLAM_RADIUS, RED);
                    lines.circle(point, StarEaterBeelzebub.SLAM_RADIUS*charge, YELLOW);
                }
            }
            case STAR_LUNGE -> {
                var end = vector.add(0,.1,0);
                var side = end.subtract(origin).multiply(1,0,1).normalize().yRot(1.5708f).scale(.85);
                lines.segment(origin.add(side), end.add(side), RED);
                lines.segment(origin.subtract(side), end.subtract(side), RED);
                lines.segment(origin, end, YELLOW);
                lines.circle(end, StarEaterBeelzebub.LUNGE_RADIUS, RED);
            }
            case VACUUM_FEAST, GASTRIC_BOIL -> {
                for (var at : state.cover) {
                    lines.circle(at, .9, GREEN);
                    lines.circle(at.add(0,1.3,0), .9, GREEN);
                }
                for (int id : state.links) {
                    if (!(b.level().getEntity(id) instanceof BanquetLink link) || !link.isAlive()) continue;
                    var base = link.getPosition(partial);
                    lines.circle(base, .8, YELLOW);
                    lines.segment(base, base.add(0,7,0), YELLOW);
                }
            }
            case EXPOSED_MAW -> {
                lines.circle(origin, StarEaterBeelzebub.BITE_RADIUS, RED);
                lines.circle(origin, StarEaterBeelzebub.BITE_RADIUS*left/StarEaterBeelzebub.MAW_TICKS, YELLOW);
            }
            default -> {}
        }
    }

    private static void banquet(ClientLevel l, StarEaterBeelzebub b, int t) {
        var p = Minecraft.getInstance().player;
        if (p == null || p.distanceToSqr(b)>72*72) {
            warnings.remove(b);
            return;
        }
        if (b.phase()==3) for (int i=0; i<6; i++) mote(l, PURPLE, b.position(), t*.1+i*1.05, 1.35, 3.6);
        switch (b.action()) {
            case BITE_SWEEP, ACID_SLAM -> {
                var state = warnings.computeIfAbsent(b, ignored -> new WarningState());
                // A clock correction can step past the exact hit tick. Emit at most one burst.
                if (b.ticksLeft() > b.recoveryTicks() || state.impactShown) return;
                state.impactShown = true;
                if (b.ticksLeft() < b.recoveryTicks()-2) return;
                boolean sweep = b.action() == BITE_SWEEP;
                var vector = b.warningVector();
                for (int i=0; i<48; i++) {
                    double angle = (2.*i/47-1)*(sweep ? Math.acos(StarEaterBeelzebub.SWEEP_COS) : Math.PI);
                    var dir = (sweep ? vector : new Vec3(1,0,0)).yRot((float)angle);
                    var at = sweep ? b.position().add(dir.scale(4.9)).add(0,1.1+angle*.65,0)
                            : vector.add(dir.scale(StarEaterBeelzebub.SLAM_RADIUS)).add(0,.16,0);
                    l.addParticle(sweep ? ParticleTypes.CRIT : ParticleTypes.FLAME, at.x,at.y,at.z,dir.x*.14,.08,dir.z*.14);
                    mote(l, sweep ? SPARK : RUBY, at, angle, 0, .08);
                }
            }
            case VACUUM_FEAST, GASTRIC_BOIL -> {
                var state = warnings.computeIfAbsent(b, ignored -> new WarningState());
                state.links.clear();
                for (var link : l.getEntitiesOfClass(BanquetLink.class, b.getBoundingBox().inflate(18),
                        e -> e.isAlive() && e.ownerId() == b.getId())) state.links.add(link.getId());
                var cover = state.cover;
                boolean boil = b.action() == GASTRIC_BOIL;
                for (int i=0; i<36; i++) {
                    double f = ((t+i%12*2)%24)/24.;
                    double a = i/12*2*Math.PI/3 + f*5 + t*.09;
                    double r = boil ? 1.7+.45*Math.sin(9*f) : 8-7*f;
                    mote(l, i%4==0 ? GOLD : RUBY, b.position(), a, r, boil ? .3+9*f : .15+2*f);
                }
                if (t >= state.nextScan) {
                    state.nextScan = t + 10;
                    cover.clear();
                    // Sample only the eye-height slice, not the entire volume of the arena.
                    var eye = BlockPos.containing(p.getEyePosition());
                    for (var pos : BlockPos.betweenClosed(eye.offset(-14,0,-14), eye.offset(14,0,14))) {
                        if (l.getBlockState(pos).is(RotBanquet.PILLAR)) cover.add(pos.getBottomCenter().add(0,-.75,0));
                        if (cover.size() == 24) break;
                    }
                }
                for (var at : cover) mote(l, JADE, at, t*.26, .85, (t%16)*.1);
                if (t%4==0 && p.distanceToSqr(b)<=48*48 && !p.isSpectator() && !p.isCreative())
                    p.displayClientMessage(Component.translatable(b.sheltered(p) ? "banquet.sincrown.sheltered"
                            : "banquet.sincrown.uncovered", Math.ceil(b.ticksLeft()/2.)/10), true);
            }
            case EXPOSED_MAW -> {
                warnings.computeIfAbsent(b, ignored -> new WarningState());
                for (int i=0; i<10; i++) mote(l, i%2==0 ? SPARK : GOLD, b.maw(), t*.2+i*.63, .7, .45*Math.sin(i+t*.2));
            }
            case STAR_LUNGE -> warnings.computeIfAbsent(b, ignored -> new WarningState());
            default -> warnings.remove(b);
        }
    }

    private static void furnace(ClientLevel l, BloodFurnaceBehemoth b, int t) {
        var a = b.action();
        boolean drain = a == BloodFurnaceBehemoth.Action.UMBILICAL_DRAIN;
        boolean open = a == BloodFurnaceBehemoth.Action.EXPOSED;
        if (b.phase()==3) for (int i=0; i<4; i++) mote(l, SPARK, b.position(), t*.2+i*1.57, .48, 3.3+i*.16);
        if (a == BloodFurnaceBehemoth.Action.BITE || a == BloodFurnaceBehemoth.Action.BLOOD_ERUPTION) {
            double radius = a == BloodFurnaceBehemoth.Action.BITE ? b.BITE_RADIUS*(1-b.ticksLeft()/12.) :
                    18*(1-b.ticksLeft()/(b.phase()==3 ? 15. : 20.));
            for (int i=0; i<64; i++) mote(l, i%3==0 ? SPARK : RUBY, b.position(), i*Math.PI/32, radius, .42);
        }
        if (!drain && !open) return;
        double left = Math.clamp(b.ticksLeft()/(drain ? (double)b.drainTicks() : 50), 0, 1);
        for (int i=0; i<20; i++) mote(l, i%3==0 ? SPARK : RUBY, b.heart(), i*.7+t*.4, .18+.12*left, i*.25);
        if (open) for (int i=0; i<48; i++) {
            double angle = (i+t%3/3.)*Math.PI/24;
            mote(l, SPARK, b.position(), angle, BloodFurnaceBehemoth.BITE_RADIUS, .12);
            mote(l, RUBY, b.position(), -angle, BloodFurnaceBehemoth.BITE_RADIUS*left, .26);
        }
        var p = Minecraft.getInstance().player;
        if (drain && p != null && t%4==0 && p.distanceToSqr(b)<=48*48)
            p.displayClientMessage(Component.translatable(b.sheltered(p) ? "fissure.sincrown.sheltered"
                    : "fissure.sincrown.uncovered", Math.ceil(b.ticksLeft()/2.)/10), true);
    }

    private static void treasury(ClientLevel l, GildedSovereign b, int t) {
        var front = Vec3.directionFromRotation(0,b.yBodyRot);
        if (b.action()==GildedSovereign.Action.SEIZE_GUARD) {
            var lock = b.position().subtract(front.scale(.58)).add(0,2.08,0);
            var side = front.yRot(1.5708f);
            for (int i=0;i<9;i++) {
                double a = t*.38+i*Math.PI*2/9, r = .34+.08*Math.sin(t*.47);
                var p = lock.add(side.scale(r*Math.cos(a))).add(0,r*Math.sin(a),0);
                l.addParticle((i+t)%3==0 ? (b.cracked()? SPARK:GOLD) : RUBY,p.x,p.y,p.z,0,0,0);
            }
        }
        boolean heart = b.action()==GildedSovereign.Action.HEART_OPEN;
        if (!heart && b.action()!=GildedSovereign.Action.BAIT) return;
        double f = b.heartProgress();
        boolean flash = heart && Math.sin((3*f+7*f*f)*Math.PI*2)>0;
        if (heart) {
            var core = b.position().add(front.scale(.62)).add(0,2.04,0);
            for (int i=0;i<12;i++) mote(l,flash? SPARK:GOLD,core,i*.79+t*.5,.14+.07*Math.sin(t*.58),i*.16);
        }
        // The outer line always marks the actual hit radius, even as the inner wave contracts.
        for (int i=0;i<36;i++) {
            double a = (i+(t%3)/3.)*Math.PI/18;
            mote(l,flash && i%2==0 ? GOLD:RUBY,b.position(),a,heart?6:4.5,.08);
            if (heart && i%2==0) mote(l,GOLD,b.position(),-a,6*(1-f),.15);
        }
    }
}
