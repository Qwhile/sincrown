package com.sincrown.client.vfx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sincrown.config.SinCrownConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import java.util.*;

/** Sample the actual hand pose and handheld model transform, in camera space for first person and world space otherwise. */
public final class WeaponTrails {
    private record Key(int id,ItemDisplayContext view,Item weapon) {}
    private record Slice(Vec3 root,Vec3 tip,double at) {}
    private static final Map<Key,Deque<Slice>> paths=new HashMap<>();
    private static final double LIFE=3.4;
    private static long tick;
    static void clear() { paths.clear(); }
    static void tick(long now) {
        tick=now;
        paths.values().removeIf(path -> path.isEmpty() || now-path.getLast().at>LIFE);
    }
    public static void sample(LivingEntity entity,ItemStack stack,ItemDisplayContext view,boolean left,
                              PoseStack pose,MultiBufferSource buffers) {
        if(!(entity instanceof AbstractClientPlayer player) || stack.isEmpty() || !SinCrownConfig.VFX_TRAILS.get()
                || SinCrownConfig.VFX_QUALITY.get()==0 || player.isInvisible()) return;
        var mc=Minecraft.getInstance();
        if(mc.level!=entity.level() || mc.player==null || mc.player.distanceToSqr(player)>24*24) return;
        var id=BuiltInRegistries.ITEM.getKey(stack.getItem());
        if(!id.getNamespace().equals("sincrown")) return;
        int rgb=switch(id.getPath()) {
            case "shardblade_of_envy" -> 0x2ad69f; case "maw_cleaver" -> 0xff762f;
            case "cinder_greataxe" -> 0xff423d; case "gilded_reaper" -> 0xffca42;
            case "thorn_whipblade" -> 0xff579a; case "broken_crown_blade" -> 0xb166ff;
            default -> 0;
        };
        if(rgb==0) return;
        Key key=new Key(player.getId(),view,stack.getItem());
        var path=paths.get(key);
        boolean swing=player.swinging && player.swingingArm!=null && player.getItemInHand(player.swingingArm).is(stack.getItem())
                && left==((player.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT)
                ==(player.swingingArm==net.minecraft.world.InteractionHand.MAIN_HAND));
        if(!swing && path==null) return;
        double now=tick+mc.getTimer().getGameTimeDeltaPartialTick(false);
        Vec3 camera=view.firstPerson()?Vec3.ZERO:mc.gameRenderer.getMainCamera().getPosition();
        if(swing && !mc.isPaused()) {
            if(path==null) { path=new ArrayDeque<>(); paths.put(key,path); }
            pose.pushPose();
            var model=mc.getItemRenderer().getModel(stack,mc.level,player,player.getId()+view.ordinal());
            model.getTransforms().getTransform(view).apply(left,pose);
            var mat=pose.last().pose();
            Vec3 root=camera.add(new Vec3(mat.transformPosition(new Vector3f(-.13f,-.13f,0))));
            Vec3 tip=camera.add(new Vec3(mat.transformPosition(new Vector3f(.43f,.43f,0))));
            pose.popPose();
            if(!path.isEmpty() && (now-path.getLast().at>1.5 || path.getLast().tip.distanceToSqr(tip)>4)) path.clear();
            if(path.isEmpty() || now-path.getLast().at>.09) path.addLast(new Slice(root,tip,now));
        }
        if(path==null) return;
        while(!path.isEmpty() && now-path.getFirst().at>LIFE) path.removeFirst();
        if(path.size()<2) return;
        var out=buffers.getBuffer(CrownMaterials.GLOW);
        Slice prev=null;
        for(var s:path) {
            if(prev!=null) {
                double intensity=(view.firstPerson()?.52:.84)*Math.clamp(1-(now-s.at)/LIFE,0,1);
                Vec3 a=prev.tip.lerp(prev.root,.12), b=s.tip.lerp(s.root,.12);
                face(out,camera,prev.tip,s.tip,b,a,0xffffff,rgb,intensity,.72*intensity);
                face(out,camera,a,b,s.root,prev.root,rgb,rgb,.65*intensity,0);
            }
            prev=s;
        }
    }
    private static void face(VertexConsumer out,Vec3 camera,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int rim,int base,double hot,double tail) {
        int edge=(int)(255*hot)<<24|rim, inner=(int)(255*tail)<<24|base;
        vertex(out,camera,a,edge); vertex(out,camera,b,edge); vertex(out,camera,c,inner); vertex(out,camera,d,inner);
    }
    private static void vertex(VertexConsumer out,Vec3 camera,Vec3 v,int color) {
        out.addVertex((float)(v.x-camera.x),(float)(v.y-camera.y),(float)(v.z-camera.z)).setColor(color);
    }
}
