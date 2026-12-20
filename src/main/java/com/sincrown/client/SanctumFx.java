package com.sincrown.client;

import com.sincrown.envy.EnvyMirror;
import com.sincrown.envy.FacelessMimic;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** A single server action drives all strands; no per-pixel network traffic. */
final class SanctumFx {
    private static final DustParticleOptions MINT = dust(0xB8FFF0, .85f), JADE = dust(0x2AD69F, 1.05f),
            PURPLE = dust(0x9357CE, 1.45f);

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
}
