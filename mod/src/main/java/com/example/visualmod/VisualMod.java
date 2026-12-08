package com.example.visualmod;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;

import java.lang.reflect.Method;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * Визуальный мод: фулбрайт (B), зум (C), HUD (V), смена руки (H), меню (Правый Shift).
 */
public class VisualMod implements ClientModInitializer {
    private static final int ZOOM_FOV = 30;

    private static final int PANEL_BG = 0xB0121218;
    private static final int MENU_BG = 0xF2121218;
    private static final int CARD_BG = 0xFF1A1922;
    private static final int CARD_BORDER = 0xFF282634;
    private static final int ON_TRACK = 0xFF6D28D9;
    private static final int ON_KNOB = 0xFFA855F7;
    private static final int OFF_TRACK = 0xFF2D2B38;
    private static final int OFF_KNOB = 0xFF6B687B;
    private static final int ACCENT_A = 0xFFA855F7;
    private static final int ACCENT_B = 0xFF22D3EE;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFF9CA3AF;

    private static boolean fullbright = false;
    private static boolean hud = true;
    private static boolean zooming = false;
    private static boolean scopeOverlay = true;
    private static int savedFov = 70;

    private static KeyMapping fullbrightKey;
    private static KeyMapping zoomKey;
    private static KeyMapping hudKey;
    private static KeyMapping handsKey;
    private static KeyMapping menuKey;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("visualmod", "main"));

        fullbrightKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.visualmod.fullbright", InputConstants.KEY_B, category));
        zoomKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.visualmod.zoom", InputConstants.KEY_C, category));
        hudKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.visualmod.hud", InputConstants.KEY_V, category));
        handsKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.visualmod.hands", InputConstants.KEY_H, category));
        menuKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.visualmod.menu", InputConstants.KEY_RSHIFT, category));

        ClientTickEvents.END_CLIENT_TICK.register(VisualMod::tick);

        HudElementRegistry.attachElementBefore(
            VanillaHudElements.CHAT,
            Identifier.fromNamespaceAndPath("visualmod", "info"),
            VisualMod::extractHud);
    }

    // ------------------------------------------------------------ действия

    private static void say(String text) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) p.sendSystemMessage(Component.literal(text));
    }

    private static String onOff(boolean v) {
        return v ? "ON" : "OFF";
    }

    private static void toggleFullbright(Minecraft mc) {
        fullbright = !fullbright;
        if (!fullbright && mc.player != null) {
            mc.player.removeEffect(MobEffects.NIGHT_VISION);
        }
        say("Fullbright: " + onOff(fullbright));
    }

    private static void toggleHand(Minecraft mc) {
        HumanoidArm next = mc.options.mainHand().get() == HumanoidArm.RIGHT
            ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        mc.options.mainHand().set(next);
        say("Main hand: " + (next == HumanoidArm.LEFT ? "LEFT" : "RIGHT"));
    }

    /** setScreen в 26.2+ лежит в Minecraft.gui, раньше был в Minecraft: ищем в обоих местах. */
    private static boolean openScreen(Minecraft mc, Screen screen) {
        List<Object> holders = new ArrayList<>();
        try {
            holders.add(Minecraft.class.getField("gui").get(mc));
        } catch (Throwable ignored) {
        }
        holders.add(mc);
        for (Object holder : holders) {
            if (holder == null) continue;
            for (Method m : holder.getClass().getMethods()) {
                if (m.getName().equals("setScreen") && m.getParameterCount() == 1
                    && m.getParameterTypes()[0].isAssignableFrom(screen.getClass())) {
                    try {
                        m.invoke(holder, screen);
                        return true;
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------ тик

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;

        boolean zoomDown = player != null && zoomKey.isDown();
        if (zoomDown && !zooming) {
            savedFov = mc.options.fov().get();
            mc.options.fov().set(ZOOM_FOV);
            zooming = true;
        } else if (!zoomDown && zooming) {
            mc.options.fov().set(savedFov);
            zooming = false;
        }

        if (player == null) return;

        while (menuKey.consumeClick()) {
            if (!openScreen(mc, new MenuScreen())) {
                say("Menu: setScreen not found");
            }
        }
        while (hudKey.consumeClick()) {
            hud = !hud;
            say("HUD: " + onOff(hud));
        }
        while (handsKey.consumeClick()) {
            toggleHand(mc);
        }
        while (fullbrightKey.consumeClick()) {
            toggleFullbright(mc);
        }

        if (fullbright) {
            player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 400, 0, false, false, false));
        }
    }

    // ------------------------------------------------------------ HUD

    private static void extractHud(GuiGraphicsExtractor g, DeltaTracker tickCounter) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return;

        drawScope(g, mc);
        if (!hud) return;

        Font font = mc.font;
        LocalTime now = LocalTime.now();

        drawPill(g, font, 6, 6, true,
            p.getName().getString(), mc.getFps() + " FPS");
        drawPill(g, font, 6, 26, false,
            String.format(Locale.ROOT, "%.0f  %.0f  %.0f", p.getX(), p.getY(), p.getZ()),
            capitalize(p.getDirection().getName()),
            String.format(Locale.ROOT, "%02d:%02d", now.getHour(), now.getMinute()));

        int y = 46;
        if (fullbright) {
            drawPill(g, font, 6, y, false, "Fullbright");
            y += 20;
        }
        if (zooming) {
            drawPill(g, font, 6, y, false, "Zoom");
        }
    }

    /** Таблетка с текстом, разделённым вертикальными чертами. */
    private static void drawPill(GuiGraphicsExtractor g, Font font, int x, int y, boolean icon, String... parts) {
        int h = 16;
        int pad = 8;
        int gap = 6;

        int w = pad * 2;
        if (icon) w += 7 + gap;
        for (int i = 0; i < parts.length; i++) {
            w += font.width(parts[i]);
            if (i < parts.length - 1) w += gap + 1 + gap;
        }

        roundRect(g, x, y, w, h, h / 2, PANEL_BG);

        int cx = x + pad;
        if (icon) {
            int accent = pulse(0);
            for (int row = 0; row < 7; row++) {
                int half = 3 - Math.abs(row - 3);
                g.fill(cx + 3 - half, y + 4 + row, cx + 3 + half + 1, y + 5 + row, accent);
            }
            cx += 7 + gap;
        }
        for (int i = 0; i < parts.length; i++) {
            g.text(font, parts[i], cx, y + 4, WHITE, true);
            cx += font.width(parts[i]);
            if (i < parts.length - 1) {
                cx += gap;
                g.fill(cx, y + 4, cx + 1, y + h - 4, 0x40FFFFFF);
                cx += 1 + gap;
            }
        }
    }

    private static void drawPill(GuiGraphicsExtractor g, Font font, int x, int y, boolean icon, String single) {
        drawPill(g, font, x, y, icon, new String[] {single});
    }

    /** Чёрная рамка с круглым вырезом и перекрестием, пока зажат зум. */
    private static void drawScope(GuiGraphicsExtractor g, Minecraft mc) {
        if (!(scopeOverlay && zooming)) return;

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int cx = sw / 2;
        int cy = sh / 2;
        double radius = Math.min(sw, sh) * 0.46;
        int black = 0xE0000000;

        for (int y = 0; y < sh; y++) {
            double dy = y - cy;
            if (Math.abs(dy) >= radius) {
                g.fill(0, y, sw, y + 1, black);
            } else {
                int dx = (int) Math.sqrt(radius * radius - dy * dy);
                g.fill(0, y, cx - dx, y + 1, black);
                g.fill(cx + dx, y, sw, y + 1, black);
            }
        }

        int r = (int) radius;
        int line = 0x99000000;
        g.fill(cx - r, cy, cx - 6, cy + 1, line);
        g.fill(cx + 6, cy, cx + r, cy + 1, line);
        g.fill(cx, cy - r, cx + 1, cy - 6, line);
        g.fill(cx, cy + 6, cx + 1, cy + r, line);
    }

    // ------------------------------------------------------------ меню

    private static final class MenuScreen extends Screen {
        private final List<Entry> entries = new ArrayList<>();

        private MenuScreen() {
            super(Component.literal("Visuals"));
            Minecraft mc = Minecraft.getInstance();
            entries.add(new Entry("Full Bright", () -> fullbright,
                () -> toggleFullbright(mc)));
            entries.add(new Entry("Custom Hand",
                () -> mc.options.mainHand().get() == HumanoidArm.LEFT,
                () -> toggleHand(mc)));
            entries.add(new Entry("Scope Overlay", () -> scopeOverlay, () -> {
                scopeOverlay = !scopeOverlay;
                say("Scope Overlay: " + onOff(scopeOverlay));
            }));
            entries.add(new Entry("HUD", () -> hud, () -> {
                hud = !hud;
                say("HUD: " + onOff(hud));
            }));
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);

            int panelW = Math.min(width - 24, 420);
            int panelH = 150;
            int px = (width - panelW) / 2;
            int py = (height - panelH) / 2;

            roundRect(g, px, py, panelW, panelH, 8, MENU_BG);
            g.fill(px + 1, py, px + panelW - 1, py + 1, CARD_BORDER);

            g.text(font, "Visuals", px + 16, py + 12, WHITE, false);
            g.fill(px + 16, py + 24, px + 16 + font.width("Visuals"), py + 25, ON_KNOB);

            int gap = 10;
            int cardW = (panelW - 32 - gap) / 2;
            int cardH = 28;

            for (int i = 0; i < entries.size(); i++) {
                Entry e = entries.get(i);
                e.x = px + 16 + (i % 2) * (cardW + gap);
                e.y = py + 36 + (i / 2) * (cardH + gap);
                e.w = cardW;
                e.h = cardH;

                boolean on = e.state.getAsBoolean();
                boolean hovered = mouseX >= e.x && mouseX <= e.x + e.w
                    && mouseY >= e.y && mouseY <= e.y + e.h;

                roundRect(g, e.x, e.y, e.w, e.h, 6, CARD_BG);
                if (hovered || on) {
                    g.fill(e.x + 1, e.y, e.x + e.w - 1, e.y + 1, CARD_BORDER);
                }
                g.text(font, e.title, e.x + 12, e.y + 10, (on || hovered) ? WHITE : GRAY, false);

                int swW = 24;
                int swH = 12;
                int swX = e.x + e.w - 30;
                int swY = e.y + (e.h - swH) / 2;
                roundRect(g, swX, swY, swW, swH, swH / 2, on ? ON_TRACK : OFF_TRACK);
                int knobX = on ? (swX + swW - swH + 1) : (swX + 1);
                roundRect(g, knobX, swY + 1, swH - 2, swH - 2, (swH - 2) / 2, on ? ON_KNOB : OFF_KNOB);
            }

            g.text(font, "ESC - close", px + 16, py + panelH - 16, GRAY, false);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            int mx = (int) event.x();
            int my = (int) event.y();
            if (event.button() == 0) {
                for (Entry e : entries) {
                    if (mx >= e.x && mx <= e.x + e.w && my >= e.y && my <= e.y + e.h) {
                        e.action.run();
                        return true;
                    }
                }
            }
            return super.mouseClicked(event, doubleClick);
        }

        private static final class Entry {
            final String title;
            final BooleanSupplier state;
            final Runnable action;
            int x, y, w, h;

            Entry(String title, BooleanSupplier state, Runnable action) {
                this.title = title;
                this.state = state;
                this.action = action;
            }
        }
    }

    // ------------------------------------------------------------ помощники

    private static void roundRect(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
        for (int dy = 0; dy < h; dy++) {
            int inset = 0;
            if (dy < r) {
                double d = r - dy - 0.5;
                inset = (int) Math.round(r - Math.sqrt(Math.max(0.0, (double) r * r - d * d)));
            } else if (dy >= h - r) {
                double d = dy - (h - r) + 0.5;
                inset = (int) Math.round(r - Math.sqrt(Math.max(0.0, (double) r * r - d * d)));
            }
            g.fill(x + inset, y + dy, x + w - inset, y + dy + 1, color);
        }
    }

    private static int pulse(double phase) {
        double t = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 600.0 + phase);
        int r = (int) (((ACCENT_A >> 16) & 0xFF) + ((((ACCENT_B >> 16) & 0xFF) - ((ACCENT_A >> 16) & 0xFF)) * t));
        int gr = (int) (((ACCENT_A >> 8) & 0xFF) + ((((ACCENT_B >> 8) & 0xFF) - ((ACCENT_A >> 8) & 0xFF)) * t));
        int b = (int) ((ACCENT_A & 0xFF) + (((ACCENT_B & 0xFF) - (ACCENT_A & 0xFF)) * t));
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
// END OF FILE
