package com.sincrown.client;

import com.sincrown.data.SinData;
import com.sincrown.network.PrideHudPayload;
import com.sincrown.sin.SinType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import static com.sincrown.client.GothicGui.*;

final class PrideHud {
    static PrideHudPayload hud;
    static boolean active(long now) { return hud != null && hud.throne() > now; }
    static void draw(GuiGraphics g, Minecraft mc, SinData data, long now) {
        var path = data.paths().get(SinType.PRIDE);
        centered(g,mc.font,Component.translatable("hud.sincrown.karma",path.karma(),data.rank(SinType.PRIDE)),66,7,94,GOLD);
        if (hud == null || !data.hasSkill(SinType.PRIDE,"pride_awakening")) return;
        GothicGui.draw(g,"pride_plate",6,66,120,42);
        centered(g,mc.font,Component.translatable("pride.sincrown.power",LiveHud.num(100*hud.cap()),
                LiveHud.num(100*hud.percent())),66,72,103,GOLD);
        centered(g,mc.font,Component.translatable("pride.sincrown.charge",LiveHud.num(Math.max(0,hud.contempt()-now)/20f),
                LiveHud.num(hud.overflow())),66,83,103,PALE);
        var status = !active(now) && hud.armor() > 0
                ? Component.translatable("pride.sincrown.armor",hud.armor(),LiveHud.num(hud.shield()))
                : Component.translatable("pride.sincrown.throne",Math.max(0,hud.throne()-now+19)/20,LiveHud.num(hud.shield()));
        centered(g,mc.font,status,66,94,103,0xDCA9FF);
    }
}
