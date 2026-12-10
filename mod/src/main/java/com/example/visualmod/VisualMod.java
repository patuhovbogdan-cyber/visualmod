package com.example.visualmod;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * Визуальный мод. Меню открывается Правым Shift, функции включаются кликом мыши.
 */
public class VisualMod implements ClientModInitializer {
    private static final int ZOOM_FOV = 30;
    private static final double TARGET_BOX_RANGE = 6.0;

    // Цвета (ARGB)
    private static final int PANEL_BG = 0xB0121218;
    private static final int MENU_BG = 0xF2121218;
    private static final int CARD_BG = 0xFF1A1922;
    private static final int CARD_BORDER = 0xFF282634;
    private static final int TOGGLE_ON_TRACK = 0xFF6D28D9;
    private static final int TOGGLE_ON_KNOB = 0xFFA855F7;
    private static final int TOGGLE_OFF_TRACK = 0xFF2D2B38;
    private static final int TOGGLE_OFF_KNOB = 0xFF6B687B;
    private static final int ACCENT_A = 0xFFA855F7;
    private static final int ACCENT_B = 0xFF22D3EE;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFF9CA3AF;
    private static final int GREEN = 0xFF4ADE80;
    private static final int YELLOW = 0xFFFACC15;
    private static final int RED = 0xFFF87171;

    private static boolean fullbright = false;
    private static boolean hud = true;
    private static boolean zoomEnabled = false;
    private static boolean hitboxCustomizer = true;
    private static boolean performanceBoost = false;
    private static boolean renderTweaks = false;
    private static boolean showPills = true;
    private static boolean showCompass = true;
    private static boolean showModules = true;
    private static boolean showArmor = true;
    private static boolean showTargetHud = true;

    private static int savedFov = 70;
    private static boolean fovSaved = false;
    private static Double savedGamma = null;
    private static final Map<String, Object> savedOptions = new LinkedHashMap<>();
    private static double hudAlpha = 1.0;
    private static double extraAlpha = 1.0;
    private static boolean openMenuNextTick = false;
    private static long lastClickTimeMs = 0L;

    // Диагностика мыши в меню
    private static int clickEvents = 0;
    private static int lastEventX = 0;
    private static int lastEventY = 0;
    private static int lastMouseX = 0;
    private static int lastMouseY = 0;
    private static int lastButton = -1;
    private static int toggleCount = 0;

    // Информация о существе под прицелом
    private static LivingEntity targetEntity = null;
    private static LivingEntity shownFor = null;
    private static long targetSeenAt = 0;
    private static double targetAlpha = 0.0;
    private static double shownHealth = 0.0;

    // Квадрат цели при подходе
    private static LivingEntity nearbyTarget = null;
    private static double boxAlpha = 0.0;

    // Смещения элементов HUD
    private static final Map<String, int[]> offsets = new LinkedHashMap<>();
    private static final Map<String, int[]> bounds = new HashMap<>();

    private static KeyMapping menuKey;

    static {
        offsets.put("pills", new int[] {0, 0});
        offsets.put("compass", new int[] {0, 0});
        offsets.put("modules", new int[] {0, 0});
        offsets.put("armor", new int[] {0, 0});
        offsets.put("target", new int[] {0, 0});
    }

    @Override
    public void onInitializeClient() {
        loadOffsets();

        KeyMapping.Category category =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("visualmod", "main"));

        menuKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.visualmod.menu", InputConstants.KEY_RSHIFT, category));

        ClientTickEvents.END_CLIENT_TICK.register(VisualMod::tick);

