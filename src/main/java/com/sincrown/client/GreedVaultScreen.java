package com.sincrown.client;

import com.sincrown.greed.GreedStat;
import com.sincrown.greed.GreedVault;
import com.sincrown.greed.GreedVaultMenu;
import com.sincrown.sin.SinType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import static com.sincrown.client.GothicGui.*;

public final class GreedVaultScreen extends AbstractContainerScreen<GreedVaultMenu> {
    private final Button[] buttons = new Button[13];

    public GreedVaultScreen(GreedVaultMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 320;
        imageHeight = 228;
    }

    private static Component text(String name, Object... args) { return Component.translatable("vault.sincrown."+name, args); }

    private void button(int id, int x, int y, int w, Component label) {
        buttons[id] = addRenderableWidget(new Button(leftPos+x, topPos+y, w, 16, label,
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id), labelSupplier -> labelSupplier.get()) {
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                if (!active) g.setColor(.53f, .53f, .53f, 1);
                draw(g, width == 20 ? "greed_step" : "greed_button", getX(), getY(), width, height);
                g.setColor(1,1,1,1);
                centered(g, font, getMessage(), getX()+width/2, getY()+4, width-5,
                        !active ? MUTED : isHoveredOrFocused() ? 0xFFFFFF : 0xFFF6B0);
            }
        });
    }

    @Override protected void init() {
        super.init();
        for (int i = 0; i < 5; i++) {
            button(i*2, 268, 53+i*25, 20, Component.literal("+1"));
            button(i*2+1, 290, 53+i*25, 20, Component.literal("+5"));
        }
        button(10, 184, 180, 126, text("reset"));
        button(11, 184, 199, 67, text("refine"));
        button(12, 253, 199, 57, text("off"));
        buttons[11].setTooltip(Tooltip.create(text("scrap_hint")));
        buttons[12].setTooltip(Tooltip.create(text("scrap_hint")));
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        var hud = SinCrownClient.greed;
        boolean alchemy = SinCrownClient.canOpenVault() && SinCrownClient.player().data().paths().get(SinType.GREED)
                .unlocked().containsKey("scrap_alchemy");
        for (int id = 0; id < 10; id++) {
            int step = id%2 == 0 ? 1 : 5;
            buttons[id].active = hud != null && !hud.plan().isEmpty() && hud.budget()-hud.used() >= step
                    && GreedStat.values()[id/2].cap - hud.plan().get(id/2) >= step;
        }
        buttons[10].active = hud != null && hud.used() > 0;
        buttons[11].active = buttons[12].active = alchemy;
        buttons[12].setMessage(text(hud != null && hud.auto() ? "on" : "off"));
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
        if (hud == null || hud.plan().isEmpty() || mx < leftPos+180 || mx >= leftPos+313) return;
        int y = my-topPos;
        var lines = new java.util.ArrayList<Component>();
        int width = Math.min(228, this.width-32);
        if (y >= 5 && y < 46) {
            for (String key : java.util.List.of("wealth","budget","effective"))
                SkillDetails.wrap(lines, Component.translatable("detail.sincrown.term."+key), net.minecraft.ChatFormatting.AQUA, width);
            lines.add(text("held",hud.seized()));
            lines.add(hud.budget() == (hud.monocle()?36:30) ? text("max") : text("next",GreedVault.threshold(hud.budget()+1)));
        } else if (y>=49 && y<174) {
            int i = (y-49)/25;
            var stat = GreedStat.values()[i];
            int funded = GreedVault.active(hud.plan(),hud.budget(),i);
            long now = minecraft.level.getGameTime();
            var player = SinCrownClient.player();
            var playerData = player != null ? player.data() : null;
            double factor = playerData != null ? hud.multiplier(now, playerData, stat) : hud.multiplier(now);
            double boosted = playerData != null ? hud.boostedPoints(i, now, playerData, stat) : hud.boostedPoints(i, now);
            lines.add(text("unit",gain(stat,1)));
            lines.add(text("applied",funded,hud.plan().get(i),LiveHud.num((float)boosted)));
            String reason = hud.rush()>now ? hud.crown()>now ? "both" : "fever" : hud.crown()>now ? "royal" : "normal";
            lines.add(text("factor",LiveHud.num((float)factor),text("reason_"+reason)));
            lines.add(text("gain",gain(stat,boosted)));
            lines.add(text("potential",stat.cap,gain(stat,stat.cap*factor)));
            if (funded < hud.plan().get(i)) SkillDetails.wrap(lines,text(hud.seized()>0 ? "taxed" : "unfunded"),net.minecraft.ChatFormatting.RED,width);
        }
        var wrapped = new java.util.ArrayList<Component>();
        for (var line : lines) {
            if (font.width(line) <= width) wrapped.add(line);
            else SkillDetails.wrap(wrapped, line, net.minecraft.ChatFormatting.WHITE, width);
        }
        if (!wrapped.isEmpty()) g.renderComponentTooltip(font,wrapped,mx,my);
    }

    private static Component gain(GreedStat stat, double points) {
        var result = text(stat.key()+"_value", (Object[])stat.amounts(points));
        return stat == GreedStat.MIGHT ? result.copy().append(text("affinity", LiveHud.num((float)(points*2)))) : result;
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        draw(g, "greed_vault", leftPos, topPos, imageWidth, imageHeight);
        if (menu.limit() == 27) draw(g, "greed_closed", leftPos+8, topPos+74, 162, 54);
    }

    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {
        centered(g, font, title, 89, 8, 150, GOLD);
        centered(g, font, text(menu.limit() == 54 ? "expanded" : "withdraw"), 89, 133, 160, PALE);
        var hud = SinCrownClient.greed;
        var player = SinCrownClient.player();
        if (hud == null || hud.plan().isEmpty() || player == null) return;
        centered(g, font, text("total", hud.total(), hud.effective()), 247, 8, 126, GOLD);
        int budget = hud.budget();
        var next = budget == (hud.monocle() ? 36 : 30) ? text("max") : text("next", GreedVault.threshold(budget+1));
        centered(g, font, next, 247, 21, 126, PALE);
        boolean limited = hud.used() > budget;
        centered(g, font, text(limited ? "limited" : "points", hud.used(), budget, Math.abs(budget-hud.used())),
                247, 34, 126, limited ? 0xFF8D80 : 0xFFF6B0);
        for (var stat : GreedStat.values()) {
            int i = stat.ordinal(), y = 51 + i*25;
            int active = GreedVault.active(hud.plan(), budget, i);
            centered(g, font, text(stat.key(), active, hud.plan().get(i), stat.cap), 224, y, 81,
                    active < hud.plan().get(i) ? 0xFF8D80 : GOLD);
            var amounts = stat.amounts(active * hud.multiplier(minecraft.level.getGameTime(), player.data(), stat));
            centered(g, font, text(stat.key()+"_value", (Object[])amounts), 224, y+10, 81, PALE);
        }
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (SinCrownClient.VAULT.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }
}
