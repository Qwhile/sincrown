package com.sincrown.client.vfx;

import static com.sincrown.client.vfx.CrownMaterials.GLOW;
import com.mojang.blaze3d.vertex.*;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.network.SkillFeedbackS2CPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.world.phys.AABB;

/** One bounded world pass shared by local and replicated casts. No entity references survive a frame. */
public final class SinCrownVfxEngine {
    private record Instance(VfxTimeline.Cue cue, Vec3 anchor, Quaternionf rotation, double length,
                            int tint, long start, boolean local, AABB bounds) {
        boolean ultimate() { return cue.emblem()!=VfxTimeline.Emblem.NONE; }
        int priority() { return (local?2:0)+(ultimate()?1:0); }
    }
    private static final List<Instance> live = new ArrayList<>();
    private SinCrownVfxEngine() {}
    public static void clear() { live.clear(); CrownMaterials.clear(); WeaponTrails.clear(); }
    public static void tick(long now) { WeaponTrails.tick(now); live.removeIf(f -> now-f.start >= f.cue.ticks()); }

    public static void play(SkillFeedbackS2CPayload msg, long now, boolean local) {
        int quality = SinCrownConfig.VFX_QUALITY.get();
        if (quality==0) return;
        var cue = VfxTimeline.cue(msg.effect());
        Vec3 anchor = msg.origin();
        double length = 0;
        var rotation = new Quaternionf().rotationY((float)-Math.toRadians(msg.yaw()));
        switch (cue.shape()) {
            case BEAM, RETURN -> {
                anchor = anchor.add(0,1.14,0);
                var delta = msg.end().subtract(anchor);
                length = delta.length();
                if (length<.05 || length>128) return;
                rotation.rotationTo(0,0,1,(float)(delta.x/length),(float)(delta.y/length),(float)(delta.z/length));
            }
            case IMPACT -> anchor = msg.end();
            default -> { }
        }
        var bounds=new AABB(anchor,length>0?msg.end():anchor).inflate(cue.emblem()!=VfxTimeline.Emblem.NONE?9:Math.max(3,cue.radius()+2));
        var next=new Instance(cue,anchor,rotation,length,msg.tint(),now,local,bounds);
        int limit = 8+quality*8;
        while (live.size()>=limit) {
            int victim=0;
            for(int i=1;i<live.size();i++) if(live.get(i).priority()<live.get(victim).priority()) victim=i;
            if(live.get(victim).priority()>next.priority()) return;
            live.remove(victim);
        }
        live.add(next);
    }

    public static void render(RenderLevelStageEvent event, long now) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        int quality=SinCrownConfig.VFX_QUALITY.get();
        if (quality==0) return;
        var camera=event.getCamera().getPosition();
        var pose=event.getPoseStack();
        double time=now+event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var buffers=Minecraft.getInstance().renderBuffers().bufferSource();
        CrownMaterials.time(time);
        if(live.isEmpty()) return;
        var visible=new ArrayList<Instance>(live.size());
        int nearby=0;
        for(var fx:live) {
            if(!event.getFrustum().isVisible(fx.bounds)) continue;
            if(fx.anchor.distanceToSqr(camera)>=Math.pow(40+fx.length,2)) continue;
            visible.add(fx);
            if(fx.ultimate() && fx.anchor.distanceToSqr(camera)<144) nearby++;
        }
        if(visible.isEmpty()) return;
        double exposure=1/Math.sqrt(Math.max(1,nearby));
        if(quality>=3 && SinCrownConfig.VFX_LENS.get()) {
            VertexConsumer lens=null;
            for(var fx:visible) {
                double age=time-fx.start;
                boolean ultimate=fx.ultimate();
                if(!ultimate && fx.cue.shape()!=VfxTimeline.Shape.WAVE) continue;
                double u=ultimate?(age-6.4)/12:age/8;
                if(u<=0 || u>=1) continue;
                var offset=fx.anchor.add(0,1,0).subtract(camera);
                if(offset.lengthSqr()>24*24) continue;
                if(lens==null) {
                    if(!CrownMaterials.snapshot()) break;
                    lens=buffers.getBuffer(CrownMaterials.LENS);
                }
                boolean inside=offset.lengthSqr()<2.25;
                pose.pushPose();
                pose.translate(inside?0:offset.x,inside?0:offset.y,inside?0:offset.z);
                pose.mulPose(event.getCamera().rotation());
                if(inside) pose.translate(0,0,-1.5);
                float radius=(float)((inside?1.9:fx.cue.radius())*(.16+.84*u*(2-u)));
                CrownMaterials.ring(lens,pose.last().pose(),radius,fx.tint,
                        (ultimate?.88:.53)*Math.sin(Math.PI*u)*(fx.local?1:.62)*exposure);
                pose.popPose();
            }
            if(lens!=null) buffers.endBatch(CrownMaterials.LENS);
        }
        VertexConsumer out=buffers.getBuffer(GLOW);
        for (var fx:visible) {
            var pos=fx.anchor.subtract(camera);
            double distance=Math.max(0,pos.length()-fx.length);
            if (distance>=40) continue;
            int detail=distance>24?1:distance>12?Math.min(2,quality):quality;
            double opacity=(fx.local?.92:.58)*Math.min(1,(40-distance)/8)*(fx.ultimate()?Math.sqrt(exposure):1);
            pose.pushPose();
            pose.translate(pos.x,pos.y,pos.z);
            pose.mulPose(fx.rotation);
            Matrix4f matrix=pose.last().pose();
            VfxTimeline.draw((a,b,c,d,inner,outer)->{
                vertex(out,matrix,a,inner); vertex(out,matrix,b,inner);
                vertex(out,matrix,c,outer); vertex(out,matrix,d,outer);
            },fx.cue,time-fx.start,fx.tint,detail,fx.length,opacity);
            pose.popPose();
        }
        buffers.endBatch(GLOW);
        double intensity=SinCrownConfig.VFX_AURA.get();
        if(quality<2 || intensity<=0 || !CrownMaterials.hasAura()) return;
        var halo=buffers.getBuffer(CrownMaterials.AURA);
        var point=new Vector3f();
        for(var fx:visible) {
            double distance=Math.max(0,fx.anchor.distanceTo(camera)-fx.length);
            if(distance>=24) continue;
            double gain=intensity*(fx.local?1:.66)*exposure*Math.min(1,(24-distance)/6);
            var origin=fx.anchor.subtract(camera);
            AuraTimeline.draw((p,w,h,rgb,alpha)->{
                point.set((float)p.x(),(float)p.y(),(float)p.z()).rotate(fx.rotation);
                point.add((float)origin.x,(float)origin.y,(float)origin.z);
                double attenuation=Math.clamp((point.length()-.75)/Math.max(w,h),0,1);
                if(alpha*attenuation<.01) return;
                pose.pushPose();
                pose.translate(point.x,point.y,point.z);
                pose.mulPose(event.getCamera().rotation());
                pose.scale((float)w,(float)h,1);
                CrownMaterials.ring(halo,pose.last().pose(),1,rgb,alpha*attenuation);
                pose.popPose();
            },fx.cue,time-fx.start,fx.tint,distance>12?2:quality,fx.length,gain);
        }
        buffers.endBatch(CrownMaterials.AURA);
    }
    private static void vertex(VertexConsumer out, Matrix4f matrix, VfxTimeline.Point p, int argb) {
        out.addVertex(matrix,(float)p.x(),(float)p.y(),(float)p.z()).setColor(argb);
    }
}
