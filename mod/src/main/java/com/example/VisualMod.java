package com.example;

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
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;

/**
 * Thunder Visual — визуальный мод с боковым меню в стиле лаунчера,
 * значком молнии, поиском, частицами, карточками модулей и обновлённым HUD.
 * Меню: Правый Shift. Бинды: Левый Ctrl.
 */
public class VisualMod implements ClientModInitializer {
    public static final String MOD_NAME = "Thunder Visual";

    // Базовые цвета (ARGB)
    private static final int TOGGLE_OFF_TRACK = 0xFF282B32;
    private static final int TOGGLE_OFF_KNOB = 0xFF9EA4B0;
    private static final int DARK = 0xFF0A0B0E;
    private static final int WHITE = 0xFFF8FAFC;
    private static final int GRAY = 0xFF9CA3AF;
    private static final int GREEN = 0xFF34D399;
    private static final int YELLOW = 0xFFFBBF24;
    private static final int RED = 0xFFF87171;

    private static final int MOUSE_M3 = 1000;
    private static final int MAX_SAFE_KEY = 342;

    private static final String[] PALETTE_NAMES = {"Thunder", "Sunset", "Ocean", "Emerald", "Crimson", "Ice"};
    private static final int[][] PALETTES = {
        {0xFF38BDF8, 0xFFFACC15},
        {0xFFFB7185, 0xFFFBBF24},
        {0xFF22D3EE, 0xFF6366F1},
        {0xFF34D399, 0xFF2DD4BF},
        {0xFFF43F5E, 0xFFFB923C},
        {0xFFE2E8F0, 0xFF38BDF8}
    };

    private static final long[] TIME_VALUES = {0L, 23000L, 6000L, 12000L, 14000L, 18000L};
    private static final String[] KEY_NAMES = {"keyUp", "keyLeft", "keyDown", "keyRight", "keyJump", "keyAttack", "keyUse"};

    // ------------------------------------------------------------------ настройки

    private static final class Setting {
        static final int SLIDER = 0;
        static final int CHOICE = 1;
        static final int TOGGLE = 2;

        final String id;
        final String label;
        final String suffix;
        final int type;
        final int min;
        final int max;
        final int def;
        final String[] choices;
        int value;

        private Setting(String id, String label, int type, int min, int max, int def, String[] choices, String suffix) {
            this.id = id;
            this.label = label;
            this.type = type;
            this.min = min;
            this.max = max;
            this.def = def;
            this.choices = choices;
            this.suffix = suffix;
            this.value = def;
        }

        static Setting slider(String id, String label, int min, int max, int def, String suffix) {
            return new Setting(id, label, SLIDER, min, max, def, null, suffix);
        }

        static Setting choice(String id, String label, String[] choices, int def) {
            return new Setting(id, label, CHOICE, 0, choices.length - 1, def, choices, "");
        }

        static Setting toggle(String id, String label, boolean def) {
            return new Setting(id, label, TOGGLE, 0, 1, def ? 1 : 0, null, "");
        }

        String display() {
            if (type == CHOICE) return choices[value];
            if (type == TOGGLE) return value == 1 ? "ON" : "OFF";
            return value + suffix;
        }
    }

    private static final Map<String, Setting> SETTINGS = new LinkedHashMap<>();
    private static final Map<String, List<Setting>> FEATURE_SETTINGS = new LinkedHashMap<>();

    private static void reg(String feature, Setting s) {
        SETTINGS.put(s.id, s);
        FEATURE_SETTINGS.computeIfAbsent(feature, k -> new ArrayList<>()).add(s);
    }

    static {
        reg("zoom", Setting.slider("zoom.fov", "Zoom FOV", 10, 70, 30, ""));

        reg("hitbox", Setting.slider("hitbox.range", "Range", 3, 12, 6, " m"));
        reg("hitbox", Setting.choice("hitbox.style", "Style", new String[] {"Animated", "Wireframe", "Corners", "Marker"}, 0));
        reg("hitbox", Setting.choice("hitbox.color", "Color", new String[] {"Theme", "Red", "Green", "White"}, 0));
        reg("hitbox", Setting.toggle("hitbox.3d", "3D Box", true));
        reg("hitbox", Setting.slider("hitbox.anim", "Animation", 0, 5, 2, "x"));
        reg("hitbox", Setting.toggle("hitbox.spin", "Marker Spin", false));

        reg("perf", Setting.slider("perf.render", "Render Distance", 4, 16, 6, " chunks"));
        reg("perf", Setting.slider("perf.sim", "Simulation Distance", 4, 12, 5, " chunks"));
        reg("perf", Setting.toggle("perf.fps", "Unlimited FPS", true));

        reg("tweaks", Setting.toggle("tweaks.fire", "No Fire Overlay", true));
        reg("tweaks", Setting.toggle("tweaks.nausea", "No Nausea Wobble", true));
        reg("tweaks", Setting.toggle("tweaks.hurt", "No Hurt Shake", true));

        reg("keys", Setting.slider("keys.size", "Size", 1, 3, 1, ""));
        reg("keys", Setting.choice("keys.pos", "Position", new String[] {"Left", "Right", "Bottom Left"}, 0));
        reg("keys", Setting.toggle("keys.mouse", "Mouse Buttons", true));
        reg("keys", Setting.toggle("keys.cps", "Show CPS", true));

        reg("world", Setting.choice("world.time", "Time", new String[] {"Off", "Sunrise", "Noon", "Sunset", "Night", "Midnight"}, 0));
        reg("world", Setting.choice("world.weather", "Weather", new String[] {"Off", "Clear", "Rain", "Storm"}, 0));

        reg("theme", Setting.choice("theme.palette", "Palette", PALETTE_NAMES, 0));
        reg("theme", Setting.slider("theme.opacity", "Glass Opacity", 15, 90, 48, "%"));
        reg("theme", Setting.slider("theme.speed", "Pulse Speed", 0, 5, 2, "x"));

        reg("compass", Setting.slider("compass.width", "Width", 110, 230, 156, " px"));
        reg("target", Setting.slider("target.hold", "Hold Time", 1, 8, 2, " s"));

        reg("pearl", Setting.toggle("pearl.mouse", "Middle Mouse (M3)", true));
        reg("pearl", Setting.toggle("pearl.back", "Swap Back", true));
        reg("pearl", Setting.slider("pearl.delay", "Swap Back Delay", 1, 6, 2, " ticks"));
        reg("pearl", Setting.toggle("pearl.msg", "Chat Messages", true));

        reg("swap", Setting.choice("swap.sphere", "Sphere Match",
            new String[] {"Name (Sfera/Sphere)", "Player Head", "Name or Head"}, 2));
        reg("swap", Setting.toggle("swap.msg", "Chat Messages", true));

        reg("potions", Setting.choice("potions.pos", "Position", new String[] {"Left", "Right", "Bottom Left"}, 1));
        reg("potions", Setting.slider("potions.max", "Max Rows", 3, 12, 7, ""));
        reg("potions", Setting.choice("potions.sort", "Sort", new String[] {"Time", "Name"}, 0));
        reg("potions", Setting.toggle("potions.icons", "Icons", true));
        reg("potions", Setting.toggle("potions.warn", "Warn When Low", true));

        reg("trigger", Setting.choice("trigger.mode", "Bypass Mode",
            new String[] {"Grim", "Legit", "SpookyTime"}, 2));
        reg("trigger", Setting.choice("trigger.targets", "Targets",
            new String[] {"Players", "Players + Mobs", "All Living"}, 0));
        reg("trigger", Setting.slider("trigger.range", "Range", 3, 6, 3, " m"));
        reg("trigger", Setting.toggle("trigger.weapon", "Only With Weapon", false));
        reg("trigger", Setting.toggle("trigger.crits", "Crits Only", false));
        reg("trigger", Setting.toggle("trigger.smart", "Smart Crits", true));
        reg("trigger", Setting.toggle("trigger.space", "Only While Space", false));
        reg("trigger", Setting.toggle("trigger.sprint", "Reset Sprint", true));
        reg("trigger", Setting.toggle("trigger.using", "Not While Using", true));
        reg("trigger", Setting.toggle("trigger.shield", "Auto Break Shield", false));
    }

    private static int S(String id) {
        Setting s = SETTINGS.get(id);
        return s == null ? 0 : s.value;
    }

    // ------------------------------------------------------------------ состояние

    private static boolean fullbright = false;
    private static boolean hud = true;
    private static boolean zoomEnabled = false;
    private static boolean hitboxCustomizer = true;
    private static boolean performanceBoost = false;
    private static boolean renderTweaks = false;
    private static boolean keystrokes = true;
    private static boolean worldTweaks = false;
    private static boolean clickPearl = false;
    private static boolean itemSwap = true;
    private static boolean triggerBot = false;
    private static boolean showPills = true;
    private static boolean showCompass = true;
    private static boolean showModules = true;
    private static boolean showArmor = true;
    private static boolean showTargetHud = true;
    private static boolean showPotions = true;

    private static int savedFov = 70;
    private static boolean fovSaved = false;
    private static Double savedGamma = null;
    private static final Map<String, Object> savedOptions = new LinkedHashMap<>();
    private static double hudAlpha = 1.0;
    private static double extraAlpha = 1.0;
    private static boolean openMenuNextTick = false;
    private static boolean openBindsNextTick = false;
    private static boolean closeEditorNextTick = false;
    private static long lastClickTimeMs = 0L;
    private static int clickEvents = 0;
    private static int lastMouseX = 0;
    private static int lastMouseY = 0;

    // Click Pearl
    private static boolean middleWas = false;
    private static boolean ctrlWas = false;
    private static int pearlPhase = 0;
    private static int pearlRestoreSlot = -1;
    private static int pearlWait = 0;
    private static long lastPearlMsg = 0L;
    private static boolean pearlRequest = false;

    // TriggerBot
    private static int triggerRestoreSlot = -1;
    private static int triggerRestoreTicks = 0;
    private static long triggerLastClickMs = 0L;
    private static int triggerNextDelayMs = 240;
    private static final ThreadLocalRandom RNG = ThreadLocalRandom.current();

    // Бинды
    private static final Map<String, Integer> binds = new LinkedHashMap<>();
    private static final Map<String, Boolean> bindDown = new HashMap<>();
    private static String capturingId = null;
    private static long captureStart = 0L;
    private static Method isKeyDownMethod = null;
    private static boolean isKeyDownResolved = false;
    private static boolean isKeyDownNeedsHandle = false;
    private static long windowHandleCache = 0L;

    // Target HUD
    private static LivingEntity targetEntity = null;
    private static LivingEntity shownFor = null;
    private static long targetSeenAt = 0;
    private static double targetAlpha = 0.0;
    private static double shownHealth = 0.0;

    // Hitbox target
    private static LivingEntity nearbyTarget = null;
    private static double boxAlpha = 0.0;

    // Keystrokes
    private static final KeyMapping[] keyMaps = new KeyMapping[7];
    private static boolean keyMapsLoaded = false;
    private static final float[] keyAmt = new float[7];
    private static final boolean[] keyWas = new boolean[7];
    private static final Deque<Long> LEFT_CLICKS = new ArrayDeque<>();
    private static final Deque<Long> RIGHT_CLICKS = new ArrayDeque<>();

    // Смещения и размеры элементов HUD
    private static final Map<String, int[]> offsets = new LinkedHashMap<>();
    private static final Map<String, int[]> LIVE = new HashMap<>();
    private static final Map<String, Long> LIVE_AT = new HashMap<>();

    private static KeyMapping menuKey;
    private static KeyMapping bindsKey;
    private static KeyMapping pearlKey;

    static {
        offsets.put("pills", new int[] {0, 0});
        offsets.put("compass", new int[] {0, 0});
        offsets.put("modules", new int[] {0, 0});
        offsets.put("armor", new int[] {0, 0});
        offsets.put("target", new int[] {0, 0});
        offsets.put("potions", new int[] {0, 0});
        offsets.put("keys", new int[] {0, 0});
    }

    @Override
    public void onInitializeClient() {
        loadOffsets();
        loadSettings();
        loadBinds();
        boolean dirtyBinds = false;
        if (!binds.containsKey("_swapAlt")) {
            binds.put("_swapAlt", 1);
            binds.put("swap", InputConstants.KEY_LALT);
            dirtyBinds = true;
        }
        if (!binds.containsKey("_triggerR")) {
            binds.put("_triggerR", 1);
            binds.put("trigger", InputConstants.KEY_R);
            dirtyBinds = true;
        }
        if (dirtyBinds) {
            saveBinds();
        }
        KeyMapping.Category category =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("thundervisual", "main"));

        menuKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.thundervisual.menu", InputConstants.KEY_RSHIFT, category));
        bindsKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.thundervisual.binds", InputConstants.KEY_RCONTROL, category));
        pearlKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.thundervisual.click_pearl", InputConstants.UNKNOWN.getValue(), category));

        ClientTickEvents.END_CLIENT_TICK.register(VisualMod::tick);