        HudElementRegistry.attachElementBefore(
            VanillaHudElements.CHAT,
            Identifier.fromNamespaceAndPath("visualmod", "info"),
            VisualMod::extractHud);
    }

    // ------------------------------------------------------------------ экраны и мышь

    /** В 26.2+ setScreen и текущий экран находятся в Minecraft.gui, раньше были в самом Minecraft. */
    private static Object[] screenHolders(Minecraft mc) {
        Object gui = null;
        try {
            gui = Minecraft.class.getField("gui").get(mc);
        } catch (Throwable ignored) {
        }
        return gui != null ? new Object[] {gui, mc} : new Object[] {mc};
    }

    private static Object getCurrentScreen(Minecraft mc) {
        for (Object holder : screenHolders(mc)) {
            try {
                for (String name : new String[] {"screen", "currentScreen"}) {
                    try {
                        Method m = holder.getClass().getMethod(name);
                        if (m.getParameterCount() == 0) {
                            return m.invoke(holder);
                        }
                    } catch (NoSuchMethodException ignored) {
                    }
                }
                for (Field f : holder.getClass().getFields()) {
                    if (Screen.class.isAssignableFrom(f.getType())) {
                        return f.get(holder);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static boolean openScreen(Minecraft mc, Screen screen) {
        for (Object holder : screenHolders(mc)) {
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

    /** Запасной способ: зажата ли левая кнопка мыши (через обработчик мыши игры). */
    private static boolean isLeftDown(Minecraft mc) {
        try {
            Object mh;
            try {
                mh = Minecraft.class.getField("mouseHandler").get(mc);
            } catch (NoSuchFieldException e) {
                mh = Minecraft.class.getMethod("mouseHandler").invoke(mc);
            }
            if (mh == null) return false;
            Method m = mh.getClass().getMethod("isLeftPressed");
            return (Boolean) m.invoke(mh);
        } catch (Throwable t) {
            return false;
        }
    }

    // ------------------------------------------------------------------ Render Tweaks

    private static Object nauseaHolder = null;
    private static boolean nauseaLooked = false;

    /** Убирает с экрана картинку огня: сбрасывает признак горения у клиентской копии игрока. */
    private static void clearFireVisual(LocalPlayer player) {
        try {
            for (Method m : player.getClass().getMethods()) {
                if (m.getName().equals("setSharedFlagOnFire") && m.getParameterCount() == 1) {
                    m.invoke(player, false);
                } else if (m.getName().equals("clearFire") && m.getParameterCount() == 0) {
                    m.invoke(player);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /** Убирает на клиенте эффект тошноты, чтобы экран не качался и не искажался. */
    private static void clearNausea(LocalPlayer player) {
        try {
            if (!nauseaLooked) {
                nauseaLooked = true;
                for (String n : new String[] {"NAUSEA", "CONFUSION"}) {
                    try {
                        nauseaHolder = MobEffects.class.getField(n).get(null);
                        if (nauseaHolder != null) break;
                    } catch (NoSuchFieldException ignored) {
                    }
                }
            }
            if (nauseaHolder == null) return;
            for (Method m : player.getClass().getMethods()) {
                if (m.getName().equals("removeEffect") && m.getParameterCount() == 1
                    && m.getParameterTypes()[0].isAssignableFrom(nauseaHolder.getClass())) {
                    m.invoke(player, nauseaHolder);
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void toggleRenderTweaks() {
        renderTweaks = !renderTweaks;
        notifyPlayer("Render Tweaks -> " + (renderTweaks ? "ON (no fire overlay, no nausea wobble)" : "OFF"));
    }

    // ------------------------------------------------------------------ оптимизация (пресет настроек)

    private static Object optionInstance(Minecraft mc, String name) {
        try {
            Method m = mc.options.getClass().getMethod(name);
            if (m.getParameterCount() == 0) return m.invoke(mc.options);
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * Меняет одну настройку игры через рефлексию (названия типов не важны).
     * wanted: Integer / Double / Boolean либо null для перечислений, enumNames: подходящие имена значений.
     */
    private static void setOption(Minecraft mc, String name, Object wanted, String... enumNames) {
        try {
            Object opt = optionInstance(mc, name);
            if (opt == null) return;
            Method get = opt.getClass().getMethod("get");
            Method set = opt.getClass().getMethod("set", Object.class);
            Object cur = get.invoke(opt);
            if (cur == null) return;

            Object value = null;
            if (cur instanceof Enum<?> en) {
                Object[] consts = en.getDeclaringClass().getEnumConstants();
                for (Object c : consts) {
                    for (String n : enumNames) {
                        if (((Enum<?>) c).name().equalsIgnoreCase(n)) {
                            value = c;
                            break;
                        }
                    }
                    if (value != null) break;
                }
            } else if (wanted != null && cur.getClass() == wanted.getClass()) {
                value = wanted;
            }
            if (value == null) return;

            savedOptions.putIfAbsent(name, cur);
            set.invoke(opt, value);
        } catch (Throwable ignored) {
        }
    }

    private static void applyPerformance(Minecraft mc, boolean on) {
        if (on) {
            savedOptions.clear();
            setOption(mc, "renderDistance", 6);
            setOption(mc, "simulationDistance", 5);
            setOption(mc, "entityDistanceScaling", 0.5);
            setOption(mc, "particles", null, "MINIMAL", "DECREASED");
            setOption(mc, "cloudStatus", null, "OFF");
            setOption(mc, "graphicsMode", null, "FAST");
            setOption(mc, "ambientOcclusion", false, "OFF", "NONE");
            setOption(mc, "entityShadows", false);
            setOption(mc, "biomeBlendRadius", 0);
            setOption(mc, "framerateLimit", 260);
            setOption(mc, "enableVsync", false);
        } else {
            for (Map.Entry<String, Object> e : savedOptions.entrySet()) {
                try {
                    Object opt = optionInstance(mc, e.getKey());
                    if (opt == null) continue;
                    Method set = opt.getClass().getMethod("set", Object.class);
                    set.invoke(opt, e.getValue());
                } catch (Throwable ignored) {
                }
            }
            savedOptions.clear();
        }
    }

    private static void togglePerformance() {
        performanceBoost = !performanceBoost;
        applyPerformance(Minecraft.getInstance(), performanceBoost);
        if (performanceBoost) {
            notifyPlayer("Performance Boost -> ON (" + savedOptions.size() + " settings)");
        } else {
            notifyPlayer("Performance Boost -> OFF (settings restored)");
        }
    }

    // ------------------------------------------------------------------ логика

    private static void notifyPlayer(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("[VisualMod] " + text));
        }
    }

    /** На клиенте обычный addEffect игнорируется, нужен forceAddEffect. */
    private static boolean forceNightVision(LocalPlayer player) {
        MobEffectInstance inst = new MobEffectInstance(MobEffects.NIGHT_VISION, 400, 0, false, false, false);
        try {
            for (Method m : LivingEntity.class.getMethods()) {
                if (m.getName().equals("forceAddEffect") && m.getParameterCount() == 2) {
                    m.invoke(player, inst, null);
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static Field gammaValueField(Object option) {
        for (Field f : option.getClass().getDeclaredFields()) {
            if (f.getName().equals("value")) {
                f.setAccessible(true);
                return f;
            }
        }
        return null;
    }

    private static void setGamma(Minecraft mc, double value) {
        try {
            Object opt = mc.options.gamma();
            Field f = gammaValueField(opt);
            if (f == null) return;
            if (savedGamma == null) savedGamma = (Double) f.get(opt);
            f.set(opt, value);
        } catch (Throwable ignored) {
        }
    }

    private static void restoreGamma(Minecraft mc) {
        if (savedGamma == null) return;
        try {
            Object opt = mc.options.gamma();
            Field f = gammaValueField(opt);
            if (f != null) f.set(opt, savedGamma);
        } catch (Throwable ignored) {
        }
        savedGamma = null;
    }

    private static void applyFullbright(Minecraft mc) {
        if (mc.player == null) return;
        if (fullbright) {
            if (!forceNightVision(mc.player)) {
                setGamma(mc, 16.0);
            }
        } else {
            mc.player.removeEffect(MobEffects.NIGHT_VISION);
            restoreGamma(mc);
        }
    }

    private static void applyZoom(Minecraft mc) {
        if (zoomEnabled) {
            if (!fovSaved) {
                savedFov = mc.options.fov().get();
                fovSaved = true;
            }
            mc.options.fov().set(ZOOM_FOV);
        } else if (fovSaved) {
            mc.options.fov().set(savedFov);
            fovSaved = false;
        }
    }

    private static void toggleFullbright() {
        fullbright = !fullbright;
        applyFullbright(Minecraft.getInstance());
        notifyPlayer("Full Bright -> " + (fullbright ? "ON" : "OFF"));
    }

    private static void toggleCustomHand() {
        Minecraft mc = Minecraft.getInstance();
        HumanoidArm next = mc.options.mainHand().get() == HumanoidArm.RIGHT
            ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        mc.options.mainHand().set(next);
        notifyPlayer("Custom Hand -> " + (next == HumanoidArm.LEFT ? "LEFT" : "RIGHT"));
    }

    private static void toggleHitbox() {
        hitboxCustomizer = !hitboxCustomizer;
        notifyPlayer("Hitbox Customizer -> " + (hitboxCustomizer ? "ON" : "OFF"));
    }

    private static void toggleZoom() {
        zoomEnabled = !zoomEnabled;
        applyZoom(Minecraft.getInstance());
        notifyPlayer("Zoom -> " + (zoomEnabled ? "ON" : "OFF"));
    }

    private static void toggleHudMaster() {
        hud = !hud;
        notifyPlayer("HUD Master -> " + (hud ? "ON" : "OFF"));
    }

    private static void togglePills() {
        showPills = !showPills;
        notifyPlayer("Pills -> " + (showPills ? "ON" : "OFF"));
    }

    private static void toggleCompass() {
        showCompass = !showCompass;
        notifyPlayer("Compass -> " + (showCompass ? "ON" : "OFF"));
    }

    private static void toggleModules() {
        showModules = !showModules;
        notifyPlayer("Modules List -> " + (showModules ? "ON" : "OFF"));
    }

    private static void toggleArmor() {
        showArmor = !showArmor;
        notifyPlayer("Armor Durability -> " + (showArmor ? "ON" : "OFF"));
    }

    private static void toggleTargetHud() {
        showTargetHud = !showTargetHud;
        notifyPlayer("Target HUD -> " + (showTargetHud ? "ON" : "OFF"));
    }

    private static void resetHudOffsets() {
        for (int[] v : offsets.values()) {
            v[0] = 0;
            v[1] = 0;
        }
        saveOffsets();
        notifyPlayer("HUD offsets reset");
    }

    private static void disableAllVisuals() {
        Minecraft mc = Minecraft.getInstance();
        fullbright = false;
        hitboxCustomizer = false;
        zoomEnabled = false;
        renderTweaks = false;
        applyZoom(mc);
        applyFullbright(mc);
        if (performanceBoost) {
            performanceBoost = false;
            applyPerformance(mc, false);
        }
        notifyPlayer("All visuals disabled");
    }

    private static void tick(Minecraft mc) {
        while (menuKey.consumeClick()) {
            openMenuNextTick = true;
        }

        if (openMenuNextTick) {
            openMenuNextTick = false;
            if (mc.player != null && getCurrentScreen(mc) == null) {
                if (!openScreen(mc, new VisualMenuScreen())) {
                    mc.player.sendSystemMessage(Component.literal("Menu: setScreen not found"));
                }
            }
        }

        applyZoom(mc);

        LocalPlayer player = mc.player;
        if (player == null) return;

        if (renderTweaks) {
            clearFireVisual(player);
            clearNausea(player);
        }

        LivingEntity closest = null;
        double closestDist = TARGET_BOX_RANGE;
        if (hitboxCustomizer && mc.level != null) {
            AABB area = player.getBoundingBox().inflate(TARGET_BOX_RANGE);
            for (Entity entity : mc.level.getEntities(player, area,
                e -> e instanceof LivingEntity living && living.isAlive() && e != player)) {
                double d = player.distanceTo(entity);
                if (d <= closestDist) {
                    closestDist = d;
                    closest = (LivingEntity) entity;
                }
            }
        }
        nearbyTarget = closest;

        Entity picked = mc.crosshairPickEntity;
        if (picked instanceof LivingEntity living && living != player && living.isAlive()) {
            targetEntity = living;
            targetSeenAt = System.currentTimeMillis();
        }

        if (fullbright) {
            applyFullbright(mc);
        }
    }

    // ------------------------------------------------------------------ HUD

    private static void extractHud(GuiGraphicsExtractor g, DeltaTracker tickCounter) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return;

        hudAlpha += ((hud ? 1.0 : 0.0) - hudAlpha) * 0.18;
        if (hudAlpha < 0.03) return;

        bounds.clear();
        drawTargetBox(g, mc, p, tickCounter);
        if (showPills) drawPills(g, mc, p);
        if (showCompass) drawCompass(g, mc, p);
        if (showModules) drawModules(g, mc);
        if (showArmor) drawArmor(g, mc, p);
        if (showTargetHud) drawTarget(g, mc);
    }

    private static int[] off(String id) {
        return offsets.computeIfAbsent(id, k -> new int[] {0, 0});
    }

    private static void recordBounds(String id, int x, int y, int w, int h) {
        bounds.put(id, new int[] {x, y, w, h});
    }

    private static void drawTargetBox(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, DeltaTracker tickCounter) {
        boolean showBox = hitboxCustomizer && nearbyTarget != null && nearbyTarget.isAlive()
            && p.distanceTo(nearbyTarget) <= TARGET_BOX_RANGE;
        boxAlpha += ((showBox ? 1.0 : 0.0) - boxAlpha) * 0.2;
        if (boxAlpha < 0.03 || nearbyTarget == null) return;

        float pt = tickCounter.getGameTimeDeltaPartialTick(true);
        double ex = nearbyTarget.xo + (nearbyTarget.getX() - nearbyTarget.xo) * pt;
        double ey = nearbyTarget.yo + (nearbyTarget.getY() - nearbyTarget.yo) * pt;
        double ez = nearbyTarget.zo + (nearbyTarget.getZ() - nearbyTarget.zo) * pt;

        double halfW = nearbyTarget.getBbWidth() * 0.5 + 0.15;
        double height = nearbyTarget.getBbHeight() + 0.2;

        Vec3[] corners = new Vec3[] {
            new Vec3(ex - halfW, ey, ez - halfW),
            new Vec3(ex + halfW, ey, ez - halfW),
            new Vec3(ex - halfW, ey + height, ez - halfW),
            new Vec3(ex + halfW, ey + height, ez - halfW),
            new Vec3(ex - halfW, ey, ez + halfW),
            new Vec3(ex + halfW, ey, ez + halfW),
            new Vec3(ex - halfW, ey + height, ez + halfW),
            new Vec3(ex + halfW, ey + height, ez + halfW)
        };

        Camera cam = mc.gameRenderer.mainCamera();
        Vec3 camPos = cam.position();

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        double fovRad = Math.toRadians(mc.options.fov().get());
        double aspect = (double) sw / Math.max(1, sh);
        Matrix4f mvp = new Matrix4f()
            .perspective((float) fovRad, (float) aspect, 0.05f, 1000.0f)
            .rotateX((float) Math.toRadians(cam.xRot()))
            .rotateY((float) Math.toRadians(cam.yRot() + 180.0f));

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        int projected = 0;

        for (Vec3 c : corners) {
            Vector4f v = new Vector4f(
                (float) (c.x - camPos.x),
                (float) (c.y - camPos.y),
                (float) (c.z - camPos.z),
                1.0f
            );
            v.mul(mvp);
            if (v.w <= 0.001f) continue;
            float nx = v.x / v.w;
            float ny = v.y / v.w;
            int sx = (int) ((nx * 0.5f + 0.5f) * sw);
            int sy = (int) ((-ny * 0.5f + 0.5f) * sh);
            minX = Math.min(minX, sx);
            minY = Math.min(minY, sy);
            maxX = Math.max(maxX, sx);
            maxY = Math.max(maxY, sy);
            projected++;
        }

        if (projected < 2) return;

        int boxW = Math.max(8, maxX - minX);
        int boxH = Math.max(8, maxY - minY);
        int side = Math.max(boxW, boxH);
        int cx = (minX + maxX) / 2;
        int cy = (minY + maxY) / 2;

        int left = cx - side / 2;
        int top = cy - side / 2;
        int right = left + side;
        int bottom = top + side;

        extraAlpha = boxAlpha;
        try {
            int accent = pulse(0);
            int borderCol = a((0xD0 << 24) | (accent & 0xFFFFFF));
            int fillCol = a(0x22A855F7);

            g.fill(left, top, right, bottom, fillCol);
            g.fill(left - 1, top - 1, right + 1, top + 1, borderCol);
            g.fill(left - 1, bottom - 1, right + 1, bottom + 1, borderCol);
            g.fill(left - 1, top - 1, left + 1, bottom + 1, borderCol);
            g.fill(right - 1, top - 1, right + 1, bottom + 1, borderCol);
        } finally {
            extraAlpha = 1.0;
        }
    }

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

        int[] o = off("pills");
        int x1 = 6 + o[0];
        int y1 = 6 + o[1];
        int x2 = 6 + o[0];
        int y2 = 26 + o[1];

        int w1 = drawPill(g, font, x1, y1, true,
            new String[] {p.getName().getString(), String.valueOf(ping), String.valueOf(fps)},
            new String[] {"", "ms", "FPS"},
            new int[] {WHITE, pingColor, WHITE});

        LocalTime now = LocalTime.now();
        int w2 = drawPill(g, font, x2, y2, false,
            new String[] {
                String.format(Locale.ROOT, "%.0f  %.0f  %.0f", p.getX(), p.getY(), p.getZ()),
                capitalize(p.getDirection().getName()),
                String.format(Locale.ROOT, "%02d:%02d", now.getHour(), now.getMinute())
            },
            new String[] {"", "", ""},
            new int[] {WHITE, pulse(1), GRAY});

        recordBounds("pills", Math.min(x1, x2), Math.min(y1, y2), Math.max(w1, w2), (y2 + 16) - y1);
    }

    private static int drawPill(GuiGraphicsExtractor g, Font font, int x, int y, boolean icon,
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

        roundRect(g, x, y, w, h, h / 2, a(PANEL_BG));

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
        return w;
    }

    private static void drawTarget(GuiGraphicsExtractor g, Minecraft mc) {
        long since = System.currentTimeMillis() - targetSeenAt;
        boolean show = targetEntity != null && targetEntity.isAlive() && since < 2000;
        targetAlpha += ((show ? 1.0 : 0.0) - targetAlpha) * 0.2;
        if (targetAlpha < 0.03 || targetEntity == null) return;

        LivingEntity e = targetEntity;
        Font font = mc.font;

        double max = Math.max(1.0, e.getMaxHealth());
        double hp = Math.max(0.0, e.getHealth());
        if (shownFor != e) {
            shownFor = e;
            shownHealth = hp;
        }
        shownHealth += (hp - shownHealth) * 0.15;
        double frac = Math.max(0.0, Math.min(1.0, shownHealth / max));

        String name = e.getName().getString();
        String tag = (e instanceof Player) ? "Player" : "Mob";
        String hpText = String.format(Locale.ROOT, "%.1f/%.0f", hp, max);

        int w = Math.max(120, 22 + font.width(name) + 10 + font.width(tag) + 8);
        int h = 38;
        int[] o = off("target");
        int x = mc.getWindow().getGuiScaledWidth() / 2 + 18 + o[0];
        int y = mc.getWindow().getGuiScaledHeight() / 2 + 18 + o[1];

        recordBounds("target", x, y, w, h);

        extraAlpha = targetAlpha;
        try {
            roundRect(g, x, y, w, h, 4, a(PANEL_BG));

            int accent = pulse(0);
            roundRect(g, x + 6, y + 8, 14, 14, 3, a(accent));
            String letter = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
            g.text(font, letter, x + 13 - font.width(letter) / 2, y + 11, a(0xFF121218), false);

            g.text(font, name, x + 26, y + 6, a(WHITE), true);
            g.text(font, tag, x + w - 8 - font.width(tag), y + 6, a(RED), true);

            int bx = x + 26;
            int bw = w - 26 - 8;
            int by = y + 19;
            g.fill(bx, by, bx + bw, by + 5, a(0x44FFFFFF));
            int fillW = Math.max(frac > 0 ? 1 : 0, (int) (bw * frac));
            g.fill(bx, by, bx + fillW, by + 5, a(pulse(1)));

            g.text(font, hpText, bx, y + 27, a(GRAY), true);
        } finally {
            extraAlpha = 1.0;
        }
    }

    private static void drawCompass(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        Font font = mc.font;
        int[] o = off("compass");
        int cx = mc.getWindow().getGuiScaledWidth() / 2 + o[0];
        int w = 170;
        int h = 16;
        int x = cx - w / 2;
        int y = 6 + o[1];

        recordBounds("compass", x, y, w, h);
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
        g.fill(cx - 1, y + h - 2, cx + 2, y + h - 1, a(pulse(0)));
    }

    private static void drawModules(GuiGraphicsExtractor g, Minecraft mc) {
        Font font = mc.font;
        List<String> list = new ArrayList<>();
        if (fullbright) list.add("Fullbright");
        if (zoomEnabled) list.add("Zoom");
        if (hitboxCustomizer) list.add("Hitbox");
        if (performanceBoost) list.add("Boost");
        if (renderTweaks) list.add("Tweaks");
        list.add(mc.options.mainHand().get() == HumanoidArm.LEFT ? "Hand: Left" : "Hand: Right");
        list.sort((s1, s2) -> Integer.compare(font.width(s2), font.width(s1)));

        int[] o = off("modules");
        int screenW = mc.getWindow().getGuiScaledWidth();
        int startY = 6 + o[1];
        int y = startY;
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;

        for (int i = 0; i < list.size(); i++) {
            String s = list.get(i);
            int w = font.width(s) + 14;
            int x = screenW - 6 - w + o[0];
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x + w);
            panel(g, x, y, w, 14, pulse(i * 1.3));
            g.text(font, s, x + 8, y + 3, a(WHITE), true);
            y += 16;
        }
        if (!list.isEmpty()) {
            recordBounds("modules", minX, startY, maxX - minX, (y - 2) - startY);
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
        int[] o = off("armor");
        int x = mc.getWindow().getGuiScaledWidth() - w - 6 + o[0];
        int y = mc.getWindow().getGuiScaledHeight() - h - 6 + o[1];

        recordBounds("armor", x, y, w, h);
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

    // ------------------------------------------------------------------ меню (клики мышью)

    private static final class VisualMenuScreen extends Screen {
        private int tab = 0; // 0 = Visuals, 1 = HUD, 2 = Unilites
        private final List<int[]> tabRects = new ArrayList<>();
        private final List<ToggleEntry> entries = new ArrayList<>();
        private boolean leftWasDown = isLeftDown(Minecraft.getInstance());

        private VisualMenuScreen() {
            super(Component.literal("Visuals"));
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        private void rebuildEntries() {
            entries.clear();
            Minecraft mc = Minecraft.getInstance();
            if (tab == 0) {
                entries.add(new ToggleEntry("Full Bright", fullbright, VisualMod::toggleFullbright));
                entries.add(new ToggleEntry("Custom Hand",
                    mc.options.mainHand().get() == HumanoidArm.LEFT, VisualMod::toggleCustomHand));
                entries.add(new ToggleEntry("Hitbox Customizer", hitboxCustomizer, VisualMod::toggleHitbox));
                entries.add(new ToggleEntry("Zoom", zoomEnabled, VisualMod::toggleZoom));
                entries.add(new ToggleEntry("Performance Boost", performanceBoost, VisualMod::togglePerformance));
                entries.add(new ToggleEntry("Render Tweaks", renderTweaks, VisualMod::toggleRenderTweaks));
            } else if (tab == 1) {
                entries.add(new ToggleEntry("HUD Master", hud, VisualMod::toggleHudMaster));
                entries.add(new ToggleEntry("Pills (FPS / Coords)", showPills, VisualMod::togglePills));
                entries.add(new ToggleEntry("Compass", showCompass, VisualMod::toggleCompass));
                entries.add(new ToggleEntry("Modules List", showModules, VisualMod::toggleModules));
                entries.add(new ToggleEntry("Armor Durability", showArmor, VisualMod::toggleArmor));
                entries.add(new ToggleEntry("Target HUD", showTargetHud, VisualMod::toggleTargetHud));
            } else {
                entries.add(new ToggleEntry("Reset HUD Offsets", false, VisualMod::resetHudOffsets));
                entries.add(new ToggleEntry("Disable All Visuals", false, VisualMod::disableAllVisuals));
            }
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            rebuildEntries();
            Font font = minecraft.font;
            int sw = width;
            int sh = height;

            int panelW = Math.min(sw - 24, 520);
            int panelH = Math.min(sh - 24, 290);
            int px = (sw - panelW) / 2;
            int py = (sh - panelH) / 2;

            roundRect(g, px, py, panelW, panelH, 8, MENU_BG);
            g.fill(px + 1, py, px + panelW - 1, py + 1, CARD_BORDER);

            int headerY = py + 12;
            int accent = pulse(0);
            for (int row = 0; row < 9; row++) {
                int half = 4 - Math.abs(row - 4);
                g.fill(px + 20 - half, headerY + row, px + 20 + half + 1, headerY + row + 1, accent);
            }

            tabRects.clear();
            String[] tabs = {"Visuals", "HUD", "Unilites"};
            int tx = px + 36;
            for (int i = 0; i < tabs.length; i++) {
                int w = font.width(tabs[i]);
                boolean active = tab == i;
                g.text(font, tabs[i], tx, headerY + 1, active ? WHITE : GRAY, false);
                if (active) {
                    g.fill(tx, headerY + 12, tx + w, headerY + 13, TOGGLE_ON_KNOB);
                }
                tabRects.add(new int[] {tx - 4, headerY - 2, w + 8, 18});
                tx += w + 18;
            }

            int gridTop = py + 38;
            int padX = 16;
            int gapX = 12;
            int gapY = 8;
            int cols = 2;
            int cardW = (panelW - padX * 2 - gapX) / cols;
            int cardH = 26;

            for (int i = 0; i < entries.size(); i++) {
                ToggleEntry entry = entries.get(i);
                int col = i % cols;
                int row = i / cols;
                int cx = px + padX + col * (cardW + gapX);
                int cy = gridTop + row * (cardH + gapY);
                entry.x = cx;
                entry.y = cy;
                entry.w = cardW;
                entry.h = cardH;

                boolean hovered = mouseX >= cx && mouseX <= cx + cardW && mouseY >= cy && mouseY <= cy + cardH;
                roundRect(g, cx, cy, cardW, cardH, 6, CARD_BG);
                if (hovered) {
                    g.fill(cx, cy, cx + cardW, cy + 1, TOGGLE_ON_KNOB);
                    g.fill(cx, cy + cardH - 1, cx + cardW, cy + cardH, TOGGLE_ON_KNOB);
                    g.fill(cx, cy, cx + 1, cy + cardH, TOGGLE_ON_KNOB);
                    g.fill(cx + cardW - 1, cy, cx + cardW, cy + cardH, TOGGLE_ON_KNOB);
                }

                int labelColor = entry.enabled || hovered ? WHITE : GRAY;
                g.text(font, entry.title, cx + 12, cy + 9, labelColor, false);

                int swW = 24;
                int swH = 12;
                int swX = cx + cardW - 30;
                int swY = cy + (cardH - swH) / 2;
                roundRect(g, swX, swY, swW, swH, swH / 2,
                    entry.enabled ? TOGGLE_ON_TRACK : TOGGLE_OFF_TRACK);
                int knobX = entry.enabled ? (swX + swW - swH + 1) : (swX + 1);
                roundRect(g, knobX, swY + 1, swH - 2, swH - 2, (swH - 2) / 2,
                    entry.enabled ? TOGGLE_ON_KNOB : TOGGLE_OFF_KNOB);
            }

            g.text(font, "ESC - close   clicks: " + clickEvents
                + "  btn: " + lastButton
                + "  toggles: " + toggleCount
                + "  mouse: " + lastMouseX + "," + lastMouseY,
                px + 16, py + panelH - 14, GRAY, false);

            // Запасной способ: следим за левой кнопкой сами
            boolean down = isLeftDown(minecraft);
            if (down && !leftWasDown) {
                handleClickAt(mouseX, mouseY);
            }
            leftWasDown = down;
        }

        /** Основной способ: обычный обработчик клика. Номер кнопки не проверяем (в 26.3 он мог измениться). */
        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            clickEvents++;
            lastEventX = (int) event.x();
            lastEventY = (int) event.y();
            lastButton = event.button();
            if (handleClickAt(lastMouseX, lastMouseY)) return true;
            if (handleClickAt(lastEventX, lastEventY)) return true;
            return super.mouseClicked(event, doubleClick);
        }

        /** Возвращает true, если клик попал во вкладку или карточку. */
        private boolean handleClickAt(int mx, int my) {
            for (int i = 0; i < tabRects.size(); i++) {
                int[] r = tabRects.get(i);
                if (mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]) {
                    if (!debounce()) {
                        tab = i;
                        toggleCount++;
                    }
                    return true;
                }
            }
            for (ToggleEntry entry : entries) {
                if (mx >= entry.x && mx <= entry.x + entry.w
                    && my >= entry.y && my <= entry.y + entry.h) {
                    if (!debounce()) {
                        entry.onToggle.run();
                        toggleCount++;
                    }
                    return true;
                }
            }
            return false;
        }

        /** true, если с прошлого срабатывания прошло слишком мало времени (защита от двойного клика). */
        private boolean debounce() {
            long now = System.currentTimeMillis();
            if (now - lastClickTimeMs < 350) return true;
            lastClickTimeMs = now;
            return false;
        }

        private static final class ToggleEntry {
            final String title;
            final boolean enabled;
            final Runnable onToggle;
            int x, y, w, h;

            ToggleEntry(String title, boolean enabled, Runnable onToggle) {
                this.title = title;
                this.enabled = enabled;
                this.onToggle = onToggle;
            }
        }
    }

    // ------------------------------------------------------------------ конфиг позиций

    private static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("visualmod_hud.properties");
    }

    private static void loadOffsets() {
        Path path = configPath();
        if (!Files.exists(path)) return;
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
            for (String key : offsets.keySet()) {
                int ox = Integer.parseInt(props.getProperty(key + ".x", "0"));
                int oy = Integer.parseInt(props.getProperty(key + ".y", "0"));
                offsets.put(key, new int[] {ox, oy});
            }
        } catch (Exception ignored) {
        }
    }

    private static void saveOffsets() {
        Properties props = new Properties();
        for (Map.Entry<String, int[]> e : offsets.entrySet()) {
            props.setProperty(e.getKey() + ".x", String.valueOf(e.getValue()[0]));
            props.setProperty(e.getKey() + ".y", String.valueOf(e.getValue()[1]));
        }
        try {
            Files.createDirectories(configPath().getParent());
            try (OutputStream out = Files.newOutputStream(configPath())) {
                props.store(out, "VisualMod HUD offsets");
            }
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ помощники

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

    private static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int accent) {
        g.fill(x + 1, y, x + w - 1, y + h, a(PANEL_BG));
        g.fill(x, y + 1, x + w, y + h - 1, a(PANEL_BG));
        g.fill(x, y + 1, x + 2, y + h - 1, a(accent));
    }

    private static int a(int argb) {
        int alpha = (int) (((argb >>> 24) & 0xFF) * hudAlpha * extraAlpha);
        return (alpha << 24) | (argb & 0xFFFFFF);
    }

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
// END OF FILE
