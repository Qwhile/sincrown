package com.sincrown.client;

import com.sincrown.banquet.BanquetLink;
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
        if (e instanceof StarEaterBeelzebub boss) banquet(l, boss, t);
        if (e instanceof BanquetLink link && l.getEntity(link.ownerId()) instanceof StarEaterBeelzebub boss) {
            var top = link.getBoundingBox().getCenter();
            var mouth = boss.maw();
            for (int i=0; i<24; i++) {
                double f = i/24.;
                var at = top.lerp(mouth, f).add(0, .35*Math.sin(Math.PI*f)*Math.cos(f*8-t*.24), 0);
                l.addParticle((i-t/2)%8==0 ? SPARK : GOLD, at.x, at.y, at.z, 0, .003, 0);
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

    private static final DustParticleOptions AMBER = dust(0xFF721A, 1.45f);

    private static void banquet(ClientLevel l, StarEaterBeelzebub b, int t) {
        if (b.phase()==3) for (int i=0; i<6; i++) mote(l, PURPLE, b.position(), t*.1+i*1.05, 1.35, 3.6);
        switch (b.action()) {
            case VACUUM_FEAST, GASTRIC_BOIL -> {
                var p = Minecraft.getInstance().player;
                if (p != null && t%4==0 && p.distanceToSqr(b)<=48*48 && !p.isSpectator() && !p.isCreative())
                    p.displayClientMessage(Component.translatable(b.sheltered(p) ? "banquet.sincrown.sheltered"
                            : "banquet.sincrown.uncovered", Math.ceil(b.ticksLeft()/2.)/10), true);
            }
            case EXPOSED_MAW -> {
                double radius = StarEaterBeelzebub.BITE_RADIUS;
                double fraction = Math.clamp(b.ticksLeft()/(double)StarEaterBeelzebub.MAW_TICKS, 0, 1);
                for (int i=0; i<48; i++) {
                    double a = (i+t%3/3.)*Math.PI/24;
                    mote(l, i%3==0 ? SPARK : GOLD, b.position(), a, radius, .12);
                    mote(l, AMBER, b.position(), -a, radius*fraction, .27);
                }
            }
            default -> {}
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