        HudElementRegistry.attachElementBefore(
            VanillaHudElements.CHAT,
            Identifier.fromNamespaceAndPath("thundervisual", "info"),
            VisualMod::extractHud);
    }

    // ------------------------------------------------------------------ цвета, текст и значки

    private static int accA() {
        int i = Math.max(0, Math.min(PALETTES.length - 1, S("theme.palette")));
        return PALETTES[i][0];
    }

    private static int accB() {
        int i = Math.max(0, Math.min(PALETTES.length - 1, S("theme.palette")));
        return PALETTES[i][1];
    }

    private static int glassBaseAlpha() {
        return Math.max(28, Math.min(235, S("theme.opacity") * 255 / 100));
    }

    private static int trackOn() {
        return lerpArgb(accA(), DARK, 0.35);
    }

    private static int pulse(double phase) {
        int sp = S("theme.speed");
        if (sp <= 0) return accA();
        double t = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / (1200.0 / sp) + phase);
        return lerpArgb(accA(), accB(), t);
    }

    private static int lerpArgb(int c1, int c2, double t) {
        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF, r2 = (c2 >> 16) & 0xFF, g2 = (c2 >> 8) & 0xFF, b2 = c2 & 0xFF;
        int aa = (int) (a1 + (a2 - a1) * t);
        int r = (int) (r1 + (r2 - r1) * t);
        int g = (int) (g1 + (g2 - g1) * t);
        int b = (int) (b1 + (b2 - b1) * t);
        return (aa << 24) | (r << 16) | (g << 8) | b;
    }

    private static int a(int argb) {
        int alpha = (int) (((argb >>> 24) & 0xFF) * hudAlpha * extraAlpha);
        return (Math.max(0, Math.min(255, alpha)) << 24) | (argb & 0xFFFFFF);
    }

    private static int withAlpha(int rgb, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (rgb & 0xFFFFFF);
    }

    private static void drawText(GuiGraphicsExtractor g, Font font, String text,
                             int x, int y, int color, boolean shadow) {
        g.text(font, text, x, y, color, shadow);
    }

    private static int centeredY(int boxY, int boxH, Font font) {
        return boxY + (boxH - font.lineHeight) / 2 + 1;
    }

    private static String fitText(Font font, String text, int maxW) {
        if (text == null || maxW <= 0) return "";
        if (font.width(text) <= maxW) return text;
        String dots = "...";
        int dotsW = font.width(dots);
        if (maxW <= dotsW) return "";
        int end = text.length();
        while (end > 0 && font.width(text.substring(0, end)) + dotsW > maxW) {
            end--;
        }
        return text.substring(0, end) + dots;
    }

    /**
     * Значок молнии (размер ~11x12 px).
     */
    private static void drawLightningIcon(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x + 5, y + 1, x + 9, y + 2, color);
        g.fill(x + 4, y + 2, x + 8, y + 3, color);
        g.fill(x + 3, y + 3, x + 7, y + 4, color);
        g.fill(x + 2, y + 4, x + 9, y + 5, color);
        g.fill(x + 2, y + 5, x + 8, y + 6, color);
        g.fill(x + 4, y + 6, x + 7, y + 7, color);
        g.fill(x + 4, y + 7, x + 6, y + 9, color);
        g.fill(x + 3, y + 9, x + 5, y + 11, color);
    }

    private static void drawNavIcon(GuiGraphicsExtractor g, int index, int x, int y, int color, int accent) {
        switch (index) {
            case 0:
                drawLightningIcon(g, x, y, accent);
                break;
            case 1:
                frame(g, x + 1, y + 2, x + 10, y + 10, 1, color);
                g.fill(x + 2, y + 6, x + 9, y + 7, accent);
                g.fill(x + 5, y + 3, x + 6, y + 9, color);
                break;
            case 2:
                frame(g, x + 1, y + 2, x + 10, y + 9, 1, color);
                g.fill(x + 2, y + 3, x + 9, y + 4, accent);
                g.fill(x + 2, y + 5, x + 7, y + 6, color);
                break;
            case 3:
                g.fill(x + 2, y + 2, x + 5, y + 5, accent);
                g.fill(x + 4, y + 4, x + 6, y + 6, color);
                g.fill(x + 6, y + 6, x + 9, y + 9, color);
                break;
            default:
                g.fill(x + 2, y + 2, x + 9, y + 4, accent);
                g.fill(x + 2, y + 5, x + 9, y + 7, color);
                g.fill(x + 2, y + 8, x + 9, y + 10, withAlpha(color, 160));
                break;
        }
    }

    private static void cardSurface(GuiGraphicsExtractor g, int x, int y, int w, int h, int r,
                                    int baseAlpha, boolean activeBorder, boolean applyHudFade) {
        if (w <= 2 || h <= 2) return;
        int tint = lerpArgb(0xFF121419, accA(), 0.08) & 0xFFFFFF;
        int borderCol = activeBorder
            ? (pulse(0) & 0xFFFFFF)
            : 0x333A41;

        int bgCol = withAlpha(tint, baseAlpha);
        int edgeTop = withAlpha(activeBorder ? borderCol : 0x4A5260, activeBorder ? 185 : 95);
        int edgeSide = withAlpha(borderCol, activeBorder ? 140 : 65);
        int edgeBot = withAlpha(borderCol, activeBorder ? 115 : 55);

        if (applyHudFade) {
            bgCol = a(bgCol);
            edgeTop = a(edgeTop);
            edgeSide = a(edgeSide);
            edgeBot = a(edgeBot);
        }

        roundRect(g, x, y, w, h, r, bgCol);

        int rInset = Math.max(1, r / 2);
        g.fill(x + rInset, y, x + w - rInset, y + 1, edgeTop);
        g.fill(x + rInset, y + h - 1, x + w - rInset, y + h, edgeBot);
        g.fill(x, y + rInset, x + 1, y + h - rInset, edgeSide);
        g.fill(x + w - 1, y + rInset, x + w, y + h - rInset, edgeSide);
    }

    private static int hitColor() {
        switch (S("hitbox.color")) {
            case 1: return 0xFFF87171;
            case 2: return 0xFF34D399;
            case 3: return 0xFFFFFFFF;
            default: return pulse(0);
        }
    }

    // ------------------------------------------------------------------ экраны и мышь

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

    private static boolean mouseFlag(Minecraft mc, String methodName) {
        try {
            Object mh;
            try {
                mh = Minecraft.class.getField("mouseHandler").get(mc);
            } catch (NoSuchFieldException e) {
                mh = Minecraft.class.getMethod("mouseHandler").invoke(mc);
            }
            if (mh == null) return false;
            Method m = mh.getClass().getMethod(methodName);
            return (Boolean) m.invoke(mh);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isLeftDown(Minecraft mc) {
        return mouseFlag(mc, "isLeftPressed");
    }

    private static boolean isRightDown(Minecraft mc) {
        return mouseFlag(mc, "isRightPressed");
    }

    private static boolean isMiddleDown(Minecraft mc) {
        return mouseFlag(mc, "isMiddlePressed");
    }

    // ------------------------------------------------------------------ клавиши для биндов

    private static InputConstants.Type keyboardType() {
        return InputConstants.UNKNOWN.getType();
    }

    private static boolean isSafeKeyCode(int key) {
        if (key == MOUSE_M3) return true;
        if (key <= 0 || key > 348) return false;
        try {
            InputConstants.Key k = keyboardType().getOrCreate(key);
            return k != null && k != InputConstants.UNKNOWN;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean rawKeyDown(Minecraft mc, int key) {
        if (mc == null || !isSafeKeyCode(key)) return false;
        if (key == MOUSE_M3) return isMiddleDown(mc);
        try {
            InputConstants.Key inputKey = keyboardType().getOrCreate(key);
            if (inputKey == InputConstants.UNKNOWN) return false;

            if (!isKeyDownResolved) {
                isKeyDownResolved = true;
                for (Method m : InputConstants.class.getMethods()) {
                    if (m.getName().equals("isKeyDown") && m.getParameterCount() == 2
                        && Modifier.isStatic(m.getModifiers())
                        && m.getParameterTypes()[1] == int.class) {
                        isKeyDownMethod = m;
                        isKeyDownNeedsHandle = m.getParameterTypes()[0] == long.class;
                        break;
                    }
                }
            }
            if (isKeyDownMethod == null) return false;
            Object win = mc.getWindow();
            if (win == null) return false;

            int code = inputKey.getValue();
            if (code < 0) return false;

            if (isKeyDownNeedsHandle) {
                if (windowHandleCache == 0L) {
                    for (String n : new String[] {"handle", "getWindow", "window", "address"}) {
                        try {
                            Method hm = win.getClass().getMethod(n);
                            if (hm.getParameterCount() == 0 && hm.getReturnType() == long.class) {
                                windowHandleCache = (Long) hm.invoke(win);
                                if (windowHandleCache != 0L) break;
                            }
                        } catch (NoSuchMethodException ignored) {
                        }
                    }
                }
                if (windowHandleCache == 0L) return false;
                return (Boolean) isKeyDownMethod.invoke(null, windowHandleCache, code);
            }
            return (Boolean) isKeyDownMethod.invoke(null, win, code);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String keyName(int k) {
        if (k == 0) return "NONE";
        if (k == MOUSE_M3) return "M3";
        if (k >= 65 && k <= 90) return String.valueOf((char) k);
        if (k >= 48 && k <= 57) return String.valueOf((char) k);
        if (k >= 290 && k <= 301) return "F" + (k - 289);
        if (k >= 320 && k <= 329) return "NUM" + (k - 320);
        switch (k) {
            case 32: return "SPACE";
            case 258: return "TAB";
            case 257: return "ENTER";
            case 340: return "LSHIFT";
            case 344: return "RSHIFT";
            case 341: return "LCTRL";
            case 345: return "RCTRL";
            case 342: return "LALT";
            case 346: return "RALT";
            case 262: return "RIGHT";
            case 263: return "LEFT";
            case 264: return "DOWN";
            case 265: return "UP";
            case 96: return "GRAVE";
            case 45: return "-";
            case 61: return "=";
            case 91: return "[";
            case 93: return "]";
            case 59: return ";";
            case 39: return "'";
            case 44: return ",";
            case 46: return ".";
            case 47: return "/";
            case 92: return "\\";
            case 260: return "INSERT";
            case 268: return "HOME";
            case 269: return "END";
            case 266: return "PGUP";
            case 267: return "PGDN";
            default: return "KEY" + k;
        }
    }

    private static void scanCapture(Minecraft mc) {
        if (capturingId == null) return;
        if (System.currentTimeMillis() - captureStart < 300) return;
        if (rawKeyDown(mc, 256)) {
            capturingId = null;
            return;
        }
        if (rawKeyDown(mc, 261) || rawKeyDown(mc, 259)) {
            binds.remove(capturingId);
            saveBinds();
            capturingId = null;
            return;
        }
        if (isMiddleDown(mc)) {
            binds.put(capturingId, MOUSE_M3);
            saveBinds();
            capturingId = null;
            return;
        }
        for (int k = 32; k <= MAX_SAFE_KEY; k++) {
            if (k == 256 || k == 261 || k == 259 || !isSafeKeyCode(k)) continue;
            if (rawKeyDown(mc, k)) {
                binds.put(capturingId, k);
                saveBinds();
                capturingId = null;
                return;
            }
        }
    }

    private static void pollBinds(Minecraft mc) {
        boolean canRun = mc.player != null && getCurrentScreen(mc) == null;
        for (Feature f : features()) {
            Integer key = binds.get(f.id);
            if (key == null || key == 0 || !isSafeKeyCode(key)) {
                bindDown.put(f.id, false);
                continue;
            }
            boolean down = rawKeyDown(mc, key);
            boolean was = bindDown.getOrDefault(f.id, false);
            if (canRun && down && !was) {
                try {
                    f.action.run();
                } catch (Throwable ignored) {
                }
            }
            bindDown.put(f.id, down);
        }
    }

    // ------------------------------------------------------------------ список функций

    private static final class Feature {
        final String id;
        final String title;
        final BooleanSupplier state;
        final Runnable action;

        Feature(String id, String title, BooleanSupplier state, Runnable action) {
            this.id = id;
            this.title = title;
            this.state = state;
            this.action = action;
        }
    }

    private static List<Feature> FEATURES = null;

    private static List<Feature> features() {
        if (FEATURES != null) return FEATURES;
        List<Feature> l = new ArrayList<>();
        l.add(new Feature("fullbright", "Full Bright", () -> fullbright, VisualMod::toggleFullbright));
        l.add(new Feature("hand", "Hand Side",
            () -> Minecraft.getInstance().options.mainHand().get() == HumanoidArm.LEFT,
            VisualMod::toggleCustomHand));
        l.add(new Feature("hitbox", "Entity Box", () -> hitboxCustomizer, VisualMod::toggleHitbox));
        l.add(new Feature("zoom", "Camera Zoom", () -> zoomEnabled, VisualMod::toggleZoom));
        l.add(new Feature("perf", "Performance", () -> performanceBoost, VisualMod::togglePerformance));
        l.add(new Feature("tweaks", "Camera Tweaks", () -> renderTweaks, VisualMod::toggleRenderTweaks));
        l.add(new Feature("keys", "Keystrokes", () -> keystrokes, VisualMod::toggleKeystrokes));
        l.add(new Feature("world", "World Visuals", () -> worldTweaks, VisualMod::toggleWorldTweaks));
        l.add(new Feature("trigger", "Auto Attack", () -> triggerBot, VisualMod::toggleTriggerBot));
        l.add(new Feature("pearlon", "Quick Pearl: Toggle", () -> clickPearl, VisualMod::toggleClickPearl));
        l.add(new Feature("pearl", "Quick Pearl: Throw", null, VisualMod::requestPearl));
        l.add(new Feature("swap", "Offhand Swap", null, VisualMod::requestSwap));
        l.add(new Feature("hud", "HUD Master", () -> hud, VisualMod::toggleHudMaster));
        l.add(new Feature("pills", "FPS & Coords", () -> showPills, VisualMod::togglePills));
        l.add(new Feature("compass", "Compass Bar", () -> showCompass, VisualMod::toggleCompass));
        l.add(new Feature("modules", "Active List", () -> showModules, VisualMod::toggleModules));
        l.add(new Feature("armor", "Armor & Hands", () -> showArmor, VisualMod::toggleArmor));
        l.add(new Feature("target", "Target Info", () -> showTargetHud, VisualMod::toggleTargetHud));
        l.add(new Feature("potions", "Effects HUD", () -> showPotions, VisualMod::togglePotions));
        l.add(new Feature("hudedit", "Edit HUD Layout", null, VisualMod::openHudEditor));
        FEATURES = l;
        return l;
    }

    // ------------------------------------------------------------------ Offhand Swap

    private static boolean isTotem(ItemStack s) {
        return s != null && !s.isEmpty() && s.is(Items.TOTEM_OF_UNDYING);
    }

    private static boolean isSphere(ItemStack s) {
        if (s == null || s.isEmpty()) return false;
        int mode = S("swap.sphere");
        boolean byName = false;
        try {
            String n = s.getHoverName().getString().toLowerCase(Locale.ROOT);
            byName = n.contains("\u0441\u0444\u0435\u0440") || n.contains("sphere");
        } catch (Throwable ignored) {
        }
        boolean head = s.is(Items.PLAYER_HEAD);
        if (mode == 0) return byName;
        if (mode == 1) return head;
        return byName || head;
    }

    private static int findSwapSlot(LocalPlayer p, boolean wantTotem) {
        for (int i = 0; i < 36; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.isEmpty()) continue;
            if (wantTotem ? isTotem(st) : isSphere(st)) return i;
        }
        return -1;
    }

    private static boolean containerSwap(Minecraft mc, LocalPlayer p, int menuSlot, int button) {
        try {
            int containerId = p.inventoryMenu.containerId;
            for (Method m : mc.gameMode.getClass().getMethods()) {
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 5 && pt[0] == int.class && pt[1] == int.class && pt[2] == int.class
                    && pt[3].isEnum() && pt[4].isAssignableFrom(p.getClass())) {
                    Object swap = null;
                    for (Object c : pt[3].getEnumConstants()) {
                        if (((Enum<?>) c).name().equals("SWAP")) swap = c;
                    }
                    if (swap == null) continue;
                    m.invoke(mc.gameMode, containerId, menuSlot, button, swap, p);
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static void swapMsg(String text) {
        if (S("swap.msg") == 1) notifyPlayer(text);
    }

    private static void doItemSwap(Minecraft mc) {
        if (!itemSwap) return;
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null) return;

        ItemStack off = p.getOffhandItem();
        boolean wantTotem = !isTotem(off);
        int slot = findSwapSlot(p, wantTotem);
        if (slot < 0 && wantTotem && !isSphere(off)) {
            wantTotem = false;
            slot = findSwapSlot(p, false);
        }
        if (slot < 0) {
            swapMsg("Offhand Swap: " + (wantTotem ? "no totem" : "no sphere") + " in inventory");
            return;
        }

        int menuSlot = slot < 9 ? 36 + slot : slot;
        if (containerSwap(mc, p, menuSlot, 40)) {
            swapMsg("Offhand Swap -> " + (wantTotem ? "Totem" : "Sphere"));
        } else {
            notifyPlayer("Offhand Swap: inventory click method not found");
        }
    }

    private static void requestSwap() {
        doItemSwap(Minecraft.getInstance());
    }

    private static void toggleItemSwap() {
        itemSwap = !itemSwap;
        notifyPlayer("Offhand Swap -> " + onOff(itemSwap));
    }

    // ------------------------------------------------------------------ Quick Pearl

    private static int getSelectedSlot(LocalPlayer p) {
        Object inv = p.getInventory();
        try {
            return (Integer) inv.getClass().getMethod("getSelectedSlot").invoke(inv);
        } catch (Throwable ignored) {
        }
        try {
            return inv.getClass().getField("selected").getInt(inv);
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static void setSelectedSlot(LocalPlayer p, int slot) {
        if (slot < 0 || slot > 8) return;
        Object inv = p.getInventory();
        try {
            inv.getClass().getMethod("setSelectedSlot", int.class).invoke(inv, slot);
            return;
        } catch (Throwable ignored) {
        }
        try {
            inv.getClass().getField("selected").setInt(inv, slot);
        } catch (Throwable ignored) {
        }
    }

    private static void handlePearl(Minecraft mc, LocalPlayer player, boolean pressed) {
        if (pearlPhase == 1) {
            pearlWait--;
            if (pearlWait <= 0) {
                if (S("pearl.back") == 1 && pearlRestoreSlot >= 0) {
                    setSelectedSlot(player, pearlRestoreSlot);
                }
                pearlRestoreSlot = -1;
                pearlPhase = 0;
            }
            return;
        }
        if (!pressed) return;

        int slot = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (!st.isEmpty() && st.is(Items.ENDER_PEARL)) {
                slot = i;
                break;
            }
        }
        if (slot < 0) {
            long now = System.currentTimeMillis();
            if (S("pearl.msg") == 1 && now - lastPearlMsg > 1500) {
                lastPearlMsg = now;
                notifyPlayer("Quick Pearl: no ender pearl in hotbar");
            }
            return;
        }
        if (mc.gameMode == null) return;

        int current = getSelectedSlot(player);
        if (current != slot) {
            setSelectedSlot(player, slot);
        }
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);

        if (current != slot && current >= 0 && S("pearl.back") == 1) {
            pearlRestoreSlot = current;
            pearlWait = Math.max(1, S("pearl.delay"));
            pearlPhase = 1;
        }
    }

    private static void requestPearl() {
        pearlRequest = true;
    }

    private static void toggleClickPearl() {
        clickPearl = !clickPearl;
        pearlPhase = 0;
        pearlRestoreSlot = -1;
        notifyPlayer("Quick Pearl -> " + onOff(clickPearl));
    }

    // ------------------------------------------------------------------ Auto Attack

    private static String triggerModeName() {
        int mode = S("trigger.mode");
        if (mode == 0) return "Grim";
        if (mode == 1) return "Legit";
        return "SpookyTime";
    }

    private static void toggleTriggerBot() {
        triggerBot = !triggerBot;
        triggerLastClickMs = System.currentTimeMillis();
        triggerNextDelayMs = rollTriggerDelay(S("trigger.mode"));
        if (!triggerBot) {
            restoreTriggerSlot(Minecraft.getInstance().player, true);
        }
        notifyPlayer("Auto Attack [" + triggerModeName() + "] -> " + onOff(triggerBot));
    }

    private static void restoreTriggerSlot(LocalPlayer player, boolean force) {
        if (triggerRestoreSlot < 0) return;
        if (force || triggerRestoreTicks <= 0) {
            if (player != null) {
                setSelectedSlot(player, triggerRestoreSlot);
            }
            triggerRestoreSlot = -1;
            triggerRestoreTicks = 0;
        }
    }

    private static boolean isValidTriggerTarget(LocalPlayer player, Entity e) {
        if (!(e instanceof LivingEntity living)) return false;
        if (living == player || !living.isAlive() || living.isRemoved() || living.isSpectator()) return false;
        if (living.isInvisibleTo(player)) return false;
        if (living instanceof Player pl && (pl.isCreative() || pl.isSpectator())) return false;

        int mode = S("trigger.targets");
        if (mode == 0) return living instanceof Player;
        if (mode == 1) return living instanceof Player || !living.getType().getCategory().isFriendly();
        return true;
    }

    private static double effectiveTriggerRange(int bypassMode, double rawRange) {
        double clamped = Math.max(2.2D, Math.min(rawRange, 4.5D));
        if (bypassMode == 2) return Math.min(clamped, 3.15D);
        if (bypassMode == 0) return Math.min(clamped, 3.05D);
        return Math.min(clamped, 3.2D);
    }

    private static LivingEntity findTriggerTarget(Minecraft mc, LocalPlayer player, double maxDist) {
        Vec3 eyePos = player.getEyePosition(1.0F);
        Vec3 lookVec = player.getLookAngle();
        Vec3 endPos = eyePos.add(lookVec.scale(maxDist));
        AABB searchBox = player.getBoundingBox().expandTowards(lookVec.scale(maxDist)).inflate(0.95D);

        EntityHitResult hit = ProjectileUtil.getEntityHitResult(
            player,
            eyePos,
            endPos,
            searchBox,
            entity -> isValidTriggerTarget(player, entity),
            maxDist * maxDist
        );
        if (hit != null && hit.getEntity() instanceof LivingEntity living) {
            double distSq = eyePos.distanceToSqr(hit.getLocation());
            if (distSq <= maxDist * maxDist) {
                return living;
            }
        }
        return null;
    }

    private static boolean isSpaceHeld(Minecraft mc) {
        return rawKeyDown(mc, 32) || mc.options.keyJump.isDown();
    }

    private static int rollTriggerDelay(int bypassMode) {
        if (bypassMode == 0) return RNG.nextInt(235, 285);
        if (bypassMode == 1) return RNG.nextInt(250, 340);
        return RNG.nextInt(230, 275);
    }

    private static float requiredAttackStrength(int bypassMode) {
        if (bypassMode == 0) return 0.94F;
        if (bypassMode == 1) return 0.90F;
        return 0.92F;
    }

    private static boolean isTriggerCooldownReady(LocalPlayer player, int bypassMode) {
        long elapsed = System.currentTimeMillis() - triggerLastClickMs;
        if (elapsed < triggerNextDelayMs) return false;
        return player.getAttackStrengthScale(1.0F) >= requiredAttackStrength(bypassMode);
    }

    private static boolean hasTriggerMoveRestrictions(LocalPlayer player) {
        return player.hasEffect(MobEffects.BLINDNESS)
            || player.hasEffect(MobEffects.LEVITATION)
            || player.isInWater()
            || player.isInLava()
            || player.onClimbable()
            || player.isPassenger()
            || player.getAbilities().flying;
    }

    private static boolean canTriggerCrit(LocalPlayer player) {
        return !player.onGround() && player.fallDistance > 0.0F;
    }

    private static boolean hasDistancePredict(LocalPlayer player) {
        return !player.onGround() && player.fallDistance < 0.0001F;
    }

    private static void prepareTriggerSprint(Minecraft mc, LocalPlayer player, int bypassMode) {
        if (S("trigger.sprint") != 1) return;
        if (player.isSprinting()) {
            if (bypassMode != 1) {
                mc.options.keySprint.setDown(false);
            }
            player.setSprinting(false);
        }
    }

    private static boolean canTriggerAttackNow(Minecraft mc, LocalPlayer player, int bypassMode) {
        if (!isTriggerCooldownReady(player, bypassMode)) return false;
        if (S("trigger.space") == 1 && !isSpaceHeld(mc)) return false;

        boolean critsOnly = S("trigger.crits") == 1;
        boolean smartCrits = S("trigger.smart") == 1;
        boolean noRestrict = !hasTriggerMoveRestrictions(player);

        if (smartCrits && critsOnly) {
            return noRestrict ? (canTriggerCrit(player) || player.onGround()) : true;
        }
        if (critsOnly && noRestrict) {
            return canTriggerCrit(player);
        }
        return true;
    }

    private static int findHotbarAxe(LocalPlayer player) {
        for (int i = 0; i < 9; i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (!st.isEmpty() && st.is(ItemTags.AXES)) {
                return i;
            }
        }
        return -1;
    }

    private static void swingHand(LocalPlayer player, InteractionHand hand) {
        for (Method m : LivingEntity.class.getMethods()) {
            if (!m.getName().equals("swing")) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 1 && pt[0].isAssignableFrom(InteractionHand.class)) {
                try {
                    m.invoke(player, hand);
                    return;
                } catch (Throwable ignored) {
                }
            } else if (pt.length == 3 && pt[0].isAssignableFrom(InteractionHand.class) && pt[2] == boolean.class) {
                Object[] enumConsts = pt[1].isEnum() ? pt[1].getEnumConstants() : null;
                Object anim = (enumConsts != null && enumConsts.length > 0) ? enumConsts[0] : null;
                try {
                    m.invoke(player, hand, anim, true);
                    return;
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void handleTriggerBot(Minecraft mc, LocalPlayer player) {
        if (triggerRestoreTicks > 0) {
            triggerRestoreTicks--;
            if (triggerRestoreTicks == 0) {
                restoreTriggerSlot(player, true);
            }
        }

        if (!triggerBot || mc.gameMode == null || getCurrentScreen(mc) != null) return;
        if (S("trigger.using") == 1 && player.isUsingItem()) return;

        if (S("trigger.weapon") == 1) {
            ItemStack main = player.getMainHandItem();
            if (!main.is(ItemTags.SWORDS) && !main.is(ItemTags.AXES)) {
                return;
            }
        }

        int bypassMode = S("trigger.mode");
        double maxDist = effectiveTriggerRange(bypassMode, S("trigger.range"));

        if (bypassMode != 1) {
            double predictDist = Math.min(maxDist + 0.20D, 3.45D);
            if (findTriggerTarget(mc, player, predictDist) != null
                && (canTriggerAttackNow(mc, player, bypassMode) || hasDistancePredict(player))) {
                prepareTriggerSprint(mc, player, bypassMode);
            }
        }

        LivingEntity target = findTriggerTarget(mc, player, maxDist);
        if (target == null) return;

        if (bypassMode != 1 && (canTriggerAttackNow(mc, player, bypassMode) || hasDistancePredict(player))) {
            prepareTriggerSprint(mc, player, bypassMode);
        }

        boolean breakingShield = false;
        if (S("trigger.shield") == 1 && target.isBlocking()) {
            int axeSlot = findHotbarAxe(player);
            int curSlot = getSelectedSlot(player);
            if (axeSlot >= 0 && curSlot >= 0 && axeSlot != curSlot && triggerRestoreSlot < 0) {
                triggerRestoreSlot = curSlot;
                triggerRestoreTicks = 2;
                setSelectedSlot(player, axeSlot);
                return;
            } else if (player.getMainHandItem().is(ItemTags.AXES)) {
                breakingShield = true;
            }
        }

        if (!breakingShield && !canTriggerAttackNow(mc, player, bypassMode)) return;

        if (bypassMode != 1) {
            prepareTriggerSprint(mc, player, bypassMode);
        }

        triggerLastClickMs = System.currentTimeMillis();
        triggerNextDelayMs = rollTriggerDelay(bypassMode);
        mc.gameMode.attack(player, target);
        swingHand(player, InteractionHand.MAIN_HAND);
    }

    // ------------------------------------------------------------------ Camera & World Visuals

    private static Object nauseaHolder = null;
    private static boolean nauseaLooked = false;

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

    private static void clearHurt(LocalPlayer player) {
        try {
            Field f = LivingEntity.class.getField("hurtTime");
            f.setInt(player, 0);
        } catch (Throwable ignored) {
        }
    }

    private static void toggleRenderTweaks() {
        renderTweaks = !renderTweaks;
        notifyPlayer("Camera Tweaks -> " + onOff(renderTweaks));
    }

    private static void invokeFloat(Object o, String name, float v) {
        try {
            Method m = o.getClass().getMethod(name, float.class);
            m.invoke(o, v);
        } catch (Throwable ignored) {
        }
    }

    private static void setClientTime(Object level, long dayTime) {
        try {
            Method m = level.getClass().getMethod("setDayTime", long.class);
            m.invoke(level, dayTime);
            return;
        } catch (Throwable ignored) {
        }
        try {
            Method gt = level.getClass().getMethod("getGameTime");
            long game = (Long) gt.invoke(level);
            Method m = level.getClass().getMethod("setTimeFromServer", long.class, long.class, boolean.class);
            m.invoke(level, game, dayTime, false);
        } catch (Throwable ignored) {
        }
    }

    private static void applyWorld(Minecraft mc) {
        if (mc.level == null) return;
        Object level = mc.level;
        int t = S("world.time");
        if (t > 0 && t < TIME_VALUES.length) {
            setClientTime(level, TIME_VALUES[t]);
        }
        int w = S("world.weather");
        if (w > 0) {
            float rain = (w >= 2) ? 1.0f : 0.0f;
            float thunder = (w == 3) ? 1.0f : 0.0f;
            invokeFloat(level, "setRainLevel", rain);
            invokeFloat(level, "setThunderLevel", thunder);
        }
    }

    private static void toggleWorldTweaks() {
        worldTweaks = !worldTweaks;
        notifyPlayer("World Visuals -> " + onOff(worldTweaks));
    }

    // ------------------------------------------------------------------ оптимизация

    private static Object optionInstance(Minecraft mc, String name) {
        try {
            Method m = mc.options.getClass().getMethod(name);
            if (m.getParameterCount() == 0) return m.invoke(mc.options);
        } catch (Throwable ignored) {
        }
        return null;
    }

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
            setOption(mc, "renderDistance", S("perf.render"));
            setOption(mc, "simulationDistance", S("perf.sim"));
            setOption(mc, "entityDistanceScaling", 0.5);
            setOption(mc, "particles", null, "MINIMAL", "DECREASED");
            setOption(mc, "cloudStatus", null, "OFF");
            setOption(mc, "graphicsMode", null, "FAST");
            setOption(mc, "ambientOcclusion", false, "OFF", "NONE");
            setOption(mc, "entityShadows", false);
            setOption(mc, "biomeBlendRadius", 0);
            if (S("perf.fps") == 1) {
                setOption(mc, "framerateLimit", 260);
                setOption(mc, "enableVsync", false);
            }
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
        Minecraft mc = Minecraft.getInstance();
        if (performanceBoost) {
            savedOptions.clear();
            applyPerformance(mc, true);
            notifyPlayer("Performance -> ON (" + savedOptions.size() + " settings)");
        } else {
            applyPerformance(mc, false);
            notifyPlayer("Performance -> OFF");
        }
    }

    // ------------------------------------------------------------------ переключатели

    private static String onOff(boolean v) {
        return v ? "ON" : "OFF";
    }

    private static void notifyPlayer(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("[" + MOD_NAME + "] " + text));
        }
    }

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
            mc.options.fov().set(S("zoom.fov"));
        } else if (fovSaved) {
            mc.options.fov().set(savedFov);
            fovSaved = false;
        }
    }

    private static void toggleFullbright() {
        fullbright = !fullbright;
        applyFullbright(Minecraft.getInstance());
        notifyPlayer("Full Bright -> " + onOff(fullbright));
    }

    private static void toggleCustomHand() {
        Minecraft mc = Minecraft.getInstance();
        HumanoidArm next = mc.options.mainHand().get() == HumanoidArm.RIGHT
            ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        mc.options.mainHand().set(next);
        notifyPlayer("Hand Side -> " + (next == HumanoidArm.LEFT ? "LEFT" : "RIGHT"));
    }

    private static void toggleHitbox() {
        hitboxCustomizer = !hitboxCustomizer;
        notifyPlayer("Entity Box -> " + onOff(hitboxCustomizer));
    }

    private static void toggleZoom() {
        zoomEnabled = !zoomEnabled;
        applyZoom(Minecraft.getInstance());
        notifyPlayer("Camera Zoom -> " + onOff(zoomEnabled));
    }

    private static void toggleKeystrokes() {
        keystrokes = !keystrokes;
        notifyPlayer("Keystrokes -> " + onOff(keystrokes));
    }

    private static void toggleHudMaster() {
        hud = !hud;
        notifyPlayer("HUD Master -> " + onOff(hud));
    }

    private static void togglePills() {
        showPills = !showPills;
        notifyPlayer("FPS & Coords -> " + onOff(showPills));
    }

    private static void toggleCompass() {
        showCompass = !showCompass;
        notifyPlayer("Compass Bar -> " + onOff(showCompass));
    }

    private static void toggleModules() {
        showModules = !showModules;
        notifyPlayer("Active List -> " + onOff(showModules));
    }

    private static void toggleArmor() {
        showArmor = !showArmor;
        notifyPlayer("Armor & Hands -> " + onOff(showArmor));
    }

    private static void toggleTargetHud() {
        showTargetHud = !showTargetHud;
        notifyPlayer("Target Info -> " + onOff(showTargetHud));
    }

    private static void togglePotions() {
        showPotions = !showPotions;
        notifyPlayer("Effects HUD -> " + onOff(showPotions));
    }

    private static void resetHudOffsets() {
        for (int[] v : offsets.values()) {
            v[0] = 0;
            v[1] = 0;
        }
        saveOffsets();
        notifyPlayer("HUD layout reset");
    }

    private static void resetAllSettings() {
        for (Setting s : SETTINGS.values()) {
            s.value = s.def;
        }
        saveSettings();
        notifyPlayer("All options reset to defaults");
    }

    private static void disableAllVisuals() {
        Minecraft mc = Minecraft.getInstance();
        fullbright = false;
        hitboxCustomizer = false;
        zoomEnabled = false;
        renderTweaks = false;
        worldTweaks = false;
        triggerBot = false;
        restoreTriggerSlot(mc.player, true);
        applyZoom(mc);
        applyFullbright(mc);
        if (performanceBoost) {
            performanceBoost = false;
            applyPerformance(mc, false);
        }
        notifyPlayer("All visuals disabled");
    }

    private static void openBinds() {
        Minecraft mc = Minecraft.getInstance();
        openScreen(mc, new BindsScreen());
    }

    private static void openHudEditor() {
        Minecraft mc = Minecraft.getInstance();
        openScreen(mc, new HudMoveScreen());
    }

    private static void onSettingChanged(String feature) {
        saveSettings();
        if ("perf".equals(feature) && performanceBoost) {
            applyPerformance(Minecraft.getInstance(), true);
        }
    }

    private static void tick(Minecraft mc) {
        if (closeEditorNextTick) {
            closeEditorNextTick = false;
            Object cur = getCurrentScreen(mc);
            if (cur instanceof HudMoveScreen hs) {
                hs.onClose();
            }
        }

        while (menuKey.consumeClick()) {
            openMenuNextTick = true;
        }
        boolean ctrlDown = rawKeyDown(mc, InputConstants.KEY_LCONTROL);
        if (ctrlDown && !ctrlWas) {
            openBindsNextTick = true;
        }
        ctrlWas = ctrlDown;

        if (openMenuNextTick) {
            openMenuNextTick = false;
            if (mc.player != null && getCurrentScreen(mc) == null) {
                openScreen(mc, new ThunderMenuScreen());
            }
        }
        if (openBindsNextTick) {
            openBindsNextTick = false;
            if (mc.player != null && getCurrentScreen(mc) == null) {
                openBinds();
            }
        }

        applyZoom(mc);

        LocalPlayer player = mc.player;
        if (player == null) {
            restoreTriggerSlot(null, true);
            return;
        }

        pollBinds(mc);

        boolean fromBind = pearlRequest;
        pearlRequest = false;
        boolean pearlPressed = false;
        while (pearlKey.consumeClick()) {
            pearlPressed = true;
        }
        boolean middle = isMiddleDown(mc);
        if (middle && !middleWas && S("pearl.mouse") == 1 && getCurrentScreen(mc) == null) {
            pearlPressed = true;
        }
        middleWas = middle;
        boolean trigger = fromBind || (clickPearl && pearlPressed);
        if (trigger || pearlPhase == 1) {
            handlePearl(mc, player, trigger);
        }

        handleTriggerBot(mc, player);

        if (renderTweaks) {
            if (S("tweaks.fire") == 1) clearFireVisual(player);
            if (S("tweaks.nausea") == 1) clearNausea(player);
            if (S("tweaks.hurt") == 1) clearHurt(player);
        }
        if (worldTweaks) {
            applyWorld(mc);
        }

        double range = S("hitbox.range");
        LivingEntity closest = null;
        double closestDist = range;
        if (hitboxCustomizer && mc.level != null) {
            AABB area = player.getBoundingBox().inflate(range);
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

        updateKeys(mc);
        if (renderTweaks && S("tweaks.hurt") == 1) clearHurt(p);

        hudAlpha += ((hud ? 1.0 : 0.0) - hudAlpha) * 0.2;
        if (hudAlpha < 0.03) return;

        if (S("hitbox.3d") == 1) {
            drawTargetBox3D(g, mc, p, tickCounter);
        } else {
            drawTargetBox(g, mc, p, tickCounter);
        }
        if (showPills) drawStatusHud(g, mc, p);
        if (showCompass) drawCompassHud(g, mc, p);
        if (showModules) drawActiveModulesHud(g, mc);
        if (showArmor) drawEquipmentHud(g, mc, p);
        if (showTargetHud) drawTargetCardHud(g, mc);
        if (showPotions) drawEffectsHud(g, mc, p);
        if (keystrokes) drawKeystrokesHud(g, mc);
    }

    private static int[] off(String id) {
        return offsets.computeIfAbsent(id, k -> new int[] {0, 0});
    }

    private static void live(String id, int x, int y, int w, int h) {
        LIVE.put(id, new int[] {x, y, w, h});
        LIVE_AT.put(id, System.currentTimeMillis());
    }

    private static int[] liveRect(String id) {
        Long at = LIVE_AT.get(id);
        if (at == null || System.currentTimeMillis() - at > 600L) return null;
        return LIVE.get(id);
    }

    private static void frame(GuiGraphicsExtractor g, int l, int t, int r, int b, int th, int c) {
        g.fill(l, t, r, t + th, c);
        g.fill(l, b - th, r, b, c);
        g.fill(l, t, l + th, b, c);
        g.fill(r - th, t, r, b, c);
    }

    private static void cornerBrackets(GuiGraphicsExtractor g, int l, int t, int r, int b, int len, int th, int c) {
        g.fill(l, t, l + len, t + th, c);
        g.fill(l, t, l + th, t + len, c);
        g.fill(r - len, t, r, t + th, c);
        g.fill(r - th, t, r, t + len, c);
        g.fill(l, b - th, l + len, b, c);
        g.fill(l, b - len, l + th, b, c);
        g.fill(r - len, b - th, r, b, c);
        g.fill(r - th, b - len, r, b, c);
    }

    private static void drawTargetBox(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, DeltaTracker tickCounter) {
        boolean showBox = hitboxCustomizer && nearbyTarget != null && nearbyTarget.isAlive()
            && p.distanceTo(nearbyTarget) <= S("hitbox.range");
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
            int col = hitColor();
            int border = a((0xE0 << 24) | (col & 0xFFFFFF));
            int fill = a((0x28 << 24) | (col & 0xFFFFFF));
            int style = S("hitbox.style");
            if (style == 0) {
                g.fill(left, top, right, bottom, fill);
                frame(g, left - 1, top - 1, right + 1, bottom + 1, 2, border);
            } else if (style == 1) {
                frame(g, left - 1, top - 1, right + 1, bottom + 1, 2, border);
            } else {
                int len = Math.max(4, Math.min(side / 3, 12));
                cornerBrackets(g, left - 1, top - 1, right + 1, bottom + 1, len, 2, border);
            }
        } finally {
            extraAlpha = 1.0;
        }
    }

    private static final int[][] BOX_EDGES = {
        {0, 1}, {2, 3}, {4, 5}, {6, 7},
        {0, 2}, {1, 3}, {4, 6}, {5, 7},
        {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };

    private static float[] project(Matrix4f mvp, Vec3 camPos, double x, double y, double z, int sw, int sh) {
        Vector4f v = new Vector4f((float) (x - camPos.x), (float) (y - camPos.y), (float) (z - camPos.z), 1.0f);
        v.mul(mvp);
        if (v.w <= 0.001f) return null;
        float nx = v.x / v.w;
        float ny = v.y / v.w;
        return new float[] {(nx * 0.5f + 0.5f) * sw, (-ny * 0.5f + 0.5f) * sh};
    }

    private static void drawLine(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1,
                                 int th, double phase, int alpha, int solid) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        int steps = (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)));
        if (steps <= 0 || steps > 1500) return;
        int stride = steps > 600 ? 3 : (steps > 250 ? 2 : 1);
        int size = Math.max(th, stride);
        int half = size / 2;
        for (int i = 0; i <= steps; i += stride) {
            float t = (float) i / steps;
            int px = Math.round(x0 + dx * t);
            int py = Math.round(y0 + dy * t);
            int rgb;
            if (solid != 0) {
                rgb = solid & 0xFFFFFF;
            } else {
                double f = (t + phase) % 1.0;
                if (f < 0) f += 1.0;
                double tri = f < 0.5 ? f * 2.0 : (1.0 - f) * 2.0;
                rgb = lerpArgb(accA(), accB(), tri) & 0xFFFFFF;
            }
            g.fill(px - half, py - half, px - half + size, py - half + size, a((alpha << 24) | rgb));
        }
    }

    private static void drawTargetBox3D(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, DeltaTracker tickCounter) {
        boolean showBox = hitboxCustomizer && nearbyTarget != null && nearbyTarget.isAlive()
            && p.distanceTo(nearbyTarget) <= S("hitbox.range");
        boxAlpha += ((showBox ? 1.0 : 0.0) - boxAlpha) * 0.2;
        if (boxAlpha < 0.03 || nearbyTarget == null) return;

        float partial = tickCounter.getGameTimeDeltaPartialTick(true);
        double ex = nearbyTarget.xo + (nearbyTarget.getX() - nearbyTarget.xo) * partial;
        double ey = nearbyTarget.yo + (nearbyTarget.getY() - nearbyTarget.yo) * partial;
        double ez = nearbyTarget.zo + (nearbyTarget.getZ() - nearbyTarget.zo) * partial;

        double grow = 0.82 + 0.18 * boxAlpha;
        double hw = (nearbyTarget.getBbWidth() * 0.5 + 0.1) * grow;
        double fullH = nearbyTarget.getBbHeight() + 0.1;
        double halfH = fullH / 2.0 * grow;
        double cyc = ey + fullH / 2.0;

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
        if (S("hitbox.style") == 3) {
            drawTargetMarker(g, mc, ex, ey, ez, fullH, mvp, camPos, sw, sh);
            return;
        }
        float[][] pts = new float[8][];
        for (int i = 0; i < 8; i++) {
            double wx = ex + ((i & 1) != 0 ? hw : -hw);
            double wy = cyc + ((i & 2) != 0 ? halfH : -halfH);
            double wz = ez + ((i & 4) != 0 ? hw : -hw);
            pts[i] = project(mvp, camPos, wx, wy, wz, sw, sh);
        }

        int style = S("hitbox.style");
        int solid = S("hitbox.color") == 0 ? 0 : hitColor();
        double time = System.currentTimeMillis() / 1000.0 * (S("hitbox.anim") * 0.4);

        extraAlpha = boxAlpha;
        try {
            for (int k = 0; k < BOX_EDGES.length; k++) {
                float[] pa = pts[BOX_EDGES[k][0]];
                float[] pb = pts[BOX_EDGES[k][1]];
                if (pa == null || pb == null) continue;
                double phase = time * 0.5 + k * 0.07;
                if (style == 2) {
                    drawLine(g, pa[0], pa[1], pa[0] + (pb[0] - pa[0]) * 0.28f, pa[1] + (pb[1] - pa[1]) * 0.28f,
                        2, phase, 0xE8, solid);
                    drawLine(g, pb[0], pb[1], pb[0] + (pa[0] - pb[0]) * 0.28f, pb[1] + (pa[1] - pb[1]) * 0.28f,
                        2, phase, 0xE8, solid);
                } else {
                    drawLine(g, pa[0], pa[1], pb[0], pb[1], 2, phase, 0xE0, solid);
                }
            }

            if (style == 0) {
                double f = 0.5 + 0.5 * Math.sin(time * 1.8);
                double[][] corn = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
                for (int ring = 0; ring < 2; ring++) {
                    double ff = ring == 0 ? f : 1.0 - f;
                    double wy = cyc - halfH + 2.0 * halfH * ff;
                    float[][] rp = new float[4][];
                    for (int c = 0; c < 4; c++) {
                        rp[c] = project(mvp, camPos, ex + corn[c][0] * hw, wy, ez + corn[c][1] * hw, sw, sh);
                    }
                    for (int c = 0; c < 4; c++) {
                        float[] pa = rp[c];
                        float[] pb = rp[(c + 1) % 4];
                        if (pa == null || pb == null) continue;
                        drawLine(g, pa[0], pa[1], pb[0], pb[1], 1, time + ring * 0.5, 0x90, solid);
                    }
                }
                for (int i = 0; i < 8; i++) {
                    float[] cp = pts[i];
                    if (cp == null) continue;
                    int dx = Math.round(cp[0]);
                    int dy = Math.round(cp[1]);
                    g.fill(dx - 2, dy - 2, dx + 2, dy + 2, a(0xFFFFFFFF));
                }
            }
        } finally {
            extraAlpha = 1.0;
        }
    }

    private static float[] rotPt(float lx, float ly, float cs, float sn, float cx, float cy) {
        return new float[] {cx + lx * cs - ly * sn, cy + lx * sn + ly * cs};
    }

    private static void drawTargetMarker(GuiGraphicsExtractor g, Minecraft mc, double ex, double ey, double ez,
                                         double fullH, Matrix4f mvp, Vec3 camPos, int sw, int sh) {
        float[] c = project(mvp, camPos, ex, ey + fullH * 0.55, ez, sw, sh);
        float[] top = project(mvp, camPos, ex, ey + fullH, ez, sw, sh);
        float[] bot = project(mvp, camPos, ex, ey, ez, sw, sh);
        if (c == null || top == null || bot == null) return;

        float projH = Math.abs(bot[1] - top[1]);
        float scale = (float) (0.75 + 0.25 * boxAlpha);
        float r = Math.max(12f, Math.min(54f, projH * 0.26f)) * scale;

        double speed = S("hitbox.anim") * 0.4;
        double time = System.currentTimeMillis() / 1000.0;
        float ang = S("hitbox.spin") == 1 ? (float) (time * speed * 0.6) : 0f;
        float cs = (float) Math.cos(ang);
        float sn = (float) Math.sin(ang);
        float cx = c[0];
        float cy = c[1];
        float breathe = (float) (0.5 + 0.5 * Math.sin(time * (1.5 + speed)));
        float gap = r * (0.16f + 0.24f * breathe);
        float arm = r * 0.40f;

        boolean themed = S("hitbox.color") == 0;
        int chevCol = (themed ? pulse(0) : hitColor()) & 0xFFFFFF;
        int diaCol = themed ? 0xFFFFFF : chevCol;

        extraAlpha = boxAlpha;
        try {
            float[][] dv = {{0f, -r}, {r, 0f}, {0f, r}, {-r, 0f}};
            for (int i = 0; i < 4; i++) {
                float[] pa = rotPt(dv[i][0], dv[i][1], cs, sn, cx, cy);
                float[] pb = rotPt(dv[(i + 1) % 4][0], dv[(i + 1) % 4][1], cs, sn, cx, cy);
                drawLine(g, pa[0], pa[1], pb[0], pb[1], 2, 0.0, 0xE6, diaCol);
            }

            float[][] dirs = {{0f, -1f}, {1f, 0f}, {0f, 1f}, {-1f, 0f}};
            for (int i = 0; i < 4; i++) {
                float ux = dirs[i][0];
                float uy = dirs[i][1];
                float px = -uy;
                float py = ux;
                float tx = ux * (r + gap);
                float ty = uy * (r + gap);
                float[] tip = rotPt(tx, ty, cs, sn, cx, cy);
                float[] a1 = rotPt(tx + ux * arm + px * arm, ty + uy * arm + py * arm, cs, sn, cx, cy);
                float[] a2 = rotPt(tx + ux * arm - px * arm, ty + uy * arm - py * arm, cs, sn, cx, cy);
                drawLine(g, tip[0], tip[1], a1[0], a1[1], 2, 0.0, 0xF0, chevCol);
                drawLine(g, tip[0], tip[1], a2[0], a2[1], 2, 0.0, 0xF0, chevCol);
            }
        } finally {
            extraAlpha = 1.0;
        }
    }

    // 1. Статус-HUD с молнией Thunder Visual
    private static void drawStatusHud(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        Font font = mc.font;
        int fps = mc.getFps();
        int ping = 0;
        var conn = mc.getConnection();
        if (conn != null) {
            var info = conn.getPlayerInfo(p.getUUID());
            if (info != null) ping = info.getLatency();
        }
        int pingColor = ping < 60 ? GREEN : (ping < 150 ? YELLOW : RED);
        int fpsColor = fps >= 90 ? WHITE : (fps >= 45 ? YELLOW : RED);

        int[] o = off("pills");
        int x1 = 7 + o[0];
        int y1 = 7 + o[1];
        int x2 = 7 + o[0];
        int y2 = 27 + o[1];

        int w1 = drawStatusCard(g, font, x1, y1, true,
            new String[] {"Thunder", fps + " FPS", ping + " ms"},
            new int[] {pulse(0), fpsColor, pingColor});

        LocalTime now = LocalTime.now();
        String coords = String.format(Locale.ROOT, "%.0f, %.0f, %.0f", p.getX(), p.getY(), p.getZ());
        int w2 = drawStatusCard(g, font, x2, y2, false,
            new String[] {
                coords,
                shortDir(p.getDirection().getName()),
                String.format(Locale.ROOT, "%02d:%02d", now.getHour(), now.getMinute())
            },
            new int[] {WHITE, pulse(1), GRAY});

        live("pills", x1, y1, Math.max(w1, w2), (y2 + 17) - y1);
    }

    private static String shortDir(String dir) {
        if (dir == null) return "";
        switch (dir.toLowerCase(Locale.ROOT)) {
            case "north": return "N";
            case "south": return "S";
            case "east": return "E";
            case "west": return "W";
            default: return capitalize(dir);
        }
    }

    private static int drawStatusCard(GuiGraphicsExtractor g, Font font, int x, int y, boolean bolt,
                                      String[] parts, int[] colors) {
        int h = 17;
        int padX = 6;
        int gap = 5;
        int iconBox = 11;

        int w = padX * 2 + iconBox + gap;
        for (int i = 0; i < parts.length; i++) {
            w += font.width(parts[i]);
            if (i < parts.length - 1) w += gap + 1 + gap;
        }

        cardSurface(g, x, y, w, h, 6, glassBaseAlpha(), bolt, true);

        int cx = x + padX;
        int iy = y + (h - 12) / 2;
        if (bolt) {
            drawLightningIcon(g, cx, iy, a(pulse(0)));
        } else {
            drawNavIcon(g, 1, cx, iy, a(WHITE), a(pulse(0)));
        }
        cx += iconBox + gap;

        int ty = centeredY(y, h, font);
        for (int i = 0; i < parts.length; i++) {
            drawText(g, font, parts[i], cx, ty, a(colors[i]), true);
            cx += font.width(parts[i]);
            if (i < parts.length - 1) {
                cx += gap;
                g.fill(cx, y + 4, cx + 1, y + h - 4, a(0x38FFFFFF));
                cx += 1 + gap;
            }
        }
        return w;
    }

    // 2. HUD компаса
    private static void drawCompassHud(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        Font font = mc.font;
        int[] o = off("compass");
        int cx = mc.getWindow().getGuiScaledWidth() / 2 + o[0];
        int w = S("compass.width");
        int h = 21;
        int x = cx - w / 2;
        int y = 7 + o[1];

        live("compass", x, y, w, h);
        cardSurface(g, x, y, w, h, 7, glassBaseAlpha(), false, true);

        double heading = (((double) p.getYRot() + 180.0) % 360.0 + 360.0) % 360.0;
        String degLabel = (int) Math.round(heading) + "\u00B0";
        drawText(g, font, degLabel, cx - font.width(degLabel) / 2, y + 2, a(GRAY), true);

        double maxAngle = 68.0;
        double ppd = (w / 2.0 - 10) / maxAngle;
        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

        for (int deg = 0; deg < 360; deg += 15) {
            if (deg % 45 == 0) continue;
            double delta = ((deg - heading + 540.0) % 360.0) - 180.0;
            if (Math.abs(delta) > maxAngle) continue;
            int tx = cx + (int) (delta * ppd);
            g.fill(tx, y + 11, tx + 1, y + 14, a(0x55FFFFFF));
        }

        for (int i = 0; i < names.length; i++) {
            double delta = ((i * 45.0 - heading + 540.0) % 360.0) - 180.0;
            if (Math.abs(delta) > maxAngle) continue;
            int tx = cx + (int) (delta * ppd);
            String name = names[i];
            int col = name.equals("N") ? RED : (name.length() == 1 ? WHITE : GRAY);
            if (Math.abs(delta) < 6) col = pulse(0);
            drawText(g, font, name, tx - font.width(name) / 2, y + 10, a(col), true);
        }

        g.fill(cx, y + h - 3, cx + 1, y + h - 1, a(pulse(0)));
    }

    // 3. HUD активных модулей
    private static void drawActiveModulesHud(GuiGraphicsExtractor g, Minecraft mc) {
        Font font = mc.font;
        List<String> list = new ArrayList<>();
        if (triggerBot) list.add("Auto Attack [" + triggerModeName() + "]");
        if (hitboxCustomizer) list.add("Entity Box");
        if (fullbright) list.add("Full Bright");
        if (zoomEnabled) list.add("Camera Zoom");
        if (performanceBoost) list.add("Performance");
        if (renderTweaks) list.add("Camera Tweaks");
        if (worldTweaks) list.add("World Visuals");
        if (clickPearl) list.add("Quick Pearl");
        list.add(mc.options.mainHand().get() == HumanoidArm.LEFT ? "Hand: Left" : "Hand: Right");
        list.sort((s1, s2) -> Integer.compare(font.width(s2), font.width(s1)));

        int[] o = off("modules");
        int screenW = mc.getWindow().getGuiScaledWidth();
        int y = 7 + o[1];
        int startY = y;
        int maxW = 0;

        for (int i = 0; i < list.size(); i++) {
            String s = list.get(i);
            int w = font.width(s) + 14;
            maxW = Math.max(maxW, w);
            int x = screenW - 7 - w + o[0];
            cardSurface(g, x, y, w, 14, 5, glassBaseAlpha(), false, true);
            g.fill(x + w - 3, y + 3, x + w - 1, y + 11, a(pulse(i * 0.9)));
            drawText(g, font, s, x + 6, centeredY(y, 14, font), a(WHITE), true);
            y += 16;
        }
        live("modules", screenW - 7 - maxW + o[0], startY, maxW, Math.max(14, y - 2 - startY));
    }

    // 4. HUD брони и рук
    private static void drawEquipmentHud(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        Font font = mc.font;
        ItemStack[] stacks = {
            p.getItemBySlot(EquipmentSlot.HEAD),
            p.getItemBySlot(EquipmentSlot.CHEST),
            p.getItemBySlot(EquipmentSlot.LEGS),
            p.getItemBySlot(EquipmentSlot.FEET),
            p.getMainHandItem(),
            p.getOffhandItem()
        };

        List<ItemStack> shown = new ArrayList<>();
        for (ItemStack s : stacks) {
            if (!s.isEmpty() && (s.isDamageableItem() || s.is(Items.TOTEM_OF_UNDYING))) {
                shown.add(s);
            }
        }
        if (shown.isEmpty()) return;

        int slotW = 24;
        int gap = 4;
        int pad = 6;
        int w = pad * 2 + shown.size() * slotW + (shown.size() - 1) * gap;
        int h = 30;
        int[] o = off("armor");
        int x = mc.getWindow().getGuiScaledWidth() - w - 7 + o[0];
        int y = mc.getWindow().getGuiScaledHeight() - h - 7 + o[1];

        live("armor", x, y, w, h);
        cardSurface(g, x, y, w, h, 7, glassBaseAlpha(), false, true);

        for (int i = 0; i < shown.size(); i++) {
            ItemStack s = shown.get(i);
            int sx = x + pad + i * (slotW + gap);
            int sy = y + 3;

            roundRect(g, sx, sy, slotW, 24, 4, a(0x18FFFFFF));
            g.item(s, sx + 4, sy + 1);

            if (s.isDamageableItem()) {
                int max = Math.max(1, s.getMaxDamage());
                int left = Math.max(0, max - s.getDamageValue());
                int pct = (int) Math.round(100.0 * left / max);
                int color = pct > 50 ? GREEN : (pct > 25 ? YELLOW : RED);

                int bx = sx + 3;
                int bw = slotW - 6;
                int by = sy + 19;
                g.fill(bx, by, bx + bw, by + 2, a(0x40FFFFFF));
                g.fill(bx, by, bx + Math.max(1, bw * pct / 100), by + 2, a(color));
            } else {
                String cnt = String.valueOf(s.getCount());
                drawText(g, font, cnt, sx + slotW - 2 - font.width(cnt), sy + 13, a(WHITE), true);
            }
        }
    }

    // 5. Target Card
    private static Method faceMethod = null;
    private static boolean faceLooked = false;

    private static void lookFace() {
        faceLooked = true;
        String[] classes = {
            "net.minecraft.client.gui.PlayerFaceRenderer",
            "net.minecraft.client.gui.PlayerFaceExtractor",
            "net.minecraft.client.renderer.PlayerFaceRenderer"
        };
        for (String cn : classes) {
            try {
                Class<?> c = Class.forName(cn);
                for (Method m : c.getMethods()) {
                    Class<?>[] pt = m.getParameterTypes();
                    if (!Modifier.isStatic(m.getModifiers())) continue;
                    if (pt.length != 5 && pt.length != 6) continue;
                    if (!pt[0].isAssignableFrom(GuiGraphicsExtractor.class)) continue;
                    if (!pt[1].getSimpleName().equals("PlayerSkin")) continue;
                    if (pt[2] != int.class || pt[3] != int.class || pt[4] != int.class) continue;
                    if (pt.length == 6 && pt[5] != int.class) continue;
                    faceMethod = m;
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean drawFace(GuiGraphicsExtractor g, LivingEntity e, int x, int y, int size) {
        if (!faceLooked) lookFace();
        if (faceMethod == null) return false;
        try {
            Object skin = call0(e, "getSkin");
            if (skin == null) return false;
            if (faceMethod.getParameterCount() == 6) {
                faceMethod.invoke(null, g, skin, x, y, size, 0xFFFFFFFF);
            } else {
                faceMethod.invoke(null, g, skin, x, y, size);
            }
            return true;
        } catch (Throwable t) {
            faceMethod = null;
            return false;
        }
    }

    private static void drawTargetCardHud(GuiGraphicsExtractor g, Minecraft mc) {
        long since = System.currentTimeMillis() - targetSeenAt;
        boolean show = targetEntity != null && targetEntity.isAlive() && since < S("target.hold") * 1000L;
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
        shownHealth += (hp - shownHealth) * 0.12;
        double realFrac = Math.max(0.0, Math.min(1.0, hp / max));
        double trailFrac = Math.max(realFrac, Math.min(1.0, shownHealth / max));

        String name = e.getName().getString();
        String hpText = String.format(Locale.ROOT, "%.1f HP", hp);
        String pct = (int) Math.round(realFrac * 100.0) + "%";
        int hpColor = realFrac > 0.5 ? GREEN : (realFrac > 0.25 ? YELLOW : RED);

        int w = Math.max(142, 44 + Math.max(font.width(name), font.width(hpText) + 10 + font.width(pct)) + 8);
        int h = 42;
        int[] o = off("target");
        int x = mc.getWindow().getGuiScaledWidth() / 2 + 16 + o[0];
        int y = mc.getWindow().getGuiScaledHeight() / 2 + 16 + o[1];

        extraAlpha = targetAlpha;
        try {
            int accent = pulse(0);
            cardSurface(g, x, y, w, h, 8, glassBaseAlpha(), true, true);

            int hs = 30;
            int hx = x + 6;
            int hy = y + 6;
            roundRect(g, hx - 1, hy - 1, hs + 2, hs + 2, 5, a((0xAA << 24) | (accent & 0xFFFFFF)));
            boolean face = drawFace(g, e, hx, hy, hs);
            if (face) {
                int fade = (int) ((1.0 - targetAlpha) * 255.0);
                if (fade > 4) {
                    g.fill(hx, hy, hx + hs, hy + hs, (fade << 24) | 0x0F131C);
                }
            } else {
                roundRect(g, hx, hy, hs, hs, 5, a(0x881A202E));
                String letter = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
                drawText(g, font, letter, hx + (hs - font.width(letter)) / 2, centeredY(hy, hs, font), a(accent), true);
            }

            int tx = x + 42;
            drawText(g, font, name, tx, y + 6, a(WHITE), true);
            drawText(g, font, hpText, tx, y + 18, a(GRAY), true);
            drawText(g, font, pct, x + w - 8 - font.width(pct), y + 18, a(hpColor), true);

            int bx = tx;
            int bw = w - 42 - 8;
            int bh = 5;
            int by = y + 31;
            roundRect(g, bx, by, bw, bh, 2, a(0x38FFFFFF));
            int trailW = (int) (bw * trailFrac);
            int fillW = (int) (bw * realFrac);
            if (realFrac > 0.0 && fillW < 2) fillW = 2;
            if (trailW > fillW) {
                g.fill(bx + fillW, by, bx + trailW, by + bh, a(0xAAF87171));
            }
            for (int i = 0; i < fillW; i++) {
                double t = bw <= 1 ? 0.0 : (double) i / (bw - 1);
                g.fill(bx + i, by, bx + i + 1, by + bh, a(lerpArgb(accA(), accB(), t)));
            }
        } finally {
            extraAlpha = 1.0;
        }
    }

    // 6. Effects HUD
    private static final class PotionEntry {
        String name = "Effect";
        String path = null;
        int amplifier = 0;
        int ticks = 0;
        boolean infinite = false;
        int kind = 0;
    }

    private static Method potionBlit = null;
    private static Object potionPipeline = null;
    private static boolean potionBlitLooked = false;

    private static Object call0(Object target, String name) {
        if (target == null) return null;
        try {
            Method m = target.getClass().getMethod(name);
            try {
                m.setAccessible(true);
            } catch (Throwable ignored) {
            }
            return m.invoke(target);
        } catch (Throwable t) {
            return null;
        }
    }

    private static List<PotionEntry> collectPotions(LocalPlayer p) {
        List<PotionEntry> out = new ArrayList<>();
        try {
            Object col = call0(p, "getActiveEffects");
            if (!(col instanceof Collection<?> c)) return out;
            for (Object inst : c) {
                PotionEntry e = new PotionEntry();
                Object amp = call0(inst, "getAmplifier");
                Object dur = call0(inst, "getDuration");
                Object inf = call0(inst, "isInfiniteDuration");
                if (amp instanceof Number an) e.amplifier = an.intValue();
                if (dur instanceof Number dn) e.ticks = dn.intValue();
                e.infinite = Boolean.TRUE.equals(inf) || e.ticks < 0;

                Object holder = call0(inst, "getEffect");
                Object effect = call0(holder, "value");
                e.path = potionPath(holder, effect);
                e.name = potionName(effect, e.path);
                e.kind = potionKind(effect);
                out.add(e);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String potionPath(Object holder, Object effect) {
        try {
            Object keyOpt = call0(holder, "unwrapKey");
            if (keyOpt instanceof Optional<?> opt && opt.isPresent()) {
                Object key = opt.get();
                String fallback = null;
                for (Method m : key.getClass().getMethods()) {
                    if (m.getParameterCount() != 0 || m.getReturnType() != Identifier.class) continue;
                    Object id = m.invoke(key);
                    if (id == null) continue;
                    String s = id.toString();
                    int i = s.indexOf(':');
                    String path = i >= 0 ? s.substring(i + 1) : s;
                    if (m.getName().equals("identifier") || m.getName().equals("location")) return path;
                    if (!path.equals("mob_effect")) fallback = path;
                }
                if (fallback != null) return fallback;
            }
        } catch (Throwable ignored) {
        }
        try {
            Object desc = call0(effect, "getDescriptionId");
            if (desc != null) {
                String s = desc.toString();
                int i = s.lastIndexOf('.');
                return i >= 0 ? s.substring(i + 1) : s;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String potionName(Object effect, String path) {
        Object display = call0(effect, "getDisplayName");
        if (display != null) {
            Object str = call0(display, "getString");
            if (str != null && !str.toString().isEmpty()) return str.toString();
        }
        if (path != null && !path.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String part : path.split("_")) {
                if (part.isEmpty()) continue;
                if (sb.length() > 0) sb.append(' ');
                sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
            if (sb.length() > 0) return sb.toString();
        }
        return "Effect";
    }

    private static int potionKind(Object effect) {
        try {
            Object cat = call0(effect, "getCategory");
            if (cat instanceof Enum<?> en) {
                String n = en.name();
                if (n.contains("HARM")) return 1;
                if (n.contains("NEUTRAL")) return 2;
                return 0;
            }
            Object ben = call0(effect, "isBeneficial");
            if (ben instanceof Boolean b) return b ? 0 : 1;
        } catch (Throwable ignored) {
        }
        return 2;
    }

    private static String roman(int n) {
        String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return n >= 1 && n <= 10 ? r[n] : String.valueOf(n);
    }

    private static String fmtPotion(PotionEntry e) {
        if (e.infinite) return "inf";
        int s = (e.ticks + 19) / 20;
        if (s >= 3600) return (s / 3600) + "h" + ((s % 3600) / 60) + "m";
        if (s >= 60) return (s / 60) + "m" + (s % 60) + "s";
        return s + "s";
    }

    private static void lookPotionBlit() {
        potionBlitLooked = true;
        try {
            for (Method m : GuiGraphicsExtractor.class.getMethods()) {
                if (!m.getName().toLowerCase(Locale.ROOT).contains("sprite")) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length != 6 && pt.length != 7) continue;
                if (pt[1] != Identifier.class) continue;
                if (pt[2] != int.class || pt[3] != int.class || pt[4] != int.class || pt[5] != int.class) continue;
                if (pt.length == 7 && pt[6] != int.class) continue;
                potionBlit = m;
                break;
            }
            if (potionBlit != null) {
                Class<?> rp = Class.forName("net.minecraft.client.renderer.RenderPipelines");
                potionPipeline = rp.getField("GUI_TEXTURED").get(null);
            }
        } catch (Throwable t) {
            potionBlit = null;
            potionPipeline = null;
        }
        if (potionPipeline == null) potionBlit = null;
    }

    private static boolean drawEffectSprite(GuiGraphicsExtractor g, String path, int x, int y, int size) {
        if (!potionBlitLooked) lookPotionBlit();
        if (potionBlit == null || potionPipeline == null || path == null) return false;
        try {
            Identifier id = Identifier.fromNamespaceAndPath("minecraft", "mob_effect/" + path);
            if (potionBlit.getParameterCount() == 7) {
                potionBlit.invoke(g, potionPipeline, id, x, y, size, size, a(0xFFFFFFFF));
            } else {
                potionBlit.invoke(g, potionPipeline, id, x, y, size, size);
            }
            return true;
        } catch (Throwable t) {
            potionBlit = null;
            return false;
        }
    }

    private static int[] potionsBase(int w, int h, int sw, int sh) {
        int pos = S("potions.pos");
        if (pos == 0) return new int[] {7, 48};
        if (pos == 2) return new int[] {7, sh - h - 7};
        return new int[] {sw - w - 7, (sh - h) / 2};
    }

    private static void drawEffectsHud(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        List<PotionEntry> list = collectPotions(p);
        if (list.isEmpty()) return;

        if (S("potions.sort") == 1) {
            list.sort(Comparator.comparing((PotionEntry e) -> e.name));
        } else {
            list.sort(Comparator.comparingInt((PotionEntry e) -> e.infinite ? Integer.MAX_VALUE : e.ticks));
        }
        int maxRows = S("potions.max");
        if (list.size() > maxRows) list = new ArrayList<>(list.subList(0, maxRows));

        boolean icons = S("potions.icons") == 1;
        boolean warn = S("potions.warn") == 1;
        Font font = mc.font;
        int n = list.size();
        String[] names = new String[n];
        String[] times = new String[n];
        int nameW = font.width("Effects");
        int timeW = 0;
        for (int i = 0; i < n; i++) {
            PotionEntry e = list.get(i);
            int level = e.amplifier + 1;
            names[i] = level > 1 ? e.name + " " + roman(level) : e.name;
            times[i] = fmtPotion(e);
            nameW = Math.max(nameW, font.width(names[i]));
            timeW = Math.max(timeW, font.width(times[i]));
        }

        int iconW = icons ? 11 + 5 : 0;
        int w = Math.max(106, 8 + iconW + nameW + 12 + timeW + 8);
        int rowH = 14;
        int h = 6 + 12 + 4 + n * rowH + 3;

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int[] base = potionsBase(w, h, sw, sh);
        int[] o = off("potions");
        int x = base[0] + o[0];
        int y = base[1] + o[1];

        live("potions", x, y, w, h);
        cardSurface(g, x, y, w, h, 7, glassBaseAlpha(), false, true);

        int accent = pulse(0);
        drawText(g, font, "Effects", x + 8, y + 6, a(WHITE), true);
        g.fill(x + 8, y + 18, x + w - 8, y + 19, a(0x38FFFFFF));

        int ry = y + 22;
        for (int i = 0; i < n; i++) {
            PotionEntry e = list.get(i);
            int rowY = ry + i * rowH;

            if (icons) {
                boolean ok = drawEffectSprite(g, e.path, x + 8, rowY, 11);
                if (!ok) {
                    int col = e.kind == 1 ? RED : (e.kind == 2 ? GRAY : accent);
                    roundRect(g, x + 8, rowY, 11, 11, 3, a(col));
                    String letter = e.name.isEmpty() ? "?" : e.name.substring(0, 1).toUpperCase(Locale.ROOT);
                    drawText(g, font, letter, x + 13 - font.width(letter) / 2, rowY + 2, a(DARK), false);
                }
            }

            drawText(g, font, names[i], x + 8 + iconW, rowY + 2, a(WHITE), true);

            boolean low = warn && !e.infinite && e.ticks < 200;
            int tc = low ? RED : GRAY;
            drawText(g, font, times[i], x + w - 8 - font.width(times[i]), rowY + 2, a(tc), true);
        }
    }

    // 7. Keystrokes HUD
    private static void updateKeys(Minecraft mc) {
        if (!keyMapsLoaded) {
            keyMapsLoaded = true;
            for (int i = 0; i < KEY_NAMES.length; i++) {
                try {
                    Field f = mc.options.getClass().getField(KEY_NAMES[i]);
                    keyMaps[i] = (KeyMapping) f.get(mc.options);
                } catch (Throwable ignored) {
                    keyMaps[i] = null;
                }
            }
        }
        long now = System.currentTimeMillis();
        for (int i = 0; i < KEY_NAMES.length; i++) {
            KeyMapping km = keyMaps[i];
            boolean down = km != null && km.isDown();
            keyAmt[i] += ((down ? 1.0f : 0.0f) - keyAmt[i]) * 0.4f;
            if (down && !keyWas[i]) {
                if (i == 5) LEFT_CLICKS.addLast(now);
                else if (i == 6) RIGHT_CLICKS.addLast(now);
            }
            keyWas[i] = down;
        }
        while (!LEFT_CLICKS.isEmpty() && now - LEFT_CLICKS.peekFirst() > 1000L) LEFT_CLICKS.pollFirst();
        while (!RIGHT_CLICKS.isEmpty() && now - RIGHT_CLICKS.peekFirst() > 1000L) RIGHT_CLICKS.pollFirst();
    }

    private static void drawKeyCap(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                                   String label, float amt) {
        int baseA = glassBaseAlpha();
        int dynA = Math.min(220, baseA + (int) (amt * 95));
        cardSurface(g, x, y, w, h, 5, dynA, amt > 0.35f, true);
        if (amt > 0.04f) {
            int glow = withAlpha(accA(), (int) (amt * 80));
            roundRect(g, x + 1, y + 1, w - 2, h - 2, 4, a(glow));
        }
        int textCol = lerpArgb(WHITE, accB(), amt * 0.55);
        if (label.isEmpty()) {
            int bw = w / 3;
            g.fill(x + (w - bw) / 2, y + h / 2, x + (w + bw) / 2, y + h / 2 + 1, a(textCol));
        } else {
            drawText(g, font, label, x + (w - font.width(label)) / 2, centeredY(y, h, font), a(textCol), true);
        }
    }

    private static int[] keysSize() {
        int k = 16 + 3 * Math.max(1, Math.min(3, S("keys.size")));
        int gap = 2;
        int totalW = k * 3 + gap * 2;
        boolean mouse = S("keys.mouse") == 1;
        int mouseH = (int) (k * 0.78);
        int spaceH = (int) (k * 0.52);
        int totalH = k * 2 + gap + (mouse ? gap + mouseH : 0) + gap + spaceH;
        return new int[] {totalW, totalH, k, gap, mouseH, spaceH};
    }

    private static int[] keysBase(int totalW, int totalH, int sw, int sh) {
        int pos = S("keys.pos");
        int x0 = pos == 1 ? sw - totalW - 7 : 7;
        int y0 = pos == 2 ? sh - totalH - 7 : (sh - totalH) / 2 + 24;
        return new int[] {x0, y0};
    }

    private static void drawKeystrokesHud(GuiGraphicsExtractor g, Minecraft mc) {
        Font font = mc.font;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        int[] sz = keysSize();
        int totalW = sz[0];
        int totalH = sz[1];
        int k = sz[2];
        int gap = sz[3];
        int mouseH = sz[4];
        int spaceH = sz[5];
        boolean mouse = S("keys.mouse") == 1;
        boolean showCps = S("keys.cps") == 1;

        int[] base = keysBase(totalW, totalH, sw, sh);
        int[] o = off("keys");
        int x0 = base[0] + o[0];
        int y0 = base[1] + o[1];

        live("keys", x0, y0, totalW, totalH);

        drawKeyCap(g, font, x0 + k + gap, y0, k, k, "W", keyAmt[0]);
        int y1 = y0 + k + gap;
        drawKeyCap(g, font, x0, y1, k, k, "A", keyAmt[1]);
        drawKeyCap(g, font, x0 + k + gap, y1, k, k, "S", keyAmt[2]);
        drawKeyCap(g, font, x0 + 2 * (k + gap), y1, k, k, "D", keyAmt[3]);

        int y = y1 + k + gap;
        if (mouse) {
            int w = (totalW - gap) / 2;
            String l = showCps ? "LMB " + LEFT_CLICKS.size() : "LMB";
            String r = showCps ? "RMB " + RIGHT_CLICKS.size() : "RMB";
            drawKeyCap(g, font, x0, y, w, mouseH, l, keyAmt[5]);
            drawKeyCap(g, font, x0 + w + gap, y, totalW - w - gap, mouseH, r, keyAmt[6]);
            y += mouseH + gap;
        }
        drawKeyCap(g, font, x0, y, totalW, spaceH, "", keyAmt[4]);
    }

    // ------------------------------------------------------------------ меню Thunder Visual в стиле лаунчера

    private static final class SettingRow {
        final Setting s;
        int x, y, w, h;
        int trackX, trackW;

        SettingRow(Setting s) {
            this.s = s;
        }
    }

    private static final class ToggleEntry {
        final String title;
        final String desc;
        final boolean enabled;
        final Runnable onToggle;
        final String featureId;
        int x, y, w, h;

        ToggleEntry(String title, String desc, boolean enabled, Runnable onToggle, String featureId) {
            this.title = title;
            this.desc = desc;
            this.enabled = enabled;
            this.onToggle = onToggle;
            this.featureId = featureId;
        }
    }

    private static final class ThunderMenuScreen extends Screen {
        private static final String[] CAT_NAMES = {"All", "World & View", "HUD", "Tools", "Presets"};

        private int category = 0;
        private int scrollY = 0;
        private int popupScrollY = 0;
        private String searchQuery = "";
        private boolean searchFocused = false;
        private int[] searchRect = new int[4];
        private int[] clearSearchRect = new int[4];

        private final List<int[]> catRects = new ArrayList<>();
        private final List<ToggleEntry> entries = new ArrayList<>();
        private final List<SettingRow> rows = new ArrayList<>();
        private String openFeature = null;
        private int[] popupRect = null;
        private SettingRow dragRow = null;
        private boolean leftWasDown = isLeftDown(Minecraft.getInstance());
        private boolean rightWasDown = isRightDown(Minecraft.getInstance());
        private final boolean[] keyEdgeWas = new boolean[512];
        private final List<int[]> slotHits = new ArrayList<>();
        private int confirmDelSlot = -1;
        private long confirmDelAt = 0L;
        private String cfgMsg = "";
        private long cfgMsgAt = 0L;

        private ThunderMenuScreen() {
            super(Component.literal(MOD_NAME));
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        private void flash(String text) {
            cfgMsg = text;
            cfgMsgAt = System.currentTimeMillis();
        }

        private int entryCategory(String id) {
            switch (id) {
                case "fullbright":
                case "hand":
                case "zoom":
                case "perf":
                case "tweaks":
                case "world":
                case "hitbox":
                    return 1;
                case "hud":
                case "pills":
                case "compass":
                case "modules":
                case "armor":
                case "target":
                case "potions":
                case "keys":
                    return 2;
                case "pearl":
                case "swap":
                case "trigger":
                    return 3;
                default:
                    return 4;
            }
        }

        private boolean matchesFilter(String id, String title, String desc) {
            String q = searchQuery.trim().toLowerCase(Locale.ROOT);
            if (!q.isEmpty()) {
                return title.toLowerCase(Locale.ROOT).contains(q)
                    || desc.toLowerCase(Locale.ROOT).contains(q)
                    || id.toLowerCase(Locale.ROOT).contains(q);
            }
            return category == 0 || entryCategory(id) == category;
        }

        private void addIfMatches(List<ToggleEntry> target, ToggleEntry entry, String id) {
            if (matchesFilter(id, entry.title, entry.desc)) {
                target.add(entry);
            }
        }

        private void rebuildEntries() {
            entries.clear();
            Minecraft mc = Minecraft.getInstance();

            addIfMatches(entries, new ToggleEntry("Full Bright",
                "Максимальная яркость в темноте и пещерах",
                fullbright, VisualMod::toggleFullbright, "fullbright"), "fullbright");
            addIfMatches(entries, new ToggleEntry("Hand Side",
                "Переключает ведущую руку (левая/правая)",
                mc.options.mainHand().get() == HumanoidArm.LEFT, VisualMod::toggleCustomHand, "hand"), "hand");
            addIfMatches(entries, new ToggleEntry("Camera Zoom",
                "Плавное приближение камеры по настройке FOV",
                zoomEnabled, VisualMod::toggleZoom, "zoom"), "zoom");
            addIfMatches(entries, new ToggleEntry("Performance",
                "Оптимизирует чанки, частицы, тени и FPS",
                performanceBoost, VisualMod::togglePerformance, "perf"), "perf");
            addIfMatches(entries, new ToggleEntry("Camera Tweaks",
                "Убирает огонь, тряску от урона и искажение",
                renderTweaks, VisualMod::toggleRenderTweaks, "tweaks"), "tweaks");
            addIfMatches(entries, new ToggleEntry("World Visuals",
                "Локальное время суток и погода клиента",
                worldTweaks, VisualMod::toggleWorldTweaks, "world"), "world");
            addIfMatches(entries, new ToggleEntry("Entity Box",
                "Подсветка хитбокса и маркера ближайшей цели",
                hitboxCustomizer, VisualMod::toggleHitbox, "hitbox"), "hitbox");

            addIfMatches(entries, new ToggleEntry("HUD Master",
                "Главный переключатель всех виджетов и палитры",
                hud, VisualMod::toggleHudMaster, "theme"), "hud");
            addIfMatches(entries, new ToggleEntry("FPS & Coords",
                "Карточки FPS, пинга, координат и времени",
                showPills, VisualMod::togglePills, "pills"), "pills");
            addIfMatches(entries, new ToggleEntry("Compass Bar",
                "Горизонтальный компас с градусами и сторонами света",
                showCompass, VisualMod::toggleCompass, "compass"), "compass");
            addIfMatches(entries, new ToggleEntry("Active List",
                "Список активных функций в правом верхнем углу",
                showModules, VisualMod::toggleModules, "modules"), "modules");
            addIfMatches(entries, new ToggleEntry("Armor & Hands",
                "Прочность брони и предметов в руках",
                showArmor, VisualMod::toggleArmor, "armor"), "armor");
            addIfMatches(entries, new ToggleEntry("Target Info",
                "Карточка цели с именем, здоровьем и процентами",
                showTargetHud, VisualMod::toggleTargetHud, "target"), "target");
            addIfMatches(entries, new ToggleEntry("Effects HUD",
                "Список активных зелий и оставшегося времени",
                showPotions, VisualMod::togglePotions, "potions"), "potions");
            addIfMatches(entries, new ToggleEntry("Keystrokes",
                "Отображение нажатий WASD, мыши, CPS и пробела",
                keystrokes, VisualMod::toggleKeystrokes, "keys"), "keys");

            addIfMatches(entries, new ToggleEntry("Auto Attack",
                "Авто-атака с обходом кулдауна и критами",
                triggerBot, VisualMod::toggleTriggerBot, "trigger"), "trigger");
            addIfMatches(entries, new ToggleEntry("Quick Pearl",
                "Быстрый бросок эндер-пёрла с возвратом слота",
                clickPearl, VisualMod::toggleClickPearl, "pearl"), "pearl");
            addIfMatches(entries, new ToggleEntry("Offhand Swap",
                "Быстрый свап тотема и сферы в левую руку",
                itemSwap, VisualMod::toggleItemSwap, "swap"), "swap");

            addIfMatches(entries, new ToggleEntry("Keybinds (L-Ctrl)",
                "Настройка горячих клавиш для всех функций",
                false, VisualMod::openBinds, "binds"), "binds");
            addIfMatches(entries, new ToggleEntry("Edit HUD Layout",
                "Перетаскивание элементов HUD мышью и стрелками",
                false, VisualMod::openHudEditor, "hudedit"), "hudedit");
            addIfMatches(entries, new ToggleEntry("Reset Layout",
                "Сбрасывает позиции всех виджетов HUD",
                false, VisualMod::resetHudOffsets, "reset_hud"), "reset_hud");
            addIfMatches(entries, new ToggleEntry("Reset Options",
                "Возвращает все параметры настроек по умолчанию",
                false, VisualMod::resetAllSettings, "reset_cfg"), "reset_cfg");
            addIfMatches(entries, new ToggleEntry("Disable All",
                "Выключает активные визуалы и авто-функции",
                false, VisualMod::disableAllVisuals, "disable_vis"), "disable_vis");
        }

        private void pollTyping(Minecraft mc) {
            if (!searchFocused) return;
            for (int k = 65; k <= 90; k++) {
                boolean d = rawKeyDown(mc, k);
                if (d && !keyEdgeWas[k]) {
                    char ch = (char) k;
                    boolean shift = rawKeyDown(mc, 340) || rawKeyDown(mc, MAX_SAFE_KEY);
                    if (searchQuery.length() < 24) {
                        searchQuery += shift ? ch : Character.toLowerCase(ch);
                        scrollY = 0;
                    }
                }
                keyEdgeWas[k] = d;
            }
            for (int k = 48; k <= 57; k++) {
                boolean d = rawKeyDown(mc, k);
                if (d && !keyEdgeWas[k] && searchQuery.length() < 24) {
                    searchQuery += (char) k;
                    scrollY = 0;
                }
                keyEdgeWas[k] = d;
            }
            boolean spDown = rawKeyDown(mc, 32);
            if (spDown && !keyEdgeWas[32] && !searchQuery.isEmpty() && searchQuery.length() < 24) {
                searchQuery += ' ';
                scrollY = 0;
            }
            keyEdgeWas[32] = spDown;

            boolean bsDown = rawKeyDown(mc, 259);
            if (bsDown && !keyEdgeWas[259] && !searchQuery.isEmpty()) {
                searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
                scrollY = 0;
            }
            keyEdgeWas[259] = bsDown;

            boolean enterDown = rawKeyDown(mc, 257);
            if (enterDown && !keyEdgeWas[257]) {
                searchFocused = false;
            }
            keyEdgeWas[257] = enterDown;
        }

        private void drawFloatingParticles(GuiGraphicsExtractor g, int sw, int sh) {
            double t = System.currentTimeMillis() / 1000.0;
            int count = 26;
            for (int i = 0; i < count; i++) {
                int seed = i * 977 + 131;
                double speedY = 9.0 + (seed % 11);
                double driftX = Math.sin(t * 0.65 + i * 1.3) * 8.0;
                int px = (int) (((((seed * 73) % Math.max(100, sw)) + driftX) % sw + sw) % sw);
                int py = (int) (((((seed * 193) % Math.max(100, sh)) + t * speedY) % sh + sh) % sh);
                int r = (i % 4 == 0) ? 2 : 1;
                int alpha = 34 + (i % 5) * 14;
                g.fill(px, py, px + r, py + r, withAlpha(i % 6 == 0 ? accA() : 0xFFFFFF, alpha));
            }
        }

        private void cfgButton(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                               String label, boolean enabled, int mx, int my) {
            boolean hov = enabled && mx >= x && mx <= x + w && my >= y && my <= y + h;
            int bg = !enabled ? 0x33202430 : (hov ? withAlpha(accA(), 215) : 0x55293042);
            roundRect(g, x, y, w, h, 4, bg);
            int col = !enabled ? 0xFF687082 : (hov ? DARK : WHITE);
            drawText(g, font, label, x + (w - font.width(label)) / 2, centeredY(y, h, font), col, false);
        }

        private void drawConfigSlots(GuiGraphicsExtractor g, Font font, int x0, int y0, int totalW,
                                     int mouseX, int mouseY) {
            slotHits.clear();
            if (confirmDelSlot >= 0 && System.currentTimeMillis() - confirmDelAt > 3000L) {
                confirmDelSlot = -1;
            }
            int gapX = 8;
            int gapY = 6;
            int cardH = 34;
            int cardW = (totalW - gapX) / 2;
            for (int i = 0; i < CONFIG_SLOTS; i++) {
                int slot = i + 1;
                int cx = x0 + (i % 2) * (cardW + gapX);
                int cy = y0 + (i / 2) * (cardH + gapY);
                boolean exists = configExists(slot);

                cardSurface(g, cx, cy, cardW, cardH, 6, Math.min(185, glassBaseAlpha() + 25), exists, false);
                drawText(g, font, "Preset #" + slot, cx + 8, cy + 6, exists ? WHITE : GRAY, true);
                drawText(g, font, exists ? configDate(slot) : "Empty slot", cx + 8, cy + 19, GRAY, false);

                int bw = 28;
                int bh = 15;
                int by = cy + (cardH - bh) / 2;
                int xDel = cx + cardW - 7 - bw;
                int xLoad = xDel - 4 - bw;
                int xSave = xLoad - 4 - bw;

                cfgButton(g, font, xSave, by, bw, bh, "Save", true, mouseX, mouseY);
                cfgButton(g, font, xLoad, by, bw, bh, "Load", exists, mouseX, mouseY);
                cfgButton(g, font, xDel, by, bw, bh, confirmDelSlot == slot ? "?" : "Del", exists, mouseX, mouseY);

                slotHits.add(new int[] {xSave, by, bw, bh, slot, 0});
                if (exists) {
                    slotHits.add(new int[] {xLoad, by, bw, bh, slot, 1});
                    slotHits.add(new int[] {xDel, by, bw, bh, slot, 2});
                }
            }
        }

        private void runSlotAction(int slot, int action) {
            if (action == 0) {
                confirmDelSlot = -1;
                flash(saveConfig(slot) ? "Preset #" + slot + " saved" : "Preset #" + slot + ": save failed");
            } else if (action == 1) {
                confirmDelSlot = -1;
                flash(loadConfig(slot) ? "Preset #" + slot + " loaded" : "Preset #" + slot + ": load failed");
            } else if (confirmDelSlot == slot) {
                deleteConfig(slot);
                confirmDelSlot = -1;
                flash("Preset #" + slot + " deleted");
            } else {
                confirmDelSlot = slot;
                confirmDelAt = System.currentTimeMillis();
            }
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            pollTyping(minecraft);
            rebuildEntries();
            rows.clear();
            popupRect = null;
            slotHits.clear();

            Font font = minecraft.font;
            int sw = width;
            int sh = height;

            g.fill(0, 0, sw, sh, 0xCC090A0D);
            drawFloatingParticles(g, sw, sh);

            int panelW = Math.min(sw - 20, 540);
            int panelH = Math.min(sh - 20, 304);
            int px = (sw - panelW) / 2;
            int py = (sh - panelH) / 2;

            cardSurface(g, px, py, panelW, panelH, 10, 215, false, false);

            int railW = 36;
            int railX = px + 6;
            int railY = py + 6;
            int railH = panelH - 12;
            roundRect(g, railX, railY, railW, railH, 8, 0xFF0C0E12);
            frame(g, railX, railY, railX + railW, railY + railH, 1, 0x33282E3A);

            int accent = pulse(0);
            drawLightningIcon(g, railX + (railW - 11) / 2, railY + 7, accent);
            g.fill(railX + 6, railY + 23, railX + railW - 6, railY + 24, 0x33FFFFFF);

            catRects.clear();
            int navStartY = railY + 30;
            int navH = 24;
            int navGap = 4;
            for (int i = 0; i < CAT_NAMES.length; i++) {
                int iy = navStartY + i * (navH + navGap);
                int ix = railX + 5;
                int iw = railW - 10;
                boolean active = searchQuery.trim().isEmpty() && category == i;
                boolean hov = mouseX >= ix && mouseX <= ix + iw && mouseY >= iy && mouseY <= iy + navH;

                if (active || hov) {
                    roundRect(g, ix, iy, iw, navH, 6, active ? 0xFF1C202B : 0x66171A22);
                    if (active) {
                        g.fill(ix, iy + 5, ix + 2, iy + navH - 5, accent);
                    }
                }
                drawNavIcon(g, i, ix + (iw - 11) / 2, iy + (navH - 11) / 2,
                    active ? WHITE : (hov ? WHITE : GRAY), active ? accent : accB());
                catRects.add(new int[] {ix, iy, iw, navH, i});
            }

            int contentX = railX + railW + 10;
            int contentW = (px + panelW - 8) - contentX;

            boolean hasSearch = !searchQuery.trim().isEmpty();
            String sectionTitle = hasSearch ? "Search" : CAT_NAMES[category];
            int headerY = py + 8;
            drawText(g, font, sectionTitle, contentX + 2, headerY + 2, WHITE, true);
            String foundLabel = (hasSearch ? "Found: " : "Modules: ") + entries.size();
            drawText(g, font, foundLabel, contentX + 2, headerY + 13, GRAY, false);

            int searchW = Math.min(156, Math.max(96, contentW / 3));
            int searchH = 18;
            int searchX = contentX + contentW - searchW;
            int searchY = headerY + 2;
            searchRect[0] = searchX;
            searchRect[1] = searchY;
            searchRect[2] = searchW;
            searchRect[3] = searchH;

            roundRect(g, searchX, searchY, searchW, searchH, 6, 0xFF161920);
            frame(g, searchX, searchY, searchX + searchW, searchY + searchH, 1,
                searchFocused ? accent : 0x443A4252);

            String sDisp = searchQuery.isEmpty()
                ? "Search..."
                : fitText(font, searchQuery + (searchFocused ? "_" : ""), searchW - 22);
            int sCol = searchQuery.isEmpty() ? GRAY : WHITE;
            drawText(g, font, sDisp, searchX + 7, centeredY(searchY, searchH, font), sCol, false);

            if (!searchQuery.isEmpty()) {
                int cw = 12;
                int ch = 12;
                int cx = searchX + searchW - 15;
                int cy = searchY + (searchH - ch) / 2;
                clearSearchRect[0] = cx;
                clearSearchRect[1] = cy;
                clearSearchRect[2] = cw;
                clearSearchRect[3] = ch;
                drawText(g, font, "x", cx + 3, centeredY(cy, ch, font), GRAY, false);
            } else {
                clearSearchRect[0] = -9999;
            }

            int gridTop = py + 32;
            int gridBottom = py + panelH - 20;
            int cols = 2;
            int gapX = 8;
            int gapY = 6;
            int cardH = 30;
            int cardW = (contentW - gapX) / cols;

            ToggleEntry hoveredEntry = null;

            if (!hasSearch && category == 4) {
                drawConfigSlots(g, font, contentX, gridTop, contentW, mouseX, mouseY);
                int actTop = gridTop + 3 * (34 + 6) + 3;
                int maxScroll = Math.max(0, ((entries.size() + cols - 1) / cols) * (cardH + gapY) - (gridBottom - actTop));
                scrollY = Math.max(0, Math.min(maxScroll, scrollY));
                hoveredEntry = drawModuleCards(g, font, contentX, actTop, gridBottom,
                    cardW, gapX, cardH, gapY, mouseX, mouseY, scrollY);
            } else {
                int totalRows = Math.max(1, (entries.size() + cols - 1) / cols);
                int maxScroll = Math.max(0, totalRows * (cardH + gapY) - (gridBottom - gridTop));
                scrollY = Math.max(0, Math.min(maxScroll, scrollY));
                hoveredEntry = drawModuleCards(g, font, contentX, gridTop, gridBottom,
                    cardW, gapX, cardH, gapY, mouseX, mouseY, scrollY);
            }

            boolean recentMsg = !hasSearch && category == 4 && System.currentTimeMillis() - cfgMsgAt < 3000L;
            String footer = recentMsg
                ? cfgMsg
                : MOD_NAME + "  |  LMB: toggle   RMB: options   Wheel: scroll   L-Ctrl: binds";
            drawText(g, font, fitText(font, footer, contentW - 4), contentX + 2, py + panelH - 13,
                recentMsg ? GREEN : GRAY, false);

            if (hoveredEntry != null && openFeature == null && popupRect == null) {
                drawHoverTooltip(g, font, hoveredEntry, mouseX, mouseY, px, py, panelW, panelH);
            }

            drawPopup(g, font, px, py, panelW, panelH, mouseX, mouseY);

            if (dragRow != null) {
                if (isLeftDown(minecraft)) {
                    setSliderFromX(dragRow, mouseX);
                } else {
                    dragRow = null;
                }
            }

            boolean down = isLeftDown(minecraft);
            if (down && !leftWasDown) {
                handleClickAt(mouseX, mouseY, 0);
            }
            leftWasDown = down;
            boolean rdown = isRightDown(minecraft);
            if (rdown && !rightWasDown) {
                handleClickAt(mouseX, mouseY, 1);
            }
            rightWasDown = rdown;
        }

        private ToggleEntry drawModuleCards(GuiGraphicsExtractor g, Font font, int x0, int topY, int bottomY,
                                            int cardW, int gapX, int cardH, int gapY,
                                            int mouseX, int mouseY, int curScroll) {
            ToggleEntry hoveredOut = null;
            int cardBaseA = Math.min(205, glassBaseAlpha() + 35);
            for (int i = 0; i < entries.size(); i++) {
                ToggleEntry entry = entries.get(i);
                int col = i % 2;
                int row = i / 2;
                int cx = x0 + col * (cardW + gapX);
                int cy = topY + row * (cardH + gapY) - curScroll;

                if (cy + cardH < topY || cy > bottomY) {
                    entry.x = -9999;
                    entry.y = -9999;
                    entry.w = 0;
                    entry.h = 0;
                    continue;
                }

                entry.x = cx;
                entry.y = cy;
                entry.w = cardW;
                entry.h = cardH;

                boolean hovered = mouseX >= cx && mouseX <= cx + cardW && mouseY >= cy && mouseY <= cy + cardH;
                if (hovered) hoveredOut = entry;
                boolean isOpen = entry.featureId != null && entry.featureId.equals(openFeature);
                int ca = hovered ? Math.min(228, cardBaseA + 22) : cardBaseA;
                cardSurface(g, cx, cy, cardW, cardH, 7, ca, hovered || isOpen, false);

                if (entry.enabled) {
                    roundRect(g, cx + 4, cy + 6, 2, cardH - 12, 1, accA());
                }

                int swW = 22;
                int swH = 11;
                int swX = cx + cardW - 8 - swW;
                int swY = cy + (cardH - swH) / 2;

                String badge = entry.enabled ? "ON" : "OFF";
                int badgeW = font.width(badge) + 8;
                int badgeH = 12;
                int badgeX = swX - 5 - badgeW;
                int badgeY = cy + (cardH - badgeH) / 2;
                roundRect(g, badgeX, badgeY, badgeW, badgeH, 4, entry.enabled ? 0x3334D399 : 0xFF1F232D);
                drawText(g, font, badge, badgeX + 4, centeredY(badgeY, badgeH, font),
                    entry.enabled ? GREEN : GRAY, false);

                int textMaxW = Math.max(30, badgeX - (cx + 10) - 4);
                String titleStr = fitText(font, entry.title, textMaxW);
                String descStr = fitText(font, entry.desc, textMaxW);

                drawText(g, font, titleStr, cx + 10, cy + 5,
                    entry.enabled || hovered ? WHITE : GRAY, true);
                drawText(g, font, descStr, cx + 10, cy + 16, GRAY, false);

                roundRect(g, swX, swY, swW, swH, swH / 2, entry.enabled ? trackOn() : TOGGLE_OFF_TRACK);
                int knobX = entry.enabled ? (swX + swW - swH + 1) : (swX + 1);
                roundRect(g, knobX, swY + 1, swH - 2, swH - 2, (swH - 2) / 2,
                    entry.enabled ? accA() : TOGGLE_OFF_KNOB);
            }
            return hoveredOut;
        }

        private void drawHoverTooltip(GuiGraphicsExtractor g, Font font, ToggleEntry entry,
                                      int mx, int my, int panelX, int panelY, int panelW, int panelH) {
            String line2 = entry.featureId != null
                ? "RMB: options  |  LMB: toggle"
                : "LMB: run action";
            int tw = Math.max(font.width(entry.title) + 12, Math.min(200, font.width(entry.desc) + 14));
            tw = Math.max(tw, font.width(line2) + 14);
            int th = 36;
            int tx = Math.max(panelX + 6, Math.min(mx + 8, panelX + panelW - tw - 6));
            int ty = Math.max(panelY + 6, Math.min(my + 8, panelY + panelH - th - 6));

            roundRect(g, tx, ty, tw, th, 6, 0xF212151D);
            frame(g, tx, ty, tx + tw, ty + th, 1, pulse(0));
            drawText(g, font, entry.title, tx + 7, ty + 5, WHITE, true);
            drawText(g, font, fitText(font, entry.desc, tw - 14), tx + 7, ty + 15, GRAY, false);
            drawText(g, font, line2, tx + 7, ty + 25, accA(), false);
        }

        private void drawPopup(GuiGraphicsExtractor g, Font font, int panelX, int panelY, int panelW, int panelH,
                               int mouseX, int mouseY) {
            if (openFeature == null) return;
            List<Setting> list = FEATURE_SETTINGS.get(openFeature);
            ToggleEntry anchor = null;
            for (ToggleEntry e : entries) {
                if (openFeature.equals(e.featureId) && e.w > 0) {
                    anchor = e;
                    break;
                }
            }
            if (list == null || list.isEmpty() || anchor == null) {
                openFeature = null;
                return;
            }

            boolean hint = "pearl".equals(openFeature) || "swap".equals(openFeature);
            int totalListH = 0;
            for (Setting s : list) {
                totalListH += (s.type == Setting.SLIDER) ? 26 : 20;
            }
            if (hint) totalListH += 14;

            int pw = 224;
            int maxPopupH = Math.min(panelH - 22, 206);
            int ph = Math.min(maxPopupH, 23 + Math.min(totalListH, maxPopupH - 28) + 6);
            int maxScroll = Math.max(0, totalListH - (ph - 29));
            popupScrollY = Math.max(0, Math.min(maxScroll, popupScrollY));

            int px = Math.max(panelX + 8, Math.min(anchor.x, panelX + panelW - pw - 8));
            int py = anchor.y + anchor.h + 4;
            if (py + ph > panelY + panelH - 18) {
                py = Math.max(panelY + 8, anchor.y - ph - 4);
            }
            popupRect = new int[] {px, py, pw, ph};

            int popA = Math.min(238, glassBaseAlpha() + 85);
            cardSurface(g, px, py, pw, ph, 8, popA, true, false);
            drawText(g, font, anchor.title + " Options", px + 10, py + 6, WHITE, true);
            g.fill(px + 8, py + 18, px + pw - 8, py + 19, 0x38FFFFFF);

            int ry = py + 22 - popupScrollY;
            int clipTop = py + 20;
            int clipBot = py + ph - 5;

            for (Setting s : list) {
                int rh = (s.type == Setting.SLIDER) ? 26 : 20;
                if (ry + rh >= clipTop && ry <= clipBot) {
                    SettingRow r = new SettingRow(s);
                    r.x = px;
                    r.y = ry;
                    r.w = pw;
                    r.h = rh;
                    rows.add(r);

                    boolean hov = mouseX >= px && mouseX <= px + pw && mouseY >= ry && mouseY < ry + rh;
                    if (hov) {
                        roundRect(g, px + 5, ry, pw - 10, rh, 4, 0x1CFFFFFF);
                    }
                    int labelY = (s.type == Setting.SLIDER) ? ry + 4 : centeredY(ry, rh, font);
                    drawText(g, font, s.label, px + 10, labelY, hov ? WHITE : GRAY, false);

                    if (s.type == Setting.SLIDER) {
                        String v = s.display();
                        drawText(g, font, v, px + pw - 10 - font.width(v), ry + 4, accA(), false);
                        int trackX = px + 10;
                        int trackW = pw - 20;
                        int ty = ry + 17;
                        r.trackX = trackX;
                        r.trackW = trackW;
                        roundRect(g, trackX, ty, trackW, 3, 1, 0x38FFFFFF);
                        double frac = (s.value - s.min) / (double) Math.max(1, s.max - s.min);
                        int fw = (int) (trackW * frac);
                        roundRect(g, trackX, ty, Math.max(2, fw), 3, 1, accA());
                        roundRect(g, trackX + fw - 3, ty - 2, 6, 7, 3, WHITE);
                    } else if (s.type == Setting.CHOICE) {
                        String v = "< " + s.display() + " >";
                        drawText(g, font, v, px + pw - 10 - font.width(v), labelY, accA(), false);
                    } else {
                        boolean on = s.value == 1;
                        int swW = 24;
                        int swH = 11;
                        int swX = px + pw - 10 - swW;
                        int swY = ry + (rh - swH) / 2;
                        roundRect(g, swX, swY, swW, swH, swH / 2, on ? trackOn() : TOGGLE_OFF_TRACK);
                        int knobX = on ? (swX + swW - swH + 1) : (swX + 1);
                        roundRect(g, knobX, swY + 1, swH - 2, swH - 2, (swH - 2) / 2, on ? accA() : TOGGLE_OFF_KNOB);
                    }
                }
                ry += rh;
            }

            if (hint && ry >= clipTop && ry + 9 <= clipBot) {
                drawText(g, font, "Configure key in Keybinds (L-Ctrl)", px + 10, ry + 3, GRAY, false);
            }
        }

        private void setSliderFromX(SettingRow row, int mx) {
            double frac = (mx - row.trackX) / (double) Math.max(1, row.trackW);
            frac = Math.max(0.0, Math.min(1.0, frac));
            int v = row.s.min + (int) Math.round(frac * (row.s.max - row.s.min));
            if (v != row.s.value) {
                row.s.value = v;
                onSettingChanged(openFeature);
            }
        }

        private void handleSettingClick(SettingRow row, int mx, int button) {
            Setting s = row.s;
            if (s.type == Setting.SLIDER) {
                if (button == 1) {
                    s.value = s.def;
                    onSettingChanged(openFeature);
                } else {
                    dragRow = row;
                    setSliderFromX(row, mx);
                }
                return;
            }
            if (debounce()) return;
            if (s.type == Setting.CHOICE) {
                int n = s.max + 1;
                s.value = (s.value + (button == 1 ? n - 1 : 1)) % n;
            } else {
                s.value = 1 - s.value;
            }
            onSettingChanged(openFeature);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollYDelta) {
            int step = (int) Math.signum(scrollYDelta) * 18;
            if (step == 0) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollYDelta);
            if (popupRect != null && mouseX >= popupRect[0] && mouseX <= popupRect[0] + popupRect[2]
                && mouseY >= popupRect[1] && mouseY <= popupRect[1] + popupRect[3]) {
                popupScrollY = Math.max(0, popupScrollY - step);
                return true;
            }
            scrollY = Math.max(0, scrollY - step);
            return true;
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            clickEvents++;
            int button = event.button();
            if (handleClickAt(lastMouseX, lastMouseY, button)) return true;
            return super.mouseClicked(event, doubleClick);
        }

        private boolean handleClickAt(int mx, int my, int button) {
            if (popupRect != null && mx >= popupRect[0] && mx <= popupRect[0] + popupRect[2]
                && my >= popupRect[1] && my <= popupRect[1] + popupRect[3]) {
                for (SettingRow r : rows) {
                    if (my >= r.y && my < r.y + r.h) {
                        handleSettingClick(r, mx, button);
                        break;
                    }
                }
                return true;
            }

            if (clearSearchRect[0] != -9999 && mx >= clearSearchRect[0] && mx <= clearSearchRect[0] + clearSearchRect[2]
                && my >= clearSearchRect[1] && my <= clearSearchRect[1] + clearSearchRect[3]) {
                searchQuery = "";
                scrollY = 0;
                return true;
            }

            if (mx >= searchRect[0] && mx <= searchRect[0] + searchRect[2]
                && my >= searchRect[1] && my <= searchRect[1] + searchRect[3]) {
                searchFocused = true;
                return true;
            } else if (button == 0) {
                searchFocused = false;
            }

            for (int[] r : catRects) {
                if (mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]) {
                    if (!debounce()) {
                        category = r[4];
                        searchQuery = "";
                        searchFocused = false;
                        scrollY = 0;
                        popupScrollY = 0;
                        openFeature = null;
                    }
                    return true;
                }
            }

            if (searchQuery.trim().isEmpty() && category == 4) {
                for (int[] hit : slotHits) {
                    if (mx >= hit[0] && mx <= hit[0] + hit[2] && my >= hit[1] && my <= hit[1] + hit[3]) {
                        if (debounce()) return true;
                        runSlotAction(hit[4], hit[5]);
                        return true;
                    }
                }
            }

            for (ToggleEntry entry : entries) {
                if (entry.w > 0 && mx >= entry.x && mx <= entry.x + entry.w
                    && my >= entry.y && my <= entry.y + entry.h) {
                    if (debounce()) return true;
                    if (button == 1) {
                        if (entry.featureId != null) {
                            popupScrollY = 0;
                            openFeature = entry.featureId.equals(openFeature) ? null : entry.featureId;
                        }
                    } else {
                        entry.onToggle.run();
                    }
                    return true;
                }
            }

            if (openFeature != null) {
                openFeature = null;
            }
            return false;
        }

        private boolean debounce() {
            long now = System.currentTimeMillis();
            if (now - lastClickTimeMs < 220) return true;
            lastClickTimeMs = now;
            return false;
        }
    }

    // ------------------------------------------------------------------ меню биндов

    private static final class BindsScreen extends Screen {
        private final List<int[]> nameRects = new ArrayList<>();
        private final List<int[]> boxRects = new ArrayList<>();
        private boolean leftWasDown = isLeftDown(Minecraft.getInstance());
        private boolean rightWasDown = isRightDown(Minecraft.getInstance());

        private BindsScreen() {
            super(Component.literal("Keybinds"));
            capturingId = null;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void onClose() {
            capturingId = null;
            super.onClose();
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            Font font = minecraft.font;
            List<Feature> fs = features();

            int cols = 2;
            int gap = 5;
            int rowsN = Math.max(1, (fs.size() + cols - 1) / cols);
            int panelW = Math.min(width - 28, 472);
            int panelH = Math.min(height - 28, 44 + rowsN * 23 + 22);
            int px = (width - panelW) / 2;
            int py = (height - panelH) / 2;

            int avail = panelH - 44 - 22;
            int rowH = Math.max(14, Math.min(20, avail / rowsN - gap));

            int menuA = Math.min(215, glassBaseAlpha() + 45);
            cardSurface(g, px, py, panelW, panelH, 10, menuA, false, false);

            int accent = pulse(0);
            int headerY = py + 8;
            drawLightningIcon(g, px + 11, headerY + 2, accent);
            drawText(g, font, MOD_NAME + " Keybinds", px + 25, centeredY(headerY, 16, font), WHITE, true);
            g.fill(px + 11, py + 28, px + panelW - 11, py + 29, 0x38FFFFFF);

            nameRects.clear();
            boxRects.clear();

            int gridTop = py + 33;
            int padX = 12;
            int gapX = 8;
            int cardW = (panelW - padX * 2 - gapX) / cols;

            scanCapture(minecraft);

            for (int i = 0; i < fs.size(); i++) {
                Feature f = fs.get(i);
                int col = i % cols;
                int row = i / cols;
                int cx = px + padX + col * (cardW + gapX);
                int cy = gridTop + row * (rowH + gap);

                boolean on = f.state != null && f.state.getAsBoolean();
                boolean hovered = mouseX >= cx && mouseX <= cx + cardW && mouseY >= cy && mouseY <= cy + rowH;
                cardSurface(g, cx, cy, cardW, rowH, 5, Math.min(185, glassBaseAlpha() + 20), hovered, false);
                if (on) {
                    roundRect(g, cx + 4, cy + 4, 2, rowH - 8, 1, accA());
                }
                int textY = centeredY(cy, rowH, font);
                drawText(g, font, f.title, cx + 10, textY, on || hovered ? WHITE : GRAY, on);

                int bw = 50;
                int bh = rowH - 4;
                int bx = cx + cardW - bw - 3;
                int by = cy + 2;
                boolean capturing = f.id.equals(capturingId);
                Integer key = binds.get(f.id);
                int bound = (key == null || !isSafeKeyCode(key)) ? 0 : key;
                int boxCol = capturing ? pulse(0) : (bound != 0 ? trackOn() : TOGGLE_OFF_TRACK);
                roundRect(g, bx, by, bw, bh, 4, boxCol);
                String label = capturing ? "..." : keyName(bound);
                int labelCol = capturing ? DARK : (bound != 0 ? WHITE : GRAY);
                drawText(g, font, label, bx + (bw - font.width(label)) / 2, centeredY(by, bh, font), labelCol, false);

                nameRects.add(new int[] {cx, cy, cardW - bw - 6, rowH});
                boxRects.add(new int[] {bx, by, bw, bh});
            }

            g.fill(px + 11, py + panelH - 17, px + panelW - 11, py + panelH - 16, 0x30FFFFFF);
            String foot = capturingId != null
                ? "Press any key or M3...   ESC to cancel"
                : "LMB: bind   RMB: clear   ESC: back   R-Shift: menu";
            drawText(g, font, foot, px + 12, py + panelH - 13, capturingId != null ? WHITE : GRAY, false);

            boolean down = isLeftDown(minecraft);
            if (down && !leftWasDown) {
                handleClickAt(mouseX, mouseY, 0);
            }
            leftWasDown = down;
            boolean rdown = isRightDown(minecraft);
            if (rdown && !rightWasDown) {
                handleClickAt(mouseX, mouseY, 1);
            }
            rightWasDown = rdown;
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            clickEvents++;
            if (handleClickAt(lastMouseX, lastMouseY, event.button())) return true;
            return super.mouseClicked(event, doubleClick);
        }

        private boolean handleClickAt(int mx, int my, int button) {
            List<Feature> fs = features();
            for (int i = 0; i < boxRects.size() && i < fs.size(); i++) {
                int[] b = boxRects.get(i);
                if (mx >= b[0] && mx <= b[0] + b[2] && my >= b[1] && my <= b[1] + b[3]) {
                    if (debounce()) return true;
                    Feature f = fs.get(i);
                    if (button == 1) {
                        binds.remove(f.id);
                        saveBinds();
                        capturingId = null;
                    } else {
                        capturingId = f.id;
                        captureStart = System.currentTimeMillis();
                    }
                    return true;
                }
            }
            for (int i = 0; i < nameRects.size() && i < fs.size(); i++) {
                int[] r = nameRects.get(i);
                if (mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]) {
                    if (debounce()) return true;
                    Feature f = fs.get(i);
                    if (f.state != null && button == 0) {
                        f.action.run();
                    }
                    return true;
                }
            }
            return false;
        }

        private boolean debounce() {
            long now = System.currentTimeMillis();
            if (now - lastClickTimeMs < 250) return true;
            lastClickTimeMs = now;
            return false;
        }
    }

    // ------------------------------------------------------------------ редактор положения HUD

    private static String hudName(String id) {
        switch (id) {
            case "pills": return "FPS & Coords";
            case "compass": return "Compass Bar";
            case "modules": return "Active List";
            case "armor": return "Armor & Hands";
            case "target": return "Target Info";
            case "potions": return "Effects HUD";
            default: return "Keystrokes";
        }
    }

    private static int[] fallbackRect(String id, int sw, int sh) {
        int[] o = off(id);
        switch (id) {
            case "pills":
                return new int[] {7 + o[0], 7 + o[1], 148, 37};
            case "compass": {
                int w = S("compass.width");
                return new int[] {sw / 2 - w / 2 + o[0], 7 + o[1], w, 21};
            }
            case "modules":
                return new int[] {sw - 7 - 84 + o[0], 7 + o[1], 84, 48};
            case "armor":
                return new int[] {sw - 7 - 120 + o[0], sh - 7 - 30 + o[1], 120, 30};
            case "target":
                return new int[] {sw / 2 + 16 + o[0], sh / 2 + 16 + o[1], 142, 42};
            case "potions": {
                int[] b = potionsBase(116, 64, sw, sh);
                return new int[] {b[0] + o[0], b[1] + o[1], 116, 64};
            }
            default: {
                int[] s = keysSize();
                int[] b = keysBase(s[0], s[1], sw, sh);
                return new int[] {b[0] + o[0], b[1] + o[1], s[0], s[1]};
            }
        }
    }

    private static int[] hudRect(String id, int sw, int sh) {
        int[] r = liveRect(id);
        return r != null ? r : fallbackRect(id, sw, sh);
    }

    private static final class HudMoveScreen extends Screen {
        private static final String[] IDS = {"pills", "compass", "modules", "armor", "target", "potions", "keys"};

        private String dragId = null;
        private String selId = "pills";
        private int lastMx = 0;
        private int lastMy = 0;
        private boolean leftWasDown = isLeftDown(Minecraft.getInstance());
        private boolean rightWasDown = isRightDown(Minecraft.getInstance());
        private final boolean[] kWas = new boolean[512];
        private final long[] downSince = new long[512];
        private final long[] lastFire = new long[512];
        private final int[] resetBtn = new int[4];
        private final int[] doneBtn = new int[4];

        private HudMoveScreen() {
            super(Component.literal("Edit HUD Layout"));
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void onClose() {
            saveOffsets();
            super.onClose();
        }

        private boolean edge(Minecraft mc, int key) {
            boolean d = rawKeyDown(mc, key);
            boolean e = d && !kWas[key];
            kWas[key] = d;
            return e;
        }

        private boolean repeat(Minecraft mc, int key) {
            boolean d = rawKeyDown(mc, key);
            long now = System.currentTimeMillis();
            if (!d) {
                downSince[key] = 0L;
                return false;
            }
            if (downSince[key] == 0L) {
                downSince[key] = now;
                lastFire[key] = now;
                return true;
            }
            if (now - downSince[key] > 300L && now - lastFire[key] > 30L) {
                lastFire[key] = now;
                return true;
            }
            return false;
        }

        private String pick(int mx, int my, int sw, int sh) {
            for (int i = IDS.length - 1; i >= 0; i--) {
                int[] r = hudRect(IDS[i], sw, sh);
                if (mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]) {
                    return IDS[i];
                }
            }
            return null;
        }

        private void moveBy(String id, int dx, int dy, int sw, int sh) {
            int[] r = hudRect(id, sw, sh);
            int[] o = off(id);
            int nx = Math.max(0, Math.min(Math.max(0, sw - r[2]), r[0] + dx));
            int ny = Math.max(0, Math.min(Math.max(0, sh - r[3]), r[1] + dy));
            if (Math.abs((nx + r[2] / 2) - sw / 2) <= 3 && dx != 0) {
                nx = sw / 2 - r[2] / 2;
            }
            o[0] += nx - r[0];
            o[1] += ny - r[1];
        }

        private boolean hit(int[] b, int mx, int my) {
            return mx >= b[0] && mx <= b[0] + b[2] && my >= b[1] && my <= b[1] + b[3];
        }

        private void button(GuiGraphicsExtractor g, Font font, int[] b, int x, int y, int w, int h,
                            String label, int mx, int my) {
            b[0] = x;
            b[1] = y;
            b[2] = w;
            b[3] = h;
            boolean hov = hit(b, mx, my);
            cardSurface(g, x, y, w, h, 4, hov ? 195 : 130, hov, false);
            drawText(g, font, label, x + (w - font.width(label)) / 2, centeredY(y, h, font), WHITE, false);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            Minecraft mc = minecraft;
            Font font = mc.font;
            int sw = width;
            int sh = height;

            for (String id : IDS) {
                int[] r = hudRect(id, sw, sh);
                boolean selected = id.equals(selId);
                boolean dragging = id.equals(dragId);
                boolean hover = id.equals(pick(mouseX, mouseY, sw, sh));
                int fillCol = ((dragging ? 0x50 : (hover ? 0x40 : 0x24)) << 24) | (accA() & 0xFFFFFF);
                g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], fillCol);
                frame(g, r[0], r[1], r[0] + r[2], r[1] + r[3], selected ? 2 : 1, selected ? WHITE : accA());

                String label = hudName(id);
                int lw = font.width(label);
                int ly = r[1] - 12 >= 0 ? r[1] - 12 : r[1] + r[3] + 2;
                int lx = Math.max(2, Math.min(sw - lw - 6, r[0]));
                cardSurface(g, lx - 2, ly - 1, lw + 6, 12, 3, 180, selected, false);
                drawText(g, font, label, lx + 1, centeredY(ly - 1, 12, font), selected ? WHITE : GRAY, false);
            }

            String hint1 = "Drag with LMB   |   RMB: reset element   |   Tab: select   |   Arrows: move";
            int hw = font.width(hint1);
            int hy = sh - 46;
            cardSurface(g, (sw - hw) / 2 - 8, hy - 5, hw + 16, 16, 5, 175, false, false);
            drawText(g, font, hint1, (sw - hw) / 2, centeredY(hy - 5, 16, font), WHITE, false);
            button(g, font, resetBtn, sw / 2 - 84, sh - 26, 78, 16, "Reset All", mouseX, mouseY);
            button(g, font, doneBtn, sw / 2 + 6, sh - 26, 78, 16, "Done", mouseX, mouseY);

            boolean down = isLeftDown(mc);
            if (down && !leftWasDown) {
                if (hit(resetBtn, mouseX, mouseY)) {
                    resetHudOffsets();
                } else if (hit(doneBtn, mouseX, mouseY)) {
                    closeEditorNextTick = true;
                } else {
                    dragId = pick(mouseX, mouseY, sw, sh);
                    if (dragId != null) selId = dragId;
                    lastMx = mouseX;
                    lastMy = mouseY;
                }
            }
            if (down && dragId != null) {
                int dx = mouseX - lastMx;
                int dy = mouseY - lastMy;
                if (dx != 0 || dy != 0) {
                    moveBy(dragId, dx, dy, sw, sh);
                    lastMx = mouseX;
                    lastMy = mouseY;
                }
            }
            if (!down && leftWasDown && dragId != null) {
                dragId = null;
                saveOffsets();
            }
            leftWasDown = down;

            boolean rdown = isRightDown(mc);
            if (rdown && !rightWasDown) {
                String id = pick(mouseX, mouseY, sw, sh);
                if (id != null) {
                    int[] o = off(id);
                    o[0] = 0;
                    o[1] = 0;
                    saveOffsets();
                    selId = id;
                }
            }
            rightWasDown = rdown;

            if (edge(mc, 258)) {
                int idx = 0;
                for (int i = 0; i < IDS.length; i++) {
                    if (IDS[i].equals(selId)) idx = i;
                }
                selId = IDS[(idx + 1) % IDS.length];
            }
            int step = (rawKeyDown(mc, 340) || rawKeyDown(mc, MAX_SAFE_KEY)) ? 5 : 1;
            int ddx = 0;
            int ddy = 0;
            if (repeat(mc, 263)) ddx -= step;
            if (repeat(mc, 262)) ddx += step;
            if (repeat(mc, 265)) ddy -= step;
            if (repeat(mc, 264)) ddy += step;
            if ((ddx != 0 || ddy != 0) && dragId == null) {
                moveBy(selId, ddx, ddy, sw, sh);
                saveOffsets();
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            clickEvents++;
            return super.mouseClicked(event, doubleClick);
        }
    }

    // ------------------------------------------------------------------ пресеты (слоты)

    private static final int CONFIG_SLOTS = 6;

    private static Path configSlotPath(int slot) {
        return FabricLoader.getInstance().getConfigDir().resolve("thundervisual_config_" + slot + ".properties");
    }

    private static boolean configExists(int slot) {
        return Files.exists(configSlotPath(slot));
    }

    private static String configDate(int slot) {
        try {
            long ms = Files.getLastModifiedTime(configSlotPath(slot)).toMillis();
            return java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm").format(
                java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), java.time.ZoneId.systemDefault()));
        } catch (Exception e) {
            return "saved";
        }
    }

    private static void putFlag(Properties p, String key, boolean value) {
        p.setProperty("f." + key, String.valueOf(value));
    }

    private static boolean getFlag(Properties p, String key, boolean def) {
        String v = p.getProperty("f." + key);
        return v == null ? def : Boolean.parseBoolean(v.trim());
    }

    private static boolean saveConfig(int slot) {
        Properties p = new Properties();
        for (Setting st : SETTINGS.values()) {
            p.setProperty("s." + st.id, String.valueOf(st.value));
        }
        putFlag(p, "fullbright", fullbright);
        putFlag(p, "hud", hud);
        putFlag(p, "zoom", zoomEnabled);
        putFlag(p, "hitbox", hitboxCustomizer);
        putFlag(p, "performance", performanceBoost);
        putFlag(p, "renderTweaks", renderTweaks);
        putFlag(p, "keystrokes", keystrokes);
        putFlag(p, "worldTweaks", worldTweaks);
        putFlag(p, "clickPearl", clickPearl);
        putFlag(p, "itemSwap", itemSwap);
        putFlag(p, "triggerBot", triggerBot);
        putFlag(p, "pills", showPills);
        putFlag(p, "compass", showCompass);
        putFlag(p, "modules", showModules);
        putFlag(p, "armor", showArmor);
        putFlag(p, "targetHud", showTargetHud);
        putFlag(p, "potions", showPotions);
        for (Map.Entry<String, int[]> en : offsets.entrySet()) {
            p.setProperty("o." + en.getKey() + ".x", String.valueOf(en.getValue()[0]));
            p.setProperty("o." + en.getKey() + ".y", String.valueOf(en.getValue()[1]));
        }
        try {
            Path path = configSlotPath(slot);
            Files.createDirectories(path.getParent());
            try (OutputStream out = Files.newOutputStream(path)) {
                p.store(out, MOD_NAME + " preset " + slot);
            }
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private static boolean loadConfig(int slot) {
        Path path = configSlotPath(slot);
        if (!Files.exists(path)) return false;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            p.load(in);
        } catch (Exception ex) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();

        for (Setting st : SETTINGS.values()) {
            String v = p.getProperty("s." + st.id);
            if (v == null) continue;
            try {
                st.value = Math.max(st.min, Math.min(st.max, Integer.parseInt(v.trim())));
            } catch (NumberFormatException ignored) {
            }
        }
        for (String key : offsets.keySet()) {
            try {
                int ox = Integer.parseInt(p.getProperty("o." + key + ".x", "0").trim());
                int oy = Integer.parseInt(p.getProperty("o." + key + ".y", "0").trim());
                offsets.put(key, new int[] {ox, oy});
            } catch (NumberFormatException ignored) {
            }
        }

        fullbright = getFlag(p, "fullbright", fullbright);
        hud = getFlag(p, "hud", hud);
        zoomEnabled = getFlag(p, "zoom", zoomEnabled);
        hitboxCustomizer = getFlag(p, "hitbox", hitboxCustomizer);
        renderTweaks = getFlag(p, "renderTweaks", renderTweaks);
        keystrokes = getFlag(p, "keystrokes", keystrokes);
        worldTweaks = getFlag(p, "worldTweaks", worldTweaks);
        clickPearl = getFlag(p, "clickPearl", clickPearl);
        itemSwap = getFlag(p, "itemSwap", itemSwap);
        triggerBot = getFlag(p, "triggerBot", triggerBot);
        showPills = getFlag(p, "pills", showPills);
        showCompass = getFlag(p, "compass", showCompass);
        showModules = getFlag(p, "modules", showModules);
        showArmor = getFlag(p, "armor", showArmor);
        showTargetHud = getFlag(p, "targetHud", showTargetHud);
        showPotions = getFlag(p, "potions", showPotions);
        boolean wantPerf = getFlag(p, "performance", performanceBoost);

        applyFullbright(mc);
        applyZoom(mc);
        if (wantPerf != performanceBoost) {
            performanceBoost = wantPerf;
            if (wantPerf) {
                savedOptions.clear();
                applyPerformance(mc, true);
            } else {
                applyPerformance(mc, false);
            }
        } else if (performanceBoost) {
            applyPerformance(mc, true);
        }

        saveSettings();
        saveOffsets();
        return true;
    }

    private static void deleteConfig(int slot) {
        try {
            Files.deleteIfExists(configSlotPath(slot));
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ сохранение

    private static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("thundervisual_hud.properties");
    }

    private static Path settingsPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("thundervisual_settings.properties");
    }

    private static Path bindsPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("thundervisual_binds.properties");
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
                props.store(out, MOD_NAME + " HUD offsets");
            }
        } catch (Exception ignored) {
        }
    }

    private static void loadSettings() {
        Path path = settingsPath();
        if (!Files.exists(path)) return;
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
            for (Setting s : SETTINGS.values()) {
                String v = props.getProperty(s.id);
                if (v == null) continue;
                try {
                    int n = Integer.parseInt(v.trim());
                    s.value = Math.max(s.min, Math.min(s.max, n));
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void saveSettings() {
        Properties props = new Properties();
        for (Setting s : SETTINGS.values()) {
            props.setProperty(s.id, String.valueOf(s.value));
        }
        try {
            Files.createDirectories(settingsPath().getParent());
            try (OutputStream out = Files.newOutputStream(settingsPath())) {
                props.store(out, MOD_NAME + " settings");
            }
        } catch (Exception ignored) {
        }
    }

    private static void loadBinds() {
        Path path = bindsPath();
        if (!Files.exists(path)) return;
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
            for (String id : props.stringPropertyNames()) {
                try {
                    int k = Integer.parseInt(props.getProperty(id).trim());
                    if (k != 0 && isSafeKeyCode(k)) binds.put(id, k);
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void saveBinds() {
        Properties props = new Properties();
        for (Map.Entry<String, Integer> e : binds.entrySet()) {
            props.setProperty(e.getKey(), String.valueOf(e.getValue()));
        }
        try {
            Files.createDirectories(bindsPath().getParent());
            try (OutputStream out = Files.newOutputStream(bindsPath())) {
                props.store(out, MOD_NAME + " binds");
            }
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ помощники отрисовки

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

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
