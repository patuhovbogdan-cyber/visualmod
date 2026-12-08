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
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Визуальный мод: фулбрайт (B), зум (C, удерживать), HUD (V), смена основной руки (H).
 * Никаких преимуществ в бою или поиске ресурсов он не даёт.
 */
public class VisualMod implements ClientModInitializer {
    private static final int ZOOM_FOV = 30;

    // Цвета (ARGB)
    private static final int PANEL_BG = 0xB0121218;
    private static final int ACCENT_A = 0xFFA855F7; // фиолетовый
    private static final int ACCENT_B = 0xFF22D3EE; // бирюзовый
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFF9CA3AF;
    private static final int GREEN = 0xFF4ADE80;
    private static final int YELLOW = 0xFFFACC15;
    private static final int RED = 0xFFF87171;

    private static boolean fullbright = false;
    private static boolean hud = true;
    private static boolean zooming = false;
    private static int savedFov = 70;
    private static double hudAlpha = 1.0;

    private static KeyMapping fullbrightKey;
    private static KeyMapping zoomKey;
    private static KeyMapping hudKey;
    private static KeyMapping handsKey;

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

        ClientTickEvents.END_CLIENT_TICK.register(VisualMod::tick);

        HudElementRegistry.attachElementBefore(
            VanillaHudElements.CHAT,
            Identifier.fromNamespaceAndPath("visualmod", "info"),
            VisualMod::extractHud);
    }

    // ------------------------------------------------------------------ логика

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;

        // Зум: временно уменьшаем FOV, пока зажата клавиша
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

        while (hudKey.consumeClick()) {
            hud = !hud;
            player.sendSystemMessage(Component.literal("HUD: " + (hud ? "ON" : "OFF")));
        }

        while (handsKey.consumeClick()) {
            HumanoidArm next = mc.options.mainHand().get() == HumanoidArm.RIGHT
                ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
            mc.options.mainHand().set(next);
            player.sendSystemMessage(Component.literal(
                "Main hand: " + (next == HumanoidArm.LEFT ? "LEFT" : "RIGHT")));
        }

        while (fullbrightKey.consumeClick()) {
            fullbright = !fullbright;
            if (!fullbright) {
                player.removeEffect(MobEffects.NIGHT_VISION);
            }
            player.sendSystemMessage(Component.literal("Fullbright: " + (fullbright ? "ON" : "OFF")));
        }

        if (fullbright) {
            player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 400, 0, false, false, false));
        }
    }

    // ------------------------------------------------------------------ HUD

    private static void extractHud(GuiGraphicsExtractor g, DeltaTracker tickCounter) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return;

        // Плавное появление и исчезновение
        hudAlpha += ((hud ? 1.0 : 0.0) - hudAlpha) * 0.18;
        if (hudAlpha < 0.03) return;

        drawPills(g, mc, p);
        drawCompass(g, mc, p);
        drawModules(g, mc);
        drawArmor(g, mc, p);
    }

    /** Две таблетки слева сверху: ник | пинг | FPS и координаты | направление | время. */
    private static void drawPills(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        Font font = mc.font;
        int fps = mc.getFps();

        int ping = 0;
        var conn = mc.getConnection();
        if (conn != null) {
            var info = conn.getPlayerInfo(p.getUUID());
            if (info != null) ping = info.getLatency();
        }
        int pingColor = ping < 60 ? GREEN : (ping < 150 ? YELLOW : RED);

        drawPill(g, font, 6, 6, true,
            new String[] {p.getName().getString(), String.valueOf(ping), String.valueOf(fps)},
            new String[] {"", "ms", "FPS"},
            new int[] {WHITE, pingColor, WHITE});

        LocalTime now = LocalTime.now();
        drawPill(g, font, 6, 26, false,
            new String[] {
                String.format(Locale.ROOT, "%.0f  %.0f  %.0f", p.getX(), p.getY(), p.getZ()),
                capitalize(p.getDirection().getName()),
                String.format(Locale.ROOT, "%02d:%02d", now.getHour(), now.getMinute())
            },
            new String[] {"", "", ""},
            new int[] {WHITE, pulse(1), GRAY});
    }

    private static void drawPill(GuiGraphicsExtractor g, Font font, int x, int y, boolean icon,
                                 String[] values, String[] units, int[] colors) {
        int h = 16;
        int pad = 8;
        int gap = 6;
        int n = values.length;

        int w = pad * 2;
        if (icon) w += 7 + gap;
        for (int i = 0; i < n; i++) {
            w += font.width(values[i]);
            if (!units[i].isEmpty()) w += font.width(" " + units[i]);
            if (i < n - 1) w += gap + 1 + gap;
        }

        // Фон: прямоугольник с полностью скруглёнными краями
        int r = h / 2;
        for (int dy = 0; dy < h; dy++) {
            double off = dy + 0.5 - r;
            int inset = (int) Math.round(r - Math.sqrt(Math.max(0.0, (double) r * r - off * off)));
            g.fill(x + inset, y + dy, x + w - inset, y + dy + 1, a(PANEL_BG));
        }

        int cx = x + pad;
        int ty = y + 4;

        if (icon) {
            int accent = pulse(0);
            for (int row = 0; row < 7; row++) {
                int half = 3 - Math.abs(row - 3);
                g.fill(cx + 3 - half, y + 4 + row, cx + 3 + half + 1, y + 5 + row, a(accent));
            }
            cx += 7 + gap;
        }

        for (int i = 0; i < n; i++) {
            g.text(font, values[i], cx, ty, a(colors[i]), true);
            cx += font.width(values[i]);
            if (!units[i].isEmpty()) {
                String u = " " + units[i];
                g.text(font, u, cx, ty, a(GRAY), true);
                cx += font.width(u);
            }
            if (i < n - 1) {
                cx += gap;
                g.fill(cx, y + 4, cx + 1, y + h - 4, a(0x40FFFFFF));
                cx += 1 + gap;
            }
        }
    }

    private static void drawCompass(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        Font font = mc.font;
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int w = 170;
        int h = 16;
        int x = cx - w / 2;
        int y = 6;

        panel(g, x, y, w, h, pulse(2));

        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        double heading = (((double) p.getYRot() + 180.0) % 360.0 + 360.0) % 360.0;
        for (int i = 0; i < names.length; i++) {
            double delta = ((i * 45.0 - heading + 540.0) % 360.0) - 180.0;
            if (Math.abs(delta) > 70) continue;
            int tx = cx + (int) (delta * 1.1);
            String name = names[i];
            int color = name.length() == 1 ? WHITE : GRAY;
            if (Math.abs(delta) < 6) color = pulse(0);
            g.text(font, name, tx - font.width(name) / 2, y + 4, a(color), true);
        }
        // Маркер по центру
        g.fill(cx - 1, y + h - 2, cx + 2, y + h - 1, a(pulse(0)));
    }

    private static void drawModules(GuiGraphicsExtractor g, Minecraft mc) {
        Font font = mc.font;
        List<String> list = new ArrayList<>();
        if (fullbright) list.add("Fullbright");
        if (zooming) list.add("Zoom");
        list.add(mc.options.mainHand().get() == HumanoidArm.LEFT ? "Hand: Left" : "Hand: Right");
        list.sort((s1, s2) -> Integer.compare(font.width(s2), font.width(s1)));

        int screenW = mc.getWindow().getGuiScaledWidth();
        int y = 6;
        for (int i = 0; i < list.size(); i++) {
            String s = list.get(i);
            int w = font.width(s) + 14;
            int x = screenW - 6 - w;
            panel(g, x, y, w, 14, pulse(i * 1.3));
            g.text(font, s, x + 8, y + 3, a(WHITE), true);
            y += 16;
        }
    }

    private static void drawArmor(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        Font font = mc.font;
        String[] labels = {"HEL", "CHT", "LEG", "BTS", "HND"};
        ItemStack[] stacks = {
            p.getItemBySlot(EquipmentSlot.HEAD),
            p.getItemBySlot(EquipmentSlot.CHEST),
            p.getItemBySlot(EquipmentSlot.LEGS),
            p.getItemBySlot(EquipmentSlot.FEET),
            p.getMainHandItem()
        };

        List<Integer> rows = new ArrayList<>();
        for (int i = 0; i < stacks.length; i++) {
            ItemStack s = stacks[i];
            if (!s.isEmpty() && s.isDamageableItem()) rows.add(i);
        }
        if (rows.isEmpty()) return;

        int labelW = 26;
        int barW = 44;
        int pctW = font.width("100%");
        int w = 8 + labelW + barW + 6 + pctW + 8;
        int rowH = 11;
        int h = 6 + rows.size() * rowH + 3;
        int x = mc.getWindow().getGuiScaledWidth() - w - 6;
        int y = mc.getWindow().getGuiScaledHeight() - h - 6;

        panel(g, x, y, w, h, pulse(4));

        for (int r = 0; r < rows.size(); r++) {
            int i = rows.get(r);
            ItemStack s = stacks[i];
            int max = Math.max(1, s.getMaxDamage());
            int left = Math.max(0, max - s.getDamageValue());
            int pct = (int) Math.round(100.0 * left / max);
            int color = pct > 50 ? GREEN : (pct > 25 ? YELLOW : RED);

            int ry = y + 6 + r * rowH;
            g.text(font, labels[i], x + 8, ry, a(GRAY), true);

            int bx = x + 8 + labelW;
            g.fill(bx, ry + 2, bx + barW, ry + 7, a(0x66FFFFFF));
            g.fill(bx, ry + 2, bx + Math.max(1, barW * pct / 100), ry + 7, a(color));

            g.text(font, pct + "%", bx + barW + 6, ry, a(color), true);
        }
    }

    // ------------------------------------------------------------------ помощники

    /** Тёмная панель со скруглёнными углами и цветной полоской слева. */
    private static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int accent) {
        g.fill(x + 1, y, x + w - 1, y + h, a(PANEL_BG));
        g.fill(x, y + 1, x + w, y + h - 1, a(PANEL_BG));
        g.fill(x, y + 1, x + 2, y + h - 1, a(accent));
    }

    /** Применяет к цвету общую прозрачность HUD (для плавного появления). */
    private static int a(int argb) {
        int alpha = (int) (((argb >>> 24) & 0xFF) * hudAlpha);
        return (alpha << 24) | (argb & 0xFFFFFF);
    }

    /** Пульсирующий цвет между двумя акцентами. */
    private static int pulse(double phase) {
        double t = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 600.0 + phase);
        return lerp(ACCENT_A, ACCENT_B, t);
    }

    private static int lerp(int c1, int c2, double t) {
        int r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int r2 = (c2 >> 16) & 0xFF, g2 = (c2 >> 8) & 0xFF, b2 = c2 & 0xFF;
        int r = (int) (r1 + (r2 - r1) * t);
        int gr = (int) (g1 + (g2 - g1) * t);
        int b = (int) (b1 + (b2 - b1) * t);
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
