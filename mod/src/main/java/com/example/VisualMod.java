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
import java.util.function.BooleanSupplier;

/**
 * Визуальный мод в современном neo-glass стиле.
 * Меню: Правый Shift. Бинды: Правый Ctrl.
 * Левый клик по карточке включает функцию, правый открывает её настройки.
 */
public class VisualMod implements ClientModInitializer {
    // Современная тёмная палитра (ARGB)
    private static final int BACKDROP_DIM = 0x9907090F;
    private static final int MENU_BG = 0xF50B0E17;
    private static final int POPUP_BG = 0xFC0E121E;
    private static final int CARD_BG = 0xFF121726;
    private static final int CARD_HOVER = 0xFF192034;
    private static final int CARD_BORDER = 0xFF232C44;
    private static final int HAIRLINE = 0x26E2E8F0;
    private static final int TOGGLE_OFF_TRACK = 0xFF1E2538;
    private static final int TOGGLE_OFF_KNOB = 0xFF64748B;
    private static final int INK_DARK = 0xFF090C14;
    private static final int WHITE = 0xFFF8FAFC;
    private static final int GRAY = 0xFF94A3B8;
    private static final int GREEN = 0xFF34D399;
    private static final int YELLOW = 0xFFFBBF24;
    private static final int RED = 0xFFFB7185;

    private static final int MOUSE_M3 = 1000;
    private static final int MAX_SAFE_KEY = 346;
    private static final String MARKER_TEXT = "FT";

    // Эстетичные градиентные пары
    private static final String[] PALETTE_NAMES = {"Aurora", "Nebula", "Velvet", "Mint", "Solstice", "Pearl"};
    private static final int[][] PALETTES = {
        {0xFF38BDF8, 0xFFC084FC}, // Aurora: небесный циан -> мягкая сирень
        {0xFFF472B6, 0xFF818CF8}, // Nebula: розовый кварц -> индиго
        {0xFFA855F7, 0xFFEC4899}, // Velvet: глубокий фиолет -> маджента
        {0xFF2DD4BF, 0xFF34D399}, // Mint: бирюза -> изумруд
        {0xFFFB923C, 0xFFFACC15}, // Solstice: тёплый закат -> янтарь
        {0xFFE2E8F0, 0xFF94A3B8}  // Pearl: чистый жемчуг -> платина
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
        reg("hitbox", Setting.choice("hitbox.color", "Color", new String[] {"Theme", "Coral", "Mint", "White"}, 0));
        reg("hitbox", Setting.toggle("hitbox.3d", "3D Box", true));
        reg("hitbox", Setting.slider("hitbox.anim", "Animation", 0, 5, 2, "x"));
        reg("hitbox", Setting.toggle("hitbox.spin", "Marker Spin", false));

        reg("perf", Setting.slider("perf.render", "Render Distance", 4, 16, 6, " chunks"));
        reg("perf", Setting.slider("perf.sim", "Simulation Distance", 4, 12, 5, " chunks"));
        reg("perf", Setting.toggle("perf.fps", "Unlimited FPS", true));

        reg("tweaks", Setting.toggle("tweaks.fire", "No Fire Overlay", true));
        reg("tweaks", Setting.toggle("tweaks.nausea", "No Nausea Wobble", true));
        reg("tweaks", Setting.toggle("tweaks.hurt", "No Hurt Shake", true));

        reg("keys", Setting.slider("keys.size", "Size", 1, 3, 2, ""));
        reg("keys", Setting.choice("keys.pos", "Position", new String[] {"Left", "Right", "Bottom Left"}, 0));
        reg("keys", Setting.toggle("keys.mouse", "Mouse Buttons", true));
        reg("keys", Setting.toggle("keys.cps", "Show CPS", true));

        reg("world", Setting.choice("world.time", "Time", new String[] {"Off", "Sunrise", "Noon", "Sunset", "Night", "Midnight"}, 0));
        reg("world", Setting.choice("world.weather", "Weather", new String[] {"Off", "Clear", "Rain", "Storm"}, 0));

        reg("theme", Setting.choice("theme.palette", "Palette", PALETTE_NAMES, 0));
        reg("theme", Setting.slider("theme.opacity", "Glass Opacity", 25, 100, 76, "%"));
        reg("theme", Setting.slider("theme.speed", "Flow Speed", 0, 5, 2, "x"));

        reg("compass", Setting.slider("compass.width", "Width", 120, 260, 180, " px"));
        reg("target", Setting.slider("target.hold", "Hold Time", 1, 8, 2, " s"));

        reg("pearl", Setting.toggle("pearl.mouse", "Middle Mouse (M3)", true));
        reg("pearl", Setting.toggle("pearl.back", "Swap Back", true));
        reg("pearl", Setting.slider("pearl.delay", "Swap Back Delay", 1, 6, 2, " ticks"));
        reg("pearl", Setting.toggle("pearl.msg", "Chat Messages", true));

        reg("swap", Setting.choice("swap.sphere", "Sphere Match",
            new String[] {"Name (Sfera/Sphere)", "Player Head", "Name or Head"}, 2));
        reg("swap", Setting.toggle("swap.msg", "Chat Messages", true));

        reg("potions", Setting.choice("potions.pos", "Position", new String[] {"Left", "Right", "Bottom Left"}, 1));
        reg("potions", Setting.slider("potions.max", "Max Rows", 3, 12, 8, ""));
        reg("potions", Setting.choice("potions.sort", "Sort", new String[] {"Time", "Name"}, 0));
        reg("potions", Setting.toggle("potions.icons", "Icons", true));
        reg("potions", Setting.toggle("potions.warn", "Warn When Low", true));

        reg("trigger", Setting.choice("trigger.targets", "Targets",
            new String[] {"Players", "Players + Mobs", "All Living"}, 0));
        reg("trigger", Setting.slider("trigger.range", "Range", 3, 6, 3, " m"));
        reg("trigger", Setting.toggle("trigger.weapon", "Only With Weapon", false));
        reg("trigger", Setting.toggle("trigger.crits", "Crits Only", true));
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

    // Бинды
    private static final Map<String, Integer> binds = new LinkedHashMap<>();
    private static final Map<String, Boolean> bindDown = new HashMap<>();
    private static String capturingId = null;
    private static long captureStart = 0L;
    private static Method isKeyDownMethod = null;
    private static boolean isKeyDownResolved = false;
    private static boolean isKeyDownNeedsHandle = false;
    private static long windowHandleCache = 0L;

    // Информация о существе под прицелом
    private static LivingEntity targetEntity = null;
    private static LivingEntity shownFor = null;
    private static long targetSeenAt = 0;
    private static double targetAlpha = 0.0;
    private static double shownHealth = 0.0;

    // Подсветка цели при подходе
    private static LivingEntity nearbyTarget = null;
    private static double boxAlpha = 0.0;

    // Keystrokes
    private static final KeyMapping[] keyMaps = new KeyMapping[7];
    private static boolean keyMapsLoaded = false;
    private static final float[] keyAmt = new float[7];
    private static final boolean[] keyWas = new boolean[7];
    private static final Deque<Long> LEFT_CLICKS = new ArrayDeque<>();
    private static final Deque<Long> RIGHT_CLICKS = new ArrayDeque<>();

    // Смещения элементов HUD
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
            binds.put("swap", 342);
            dirtyBinds = true;
        }
        if (!binds.containsKey("_triggerR")) {
            binds.put("_triggerR", 1);
            binds.put("trigger", 82);
            dirtyBinds = true;
        }
        if (dirtyBinds) {
            saveBinds();
        }
        KeyMapping.Category category =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("visualmod", "main"));

        menuKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.visualmod.menu", InputConstants.KEY_RSHIFT, category));
        bindsKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.visualmod.binds", 345, category));
        pearlKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.visualmod.click_pearl", 302, category));

        ClientTickEvents.END_CLIENT_TICK.register(VisualMod::tick);

        HudElementRegistry.attachElementBefore(
            VanillaHudElements.CHAT,
            Identifier.fromNamespaceAndPath("visualmod", "info"),
            VisualMod::extractHud);
    }

    // ------------------------------------------------------------------ цвета и градиенты

    private static int accA() {
        int i = Math.max(0, Math.min(PALETTES.length - 1, S("theme.palette")));
        return PALETTES[i][0];
    }

    private static int accB() {
        int i = Math.max(0, Math.min(PALETTES.length - 1, S("theme.palette")));
        return PALETTES[i][1];
    }

    private static int panelBg() {
        int alpha = Math.max(0, Math.min(255, S("theme.opacity") * 255 / 100));
        return (alpha << 24) | 0x0B0E17;
    }

    private static int trackOn() {
        return lerpArgb(accA(), INK_DARK, 0.58);
    }

    private static int pulse(double phase) {
        int sp = S("theme.speed");
        if (sp <= 0) return accA();
        double t = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / (1300.0 / sp) + phase);
        return lerpArgb(accA(), accB(), t);
    }

    private static int gradientAt(double t) {
        double clamped = Math.max(0.0, Math.min(1.0, t));
        return lerpArgb(accA(), accB(), clamped);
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

    private static int hitColor() {
        switch (S("hitbox.color")) {
            case 1: return RED;
            case 2: return GREEN;
            case 3: return WHITE;
            default: return pulse(0);
        }
    }

    private static void fillGradH(GuiGraphicsExtractor g, int x, int y, int w, int h, int alpha) {
        if (w <= 0 || h <= 0) return;
        for (int i = 0; i < w; i++) {
            double t = w <= 1 ? 0.0 : (double) i / (w - 1);
            int rgb = gradientAt(t) & 0xFFFFFF;
            g.fill(x + i, y, x + i + 1, y + h, a((alpha << 24) | rgb));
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

    private static boolean isSafeKeyCode(int key) {
        if (key == MOUSE_M3) return true;
        return key >= 32 && key <= MAX_SAFE_KEY;
    }

    private static boolean rawKeyDown(Minecraft mc, int key) {
        if (mc == null || !isSafeKeyCode(key)) return false;
        if (key == MOUSE_M3) return isMiddleDown(mc);
        try {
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
                return (Boolean) isKeyDownMethod.invoke(null, windowHandleCache, key);
            }
            return (Boolean) isKeyDownMethod.invoke(null, win, key);
        } catch (Throwable t) {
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
            if (k == 256 || k == 261 || k == 259) continue;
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

    // ------------------------------------------------------------------ список функций (для биндов)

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
        l.add(new Feature("hand", "Custom Hand",
            () -> Minecraft.getInstance().options.mainHand().get() == HumanoidArm.LEFT,
            VisualMod::toggleCustomHand));
        l.add(new Feature("hitbox", "Target Aura ESP", () -> hitboxCustomizer, VisualMod::toggleHitbox));
        l.add(new Feature("zoom", "Zoom", () -> zoomEnabled, VisualMod::toggleZoom));
        l.add(new Feature("perf", "Performance Boost", () -> performanceBoost, VisualMod::togglePerformance));
        l.add(new Feature("tweaks", "Render Tweaks", () -> renderTweaks, VisualMod::toggleRenderTweaks));
        l.add(new Feature("keys", "Keystrokes", () -> keystrokes, VisualMod::toggleKeystrokes));
        l.add(new Feature("world", "World Tweaks", () -> worldTweaks, VisualMod::toggleWorldTweaks));
        l.add(new Feature("trigger", "TriggerBot", () -> triggerBot, VisualMod::toggleTriggerBot));
        l.add(new Feature("pearlon", "Click Pearl: Enable", () -> clickPearl, VisualMod::toggleClickPearl));
        l.add(new Feature("pearl", "Click Pearl: Throw", null, VisualMod::requestPearl));
        l.add(new Feature("swap", "Item Swap", null, VisualMod::requestSwap));
        l.add(new Feature("hud", "HUD Master", () -> hud, VisualMod::toggleHudMaster));
        l.add(new Feature("pills", "Status Bar", () -> showPills, VisualMod::togglePills));
        l.add(new Feature("compass", "Compass", () -> showCompass, VisualMod::toggleCompass));
        l.add(new Feature("modules", "ArrayList", () -> showModules, VisualMod::toggleModules));
        l.add(new Feature("armor", "Equipment HUD", () -> showArmor, VisualMod::toggleArmor));
        l.add(new Feature("target", "Target HUD", () -> showTargetHud, VisualMod::toggleTargetHud));
        l.add(new Feature("potions", "Effects HUD", () -> showPotions, VisualMod::togglePotions));
        l.add(new Feature("hudedit", "Move HUD Editor", null, VisualMod::openHudEditor));
        FEATURES = l;
        return l;
    }

    // ------------------------------------------------------------------ Item Swap (тотем <-> сфера)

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
            swapMsg("Item Swap: " + (wantTotem ? "no totem" : "no sphere") + " in inventory");
            return;
        }

        int menuSlot = slot < 9 ? 36 + slot : slot;
        if (containerSwap(mc, p, menuSlot, 40)) {
            swapMsg("Item Swap -> " + (wantTotem ? "Totem" : "Sphere"));
        } else {
            notifyPlayer("Item Swap: inventory click method not found");
        }
    }

    private static void requestSwap() {
        doItemSwap(Minecraft.getInstance());
    }

    private static void toggleItemSwap() {
        itemSwap = !itemSwap;
        notifyPlayer("Item Swap -> " + onOff(itemSwap) + " (set key in Binds menu: Right Ctrl)");
    }

    // ------------------------------------------------------------------ Click Pearl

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
                notifyPlayer("Click Pearl: no ender pearl in hotbar");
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
        notifyPlayer("Click Pearl -> " + onOff(clickPearl));
    }

    // ------------------------------------------------------------------ TriggerBot

    private static void toggleTriggerBot() {
        triggerBot = !triggerBot;
        if (!triggerBot) {
            restoreTriggerSlot(Minecraft.getInstance().player, true);
        }
        notifyPlayer("TriggerBot -> " + onOff(triggerBot));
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

    private static LivingEntity findTriggerTarget(Minecraft mc, LocalPlayer player, double maxDist) {
        Vec3 eyePos = player.getEyePosition(1.0F);
        Vec3 lookVec = player.getLookAngle();
        Vec3 endPos = eyePos.add(lookVec.scale(maxDist));
        AABB searchBox = player.getBoundingBox().expandTowards(lookVec.scale(maxDist)).inflate(0.6D);

        EntityHitResult hit = ProjectileUtil.getEntityHitResult(
            player,
            eyePos,
            endPos,
            searchBox,
            entity -> isValidTriggerTarget(player, entity),
            maxDist * maxDist
        );
        if (hit != null && hit.getEntity() instanceof LivingEntity living) {
            return living;
        }
        return null;
    }

    private static boolean isSpaceHeld(Minecraft mc) {
        return rawKeyDown(mc, 32) || mc.options.keyJump.isDown();
    }

    private static boolean canTriggerAttackNow(Minecraft mc, LocalPlayer player) {
        if (System.currentTimeMillis() - triggerLastClickMs < 180L) return false;
        if (player.getAttackStrengthScale(1.0F) < 0.92F) return false;
        if (S("trigger.space") == 1 && !isSpaceHeld(mc)) return false;

        if (S("trigger.crits") == 1) {
            return !player.onGround()
                && player.fallDistance > 0.0F
                && !player.onClimbable()
                && !player.isInWater()
                && !player.isInLava()
                && !player.hasEffect(MobEffects.BLINDNESS)
                && !player.isPassenger()
                && !player.getAbilities().flying;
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

        double maxDist = Math.max(2.5D, Math.min(S("trigger.range"), 6.0D));
        LivingEntity target = findTriggerTarget(mc, player, maxDist);
        if (target == null) return;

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

        if (!breakingShield && !canTriggerAttackNow(mc, player)) return;

        if (S("trigger.sprint") == 1 && player.isSprinting()) {
            mc.options.keySprint.setDown(false);
            player.setSprinting(false);
        }

        triggerLastClickMs = System.currentTimeMillis();
        mc.gameMode.attack(player, target);
        swingHand(player, InteractionHand.MAIN_HAND);
    }

    // ------------------------------------------------------------------ Camera & World Tweaks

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
        notifyPlayer("Render Tweaks -> " + onOff(renderTweaks));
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
        notifyPlayer("World Tweaks -> " + onOff(worldTweaks));
    }

    // ------------------------------------------------------------------ Performance Boost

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
            notifyPlayer("Performance Boost -> ON (" + savedOptions.size() + " settings)");
        } else {
            applyPerformance(mc, false);
            notifyPlayer("Performance Boost -> OFF");
        }
    }

    // ------------------------------------------------------------------ переключатели

    private static String onOff(boolean v) {
        return v ? "ON" : "OFF";
    }

    private static void notifyPlayer(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("[VisualMod] " + text));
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
        notifyPlayer("Hand -> " + (next == HumanoidArm.LEFT ? "LEFT" : "RIGHT"));
    }

    private static void toggleHitbox() {
        hitboxCustomizer = !hitboxCustomizer;
        notifyPlayer("Target Aura ESP -> " + onOff(hitboxCustomizer));
    }

    private static void toggleZoom() {
        zoomEnabled = !zoomEnabled;
        applyZoom(Minecraft.getInstance());
        notifyPlayer("Zoom -> " + onOff(zoomEnabled));
    }

    private static void toggleKeystrokes() {
        keystrokes = !keystrokes;
        notifyPlayer("Keystrokes -> " + onOff(keystrokes));
    }

    private static void toggleHudMaster() {
        hud = !hud;
        notifyPlayer("HUD -> " + onOff(hud));
    }

    private static void togglePills() {
        showPills = !showPills;
        notifyPlayer("Status Bar -> " + onOff(showPills));
    }

    private static void toggleCompass() {
        showCompass = !showCompass;
        notifyPlayer("Compass -> " + onOff(showCompass));
    }

    private static void toggleModules() {
        showModules = !showModules;
        notifyPlayer("ArrayList -> " + onOff(showModules));
    }

    private static void toggleArmor() {
        showArmor = !showArmor;
        notifyPlayer("Equipment HUD -> " + onOff(showArmor));
    }

    private static void toggleTargetHud() {
        showTargetHud = !showTargetHud;
        notifyPlayer("Target HUD -> " + onOff(showTargetHud));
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
        notifyPlayer("HUD positions reset");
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
        while (menuKey.consumeClick()) {
            openMenuNextTick = true;
        }
        boolean ctrlDown = rawKeyDown(mc, 345);
        if (ctrlDown && !ctrlWas) {
            openBindsNextTick = true;
        }
        ctrlWas = ctrlDown;
        while (bindsKey.consumeClick()) {
            openBindsNextTick = true;
        }

        if (openMenuNextTick) {
            openMenuNextTick = false;
            if (mc.player != null && getCurrentScreen(mc) == null) {
                openScreen(mc, new ModMenuScreen());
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

    // ------------------------------------------------------------------ примитивы отрисовки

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

    /** Тонкая градиентная рамка по контуру панели. */
    private static void gradFrame(GuiGraphicsExtractor g, int l, int t, int r, int b, int th, int alpha) {
        int w = r - l;
        int h = b - t;
        if (w <= 0 || h <= 0) return;
        fillGradH(g, l, t, w, th, alpha);
        fillGradH(g, l, b - th, w, th, alpha);
        int colL = a((alpha << 24) | (accA() & 0xFFFFFF));
        int colR = a((alpha << 24) | (accB() & 0xFFFFFF));
        g.fill(l, t, l + th, b, colL);
        g.fill(r - th, t, r, b, colR);
    }

    /** Мягкая внешняя подсветка вокруг карточки. */
    private static void softGlow(GuiGraphicsExtractor g, int l, int t, int r, int b, int alpha) {
        gradFrame(g, l - 1, t - 1, r + 1, b + 1, 1, Math.max(8, alpha / 3));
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
        if (showPills) drawPills(g, mc, p);
        if (showCompass) drawCompass(g, mc, p);
        if (showModules) drawModules(g, mc);
        if (showArmor) drawArmorHud(g, mc, p);
        if (showTargetHud) drawTargetHud(g, mc);
        if (showPotions) drawPotionsHud(g, mc, p);
        if (keystrokes) drawKeystrokes(g, mc);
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

        double halfW = nearbyTarget.getBbWidth() * 0.5 + 0.14;
        double height = nearbyTarget.getBbHeight() + 0.18;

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

        int boxW = Math.max(10, maxX - minX);
        int boxH = Math.max(10, maxY - minY);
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
            int border = a((0xE8 << 24) | (col & 0xFFFFFF));
            int fill = a((0x1E << 24) | (col & 0xFFFFFF));
            int style = S("hitbox.style");
            if (style == 0) {
                g.fill(left, top, right, bottom, fill);
                frame(g, left - 1, top - 1, right + 1, bottom + 1, 1, border);
            } else if (style == 1) {
                frame(g, left - 1, top - 1, right + 1, bottom + 1, 1, border);
            } else {
                int len = Math.max(5, Math.min(side / 3, 12));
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

        double grow = 0.86 + 0.14 * boxAlpha;
        double hw = (nearbyTarget.getBbWidth() * 0.5 + 0.08) * grow;
        double fullH = nearbyTarget.getBbHeight() + 0.08;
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
                double phase = time * 0.45 + k * 0.07;
                if (style == 2) {
                    drawLine(g, pa[0], pa[1], pa[0] + (pb[0] - pa[0]) * 0.25f, pa[1] + (pb[1] - pa[1]) * 0.25f,
                        2, phase, 0xF0, solid);
                    drawLine(g, pb[0], pb[1], pb[0] + (pa[0] - pb[0]) * 0.25f, pb[1] + (pa[1] - pb[1]) * 0.25f,
                        2, phase, 0xF0, solid);
                } else {
                    drawLine(g, pa[0], pa[1], pb[0], pb[1], 1, phase, 0xD8, solid);
                }
            }

            if (style == 0) {
                double f = 0.5 + 0.5 * Math.sin(time * 1.6);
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
                        drawLine(g, pa[0], pa[1], pb[0], pb[1], 1, time + ring * 0.5, 0x88, solid);
                    }
                }
                for (int i = 0; i < 8; i++) {
                    float[] cp = pts[i];
                    if (cp == null) continue;
                    int dx = Math.round(cp[0]);
                    int dy = Math.round(cp[1]);
                    g.fill(dx - 1, dy - 1, dx + 2, dy + 2, a(0xF0FFFFFF));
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
        float scale = (float) (0.78 + 0.22 * boxAlpha);
        float r = Math.max(13f, Math.min(52f, projH * 0.25f)) * scale;

        double speed = S("hitbox.anim") * 0.4;
        double time = System.currentTimeMillis() / 1000.0;
        float ang = S("hitbox.spin") == 1 ? (float) (time * speed * 0.65) : 0f;
        float cs = (float) Math.cos(ang);
        float sn = (float) Math.sin(ang);
        float cx = c[0];
        float cy = c[1];
        float breathe = (float) (0.5 + 0.5 * Math.sin(time * (1.5 + speed)));
        float gap = r * (0.14f + 0.20f * breathe);
        float arm = r * 0.36f;

        boolean themed = S("hitbox.color") == 0;
        int chevCol = (themed ? pulse(0) : hitColor()) & 0xFFFFFF;
        int diaCol = themed ? (accB() & 0xFFFFFF) : chevCol;

        extraAlpha = boxAlpha;
        try {
            float[][] dv = {{0f, -r}, {r, 0f}, {0f, r}, {-r, 0f}};
            for (int i = 0; i < 4; i++) {
                float[] pa = rotPt(dv[i][0], dv[i][1], cs, sn, cx, cy);
                float[] pb = rotPt(dv[(i + 1) % 4][0], dv[(i + 1) % 4][1], cs, sn, cx, cy);
                drawLine(g, pa[0], pa[1], pb[0], pb[1], 1, 0.0, 0xE6, diaCol);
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

            if (MARKER_TEXT != null && !MARKER_TEXT.isEmpty()) {
                Font font = mc.font;
                int tw = font.width(MARKER_TEXT);
                int th = font.lineHeight;
                int tx = Math.round(cx - tw / 2f);
                int ty = Math.round(cy - th / 2f + 1);
                g.fill(tx - 3, ty - 2, tx + tw + 3, ty + th + 1, a(0xC00B0E17));
                frame(g, tx - 3, ty - 2, tx + tw + 3, ty + th + 1, 1, a(0x45FFFFFF));
                g.text(font, MARKER_TEXT, tx, ty, a(WHITE), true);
            }
        } finally {
            extraAlpha = 1.0;
        }
    }

    // 1. Статус-бар: FPS + Ping и XYZ + Direction + Time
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

        String sFps = fps + " FPS";
        String sPing = ping + " ms";
        int w1 = 12 + font.width(sFps) + 12 + font.width(sPing) + 12;

        LocalTime now = LocalTime.now();
        String sTime = String.format(Locale.ROOT, "%02d:%02d", now.getHour(), now.getMinute());
        String sCoords = String.format(Locale.ROOT, "%.0f, %.0f, %.0f", p.getX(), p.getY(), p.getZ());
        String sDir = capitalize(p.getDirection().getName());
        int w2 = 12 + font.width(sCoords) + 12 + font.width(sDir) + 12 + font.width(sTime) + 12;

        int[] o = off("pills");
        int x1 = 8 + o[0];
        int y1 = 8 + o[1];
        int x2 = 8 + o[0];
        int y2 = 27 + o[1];

        live("pills", x1, y1, Math.max(w1, w2), (y2 + 16) - y1);

        pill(g, x1, y1, w1, 16);
        int cx = x1 + 11;
        g.text(font, sFps, cx, y1 + 4, a(pulse(0)), true);
        int sep1 = cx + font.width(sFps) + 6;
        g.fill(sep1, y1 + 4, sep1 + 1, y1 + 12, a(HAIRLINE));
        cx = sep1 + 6;
        g.text(font, sPing, cx, y1 + 4, a(pingColor), true);

        pill(g, x2, y2, w2, 16);
        cx = x2 + 11;
        g.text(font, sCoords, cx, y2 + 4, a(WHITE), true);
        int sep2 = cx + font.width(sCoords) + 6;
        g.fill(sep2, y2 + 4, sep2 + 1, y2 + 12, a(HAIRLINE));
        cx = sep2 + 6;
        g.text(font, sDir, cx, y2 + 4, a(pulse(1.2)), true);
        int sep3 = cx + font.width(sDir) + 6;
        g.fill(sep3, y2 + 4, sep3 + 1, y2 + 12, a(HAIRLINE));
        cx = sep3 + 6;
        g.text(font, sTime, cx, y2 + 4, a(GRAY), true);
    }

    private static void pill(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, a(panelBg()));
        fillGradH(g, x, y, w, 2, 0xD8);
        frame(g, x, y, x + w, y + h, 1, a(HAIRLINE));
    }

    // 2. Компас сверху по центру
    private static void drawCompass(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        Font font = mc.font;
        int[] o = off("compass");
        int cx = mc.getWindow().getGuiScaledWidth() / 2 + o[0];
        int w = S("compass.width");
        int h = 19;
        int x = cx - w / 2;
        int y = 8 + o[1];

        live("compass", x, y, w, h);
        g.fill(x, y, x + w, y + h, a(panelBg()));
        fillGradH(g, x, y, w, 1, 0xCC);
        frame(g, x, y, x + w, y + h, 1, a(HAIRLINE));

        double heading = (((double) p.getYRot() + 180.0) % 360.0 + 360.0) % 360.0;
        double maxAngle = 75.0;
        double ppd = (w / 2.0 - 9) / maxAngle;
        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

        for (int i = 0; i < names.length; i++) {
            double delta = ((i * 45.0 - heading + 540.0) % 360.0) - 180.0;
            if (Math.abs(delta) > maxAngle) continue;
            int tx = cx + (int) (delta * ppd);
            String name = names[i];
            int col = name.equals("N") ? RED : (name.length() == 1 ? WHITE : GRAY);
            g.text(font, name, tx - font.width(name) / 2, y + 6, a(col), true);
        }

        g.fill(cx, y + 1, cx + 1, y + 5, a(pulse(0)));
        g.fill(cx, y + h - 5, cx + 1, y + h - 1, a(pulse(0)));
    }

    // 3. Список активных модулей справа сверху
    private static void drawModules(GuiGraphicsExtractor g, Minecraft mc) {
        Font font = mc.font;
        List<String> list = new ArrayList<>();
        if (triggerBot) list.add("TriggerBot");
        if (hitboxCustomizer) list.add("Target Aura ESP");
        if (fullbright) list.add("Full Bright");
        if (zoomEnabled) list.add("Zoom");
        if (performanceBoost) list.add("Performance Boost");
        if (renderTweaks) list.add("Render Tweaks");
        if (worldTweaks) list.add("World Tweaks");
        if (clickPearl) list.add("Click Pearl");
        list.add(mc.options.mainHand().get() == HumanoidArm.LEFT ? "Hand: Left" : "Hand: Right");
        list.sort((s1, s2) -> Integer.compare(font.width(s2), font.width(s1)));

        int[] o = off("modules");
        int screenW = mc.getWindow().getGuiScaledWidth();
        int y = 8 + o[1];
        int startY = y;
        int maxW = 0;
        int n = Math.max(1, list.size());
        for (int i = 0; i < list.size(); i++) {
            String s = list.get(i);
            int w = font.width(s) + 14;
            maxW = Math.max(maxW, w);
            int x = screenW - 8 - w + o[0];
            int barCol = gradientAt((double) i / Math.max(1, n - 1));
            g.fill(x, y, x + w, y + 14, a(panelBg()));
            g.fill(x + w - 2, y, x + w, y + 14, a((0xF0 << 24) | (barCol & 0xFFFFFF)));
            g.text(font, s, x + 6, y + 3, a(WHITE), true);
            y += 15;
        }
        live("modules", screenW - 8 - maxW + o[0], startY, maxW, Math.max(14, y - 1 - startY));
    }

    // 4. Экипировка и руки справа снизу
    private static void drawArmorHud(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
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

        int slotW = 25;
        int gap = 3;
        int w = shown.size() * slotW + (shown.size() - 1) * gap + 10;
        int h = 30;
        int[] o = off("armor");
        int x = mc.getWindow().getGuiScaledWidth() - w - 8 + o[0];
        int y = mc.getWindow().getGuiScaledHeight() - h - 8 + o[1];

        live("armor", x, y, w, h);
        g.fill(x, y, x + w, y + h, a(panelBg()));
        fillGradH(g, x, y, w, 1, 0xCC);
        frame(g, x, y, x + w, y + h, 1, a(HAIRLINE));

        for (int i = 0; i < shown.size(); i++) {
            ItemStack s = shown.get(i);
            int sx = x + 5 + i * (slotW + gap);
            int sy = y + 4;

            g.item(s, sx + 4, sy);

            if (s.isDamageableItem()) {
                int max = Math.max(1, s.getMaxDamage());
                int left = Math.max(0, max - s.getDamageValue());
                int pct = (int) Math.round(100.0 * left / max);
                int color = pct > 50 ? GREEN : (pct > 25 ? YELLOW : RED);

                String label = pct + "%";
                g.text(font, label, sx + (slotW - font.width(label)) / 2, sy + 17, a(color), true);
            } else {
                String cnt = String.valueOf(s.getCount());
                g.text(font, cnt, sx + slotW - 2 - font.width(cnt), sy + 17, a(WHITE), true);
            }
        }
    }

    // 5. Карточка цели под прицелом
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

    private static void drawTargetHud(GuiGraphicsExtractor g, Minecraft mc) {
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

        int w = Math.max(146, 46 + Math.max(font.width(name), font.width(hpText) + 10 + font.width(pct)) + 10);
        int h = 42;
        int[] o = off("target");
        int x = mc.getWindow().getGuiScaledWidth() / 2 + 14 + o[0];
        int y = mc.getWindow().getGuiScaledHeight() / 2 + 14 + o[1];

        extraAlpha = targetAlpha;
        try {
            g.fill(x, y, x + w, y + h, a(panelBg()));
            gradFrame(g, x, y, x + w, y + h, 1, 0xD8);

            int hs = 30;
            int hx = x + 6;
            int hy = y + 6;
            boolean face = drawFace(g, e, hx, hy, hs);
            if (face) {
                int fade = (int) ((1.0 - targetAlpha) * 255.0);
                if (fade > 4) {
                    g.fill(hx, hy, hx + hs, hy + hs, (fade << 24) | 0x0B0E17);
                }
            } else {
                g.fill(hx, hy, hx + hs, hy + hs, a(0x90182035));
                String letter = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
                g.text(font, letter, hx + (hs - font.width(letter)) / 2, hy + (hs - 8) / 2 + 1, a(pulse(0)), true);
            }
            frame(g, hx, hy, hx + hs, hy + hs, 1, a(HAIRLINE));

            int tx = x + 42;
            g.text(font, name, tx, y + 6, a(WHITE), true);
            g.text(font, hpText, tx, y + 18, a(GRAY), true);
            g.text(font, pct, x + w - 8 - font.width(pct), y + 18, a(hpColor), true);

            int bx = tx;
            int bw = w - 42 - 8;
            int bh = 5;
            int by = y + 31;
            g.fill(bx, by, bx + bw, by + bh, a(0x35FFFFFF));
            int trailW = (int) (bw * trailFrac);
            int fillW = (int) (bw * realFrac);
            if (realFrac > 0.0 && fillW < 2) fillW = 2;
            if (trailW > fillW) {
                g.fill(bx + fillW, by, bx + trailW, by + bh, a(0xB8FB7185));
            }
            fillGradH(g, bx, by, fillW, bh, 0xF8);
        } finally {
            extraAlpha = 1.0;
        }
    }

    // 6. Активные эффекты зелий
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
        if (pos == 0) return new int[] {8, 48};
        if (pos == 2) return new int[] {8, sh - h - 8};
        return new int[] {sw - w - 8, (sh - h) / 2};
    }

    private static void drawPotionsHud(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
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

        int iconW = icons ? 10 + 5 : 0;
        int w = Math.max(106, 8 + iconW + nameW + 12 + timeW + 8);
        int rowH = 14;
        int h = 6 + 11 + 4 + n * rowH + 3;

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int[] base = potionsBase(w, h, sw, sh);
        int[] o = off("potions");
        int x = base[0] + o[0];
        int y = base[1] + o[1];

        live("potions", x, y, w, h);
        g.fill(x, y, x + w, y + h, a(panelBg()));
        fillGradH(g, x, y, w, 2, 0xCC);
        frame(g, x, y, x + w, y + h, 1, a(HAIRLINE));

        g.text(font, "Effects", x + 8, y + 6, a(WHITE), true);
        g.fill(x + 8, y + 18, x + w - 8, y + 19, a(HAIRLINE));

        int ry = y + 21;
        for (int i = 0; i < n; i++) {
            PotionEntry e = list.get(i);
            int rowY = ry + i * rowH;

            if (icons) {
                boolean ok = drawEffectSprite(g, e.path, x + 8, rowY + 1, 10);
                if (!ok) {
                    int col = e.kind == 1 ? RED : (e.kind == 2 ? GRAY : GREEN);
                    g.fill(x + 8, rowY + 2, x + 18, rowY + 11, a(col));
                }
            }

            g.text(font, names[i], x + 8 + iconW, rowY + 2, a(WHITE), true);

            boolean low = warn && !e.infinite && e.ticks < 200;
            int tc = low ? RED : GRAY;
            g.text(font, times[i], x + w - 8 - font.width(times[i]), rowY + 2, a(tc), true);
        }
    }

    // 7. Keystrokes (WASD + мышь + CPS + пробел)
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

    private static void keyBox(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                               String label, float amt) {
        int bg = lerpArgb(panelBg(), pulse(0), amt * 0.72);
        g.fill(x, y, x + w, y + h, a(bg));
        if (amt > 0.15f) {
            fillGradH(g, x, y, w, 2, (int) (amt * 240));
            frame(g, x, y, x + w, y + h, 1, a(pulse(0)));
        } else {
            frame(g, x, y, x + w, y + h, 1, a(HAIRLINE));
        }
        int fg = amt > 0.28f ? INK_DARK : WHITE;
        if (label.isEmpty()) {
            int bw = w / 3;
            g.fill(x + (w - bw) / 2, y + h / 2, x + (w + bw) / 2, y + h / 2 + 1, a(fg));
        } else {
            g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2 + 1, a(fg), amt <= 0.28f);
        }
    }

    private static int[] keysSize() {
        int k = 16 + 4 * Math.max(1, Math.min(3, S("keys.size")));
        int gap = 3;
        int totalW = k * 3 + gap * 2;
        boolean mouse = S("keys.mouse") == 1;
        int mouseH = (int) (k * 0.78);
        int spaceH = (int) (k * 0.50);
        int totalH = k * 2 + gap + (mouse ? gap + mouseH : 0) + gap + spaceH;
        return new int[] {totalW, totalH, k, gap, mouseH, spaceH};
    }

    private static int[] keysBase(int totalW, int totalH, int sw, int sh) {
        int pos = S("keys.pos");
        int x0 = pos == 1 ? sw - totalW - 8 : 8;
        int y0 = pos == 2 ? sh - totalH - 8 : (sh - totalH) / 2 + 24;
        return new int[] {x0, y0};
    }

    private static void drawKeystrokes(GuiGraphicsExtractor g, Minecraft mc) {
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

        keyBox(g, font, x0 + k + gap, y0, k, k, "W", keyAmt[0]);
        int y1 = y0 + k + gap;
        keyBox(g, font, x0, y1, k, k, "A", keyAmt[1]);
        keyBox(g, font, x0 + k + gap, y1, k, k, "S", keyAmt[2]);
        keyBox(g, font, x0 + 2 * (k + gap), y1, k, k, "D", keyAmt[3]);

        int y = y1 + k + gap;
        if (mouse) {
            int w = (totalW - gap) / 2;
            String l = showCps ? "LMB " + LEFT_CLICKS.size() : "LMB";
            String r = showCps ? "RMB " + RIGHT_CLICKS.size() : "RMB";
            keyBox(g, font, x0, y, w, mouseH, l, keyAmt[5]);
            keyBox(g, font, x0 + w + gap, y, totalW - w - gap, mouseH, r, keyAmt[6]);
            y += mouseH + gap;
        }
        keyBox(g, font, x0, y, totalW, spaceH, "", keyAmt[4]);
    }

    // ------------------------------------------------------------------ меню (правый Shift)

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
        final boolean enabled;
        final Runnable onToggle;
        final String featureId;
        int x, y, w, h;

        ToggleEntry(String title, boolean enabled, Runnable onToggle, String featureId) {
            this.title = title;
            this.enabled = enabled;
            this.onToggle = onToggle;
            this.featureId = featureId;
        }
    }

    private static final class ModMenuScreen extends Screen {
        private final List<ToggleEntry> entries = new ArrayList<>();
        private final List<SettingRow> rows = new ArrayList<>();
        private String openFeature = null;
        private int[] popupRect = null;
        private SettingRow dragRow = null;
        private boolean leftWasDown = isLeftDown(Minecraft.getInstance());
        private boolean rightWasDown = isRightDown(Minecraft.getInstance());
        private final List<int[]> slotHits = new ArrayList<>();
        private int confirmDelSlot = -1;
        private long confirmDelAt = 0L;
        private String cfgMsg = "";
        private long cfgMsgAt = 0L;

        private ModMenuScreen() {
            super(Component.literal("VisualMod"));
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        private void flash(String text) {
            cfgMsg = text;
            cfgMsgAt = System.currentTimeMillis();
        }

        private void rebuildEntries() {
            entries.clear();
            Minecraft mc = Minecraft.getInstance();
            entries.add(new ToggleEntry("Full Bright", fullbright, VisualMod::toggleFullbright, "fullbright"));
            entries.add(new ToggleEntry("Custom Hand",
                mc.options.mainHand().get() == HumanoidArm.LEFT, VisualMod::toggleCustomHand, null));
            entries.add(new ToggleEntry("Target Aura ESP", hitboxCustomizer, VisualMod::toggleHitbox, "hitbox"));
            entries.add(new ToggleEntry("Zoom", zoomEnabled, VisualMod::toggleZoom, "zoom"));
            entries.add(new ToggleEntry("Performance Boost", performanceBoost, VisualMod::togglePerformance, "perf"));
            entries.add(new ToggleEntry("Render Tweaks", renderTweaks, VisualMod::toggleRenderTweaks, "tweaks"));
            entries.add(new ToggleEntry("Keystrokes", keystrokes, VisualMod::toggleKeystrokes, "keys"));
            entries.add(new ToggleEntry("World Tweaks", worldTweaks, VisualMod::toggleWorldTweaks, "world"));
            entries.add(new ToggleEntry("TriggerBot", triggerBot, VisualMod::toggleTriggerBot, "trigger"));
            entries.add(new ToggleEntry("Click Pearl", clickPearl, VisualMod::toggleClickPearl, "pearl"));
            entries.add(new ToggleEntry("Item Swap", itemSwap, VisualMod::toggleItemSwap, "swap"));
            entries.add(new ToggleEntry("Appearance & HUD", hud, VisualMod::toggleHudMaster, "theme"));
            entries.add(new ToggleEntry("Status Bar", showPills, VisualMod::togglePills, null));
            entries.add(new ToggleEntry("Compass", showCompass, VisualMod::toggleCompass, "compass"));
            entries.add(new ToggleEntry("ArrayList", showModules, VisualMod::toggleModules, null));
            entries.add(new ToggleEntry("Equipment HUD", showArmor, VisualMod::toggleArmor, null));
            entries.add(new ToggleEntry("Target HUD", showTargetHud, VisualMod::toggleTargetHud, "target"));
            entries.add(new ToggleEntry("Effects HUD", showPotions, VisualMod::togglePotions, "potions"));
            entries.add(new ToggleEntry("Keybinds (R-Ctrl)", false, VisualMod::openBinds, null));
            entries.add(new ToggleEntry("Move HUD", false, VisualMod::openHudEditor, null));
            entries.add(new ToggleEntry("Reset HUD", false, VisualMod::resetHudOffsets, null));
        }

        private void cfgButton(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                               String label, boolean enabled, int mx, int my) {
            boolean hov = enabled && mx >= x && mx <= x + w && my >= y && my <= y + h;
            int bg = !enabled ? 0x38182032 : (hov ? accA() : 0x80212A42);
            g.fill(x, y, x + w, y + h, bg);
            frame(g, x, y, x + w, y + h, 1, hov ? WHITE : HAIRLINE);
            int col = !enabled ? 0xFF64748B : (hov ? INK_DARK : WHITE);
            g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2 + 1, col, false);
        }

        private void drawConfigSlots(GuiGraphicsExtractor g, Font font, int x0, int y0, int totalW,
                                     int mouseX, int mouseY) {
            slotHits.clear();
            if (confirmDelSlot >= 0 && System.currentTimeMillis() - confirmDelAt > 3000L) {
                confirmDelSlot = -1;
            }
            int gapX = 8;
            int gapY = 5;
            int slotH = 19;
            int slotW = (totalW - gapX) / 2;
            for (int i = 0; i < CONFIG_SLOTS; i++) {
                int slot = i + 1;
                int sx = x0 + (i % 2) * (slotW + gapX);
                int sy = y0 + (i / 2) * (slotH + gapY);
                boolean exists = configExists(slot);

                g.fill(sx, sy, sx + slotW, sy + slotH, exists ? 0xC413192B : 0x700F1422);
                frame(g, sx, sy, sx + slotW, sy + slotH, 1, exists ? 0x4594A3B8 : HAIRLINE);

                String title = "#" + slot + (exists ? " " + configDate(slot) : " empty");
                g.text(font, title, sx + 6, sy + 5, exists ? WHITE : GRAY, false);

                int bw = 27;
                int bh = 13;
                int by = sy + 3;
                int xDel = sx + slotW - 4 - bw;
                int xLoad = xDel - 3 - bw;
                int xSave = xLoad - 3 - bw;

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
                flash(saveConfig(slot) ? "Config #" + slot + " saved" : "Config #" + slot + ": save failed");
            } else if (action == 1) {
                confirmDelSlot = -1;
                flash(loadConfig(slot) ? "Config #" + slot + " loaded" : "Config #" + slot + ": load failed");
            } else if (confirmDelSlot == slot) {
                deleteConfig(slot);
                confirmDelSlot = -1;
                flash("Config #" + slot + " deleted");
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
            rebuildEntries();
            rows.clear();
            popupRect = null;
            slotHits.clear();

            Font font = minecraft.font;
            int cols = 3;
            int rowH = 23;
            int gap = 7;
            int rowsCount = (entries.size() + cols - 1) / cols;

            int panelW = Math.min(width - 24, 524);
            int cfgTopOffset = 38 + rowsCount * (rowH + gap) + 5;
            int cfgBlockH = 3 * (19 + 5) + 14;
            int panelH = Math.min(height - 24, cfgTopOffset + cfgBlockH + 20);
            int px = (width - panelW) / 2;
            int py = (height - panelH) / 2;

            g.fill(0, 0, width, height, BACKDROP_DIM);
            softGlow(g, px, py, px + panelW, py + panelH, 0x90);
            g.fill(px, py, px + panelW, py + panelH, MENU_BG);
            gradFrame(g, px, py, px + panelW, py + panelH, 1, 0xE0);
            fillGradH(g, px + 1, py + 1, panelW - 2, 2, 0xF0);

            g.text(font, "VisualMod", px + 14, py + 12, WHITE, true);
            String hint = "LMB: toggle   RMB: settings   R-Ctrl: binds";
            g.text(font, hint, px + panelW - 14 - font.width(hint), py + 12, GRAY, false);

            int cardW = (panelW - 28 - gap * (cols - 1)) / cols;
            for (int i = 0; i < entries.size(); i++) {
                ToggleEntry entry = entries.get(i);
                int col = i % cols;
                int row = i / cols;
                int cx = px + 14 + col * (cardW + gap);
                int cy = py + 38 + row * (rowH + gap);
                entry.x = cx;
                entry.y = cy;
                entry.w = cardW;
                entry.h = rowH;

                boolean hovered = mouseX >= cx && mouseX <= cx + cardW && mouseY >= cy && mouseY <= cy + rowH;
                g.fill(cx, cy, cx + cardW, cy + rowH, hovered ? CARD_HOVER : CARD_BG);
                if (hovered) {
                    gradFrame(g, cx, cy, cx + cardW, cy + rowH, 1, 0xE8);
                } else {
                    frame(g, cx, cy, cx + cardW, cy + rowH, 1, CARD_BORDER);
                }

                g.text(font, entry.title, cx + 9, cy + 7, entry.enabled ? WHITE : GRAY, entry.enabled);

                int swW = 24;
                int swH = 12;
                int swX = cx + cardW - 8 - swW;
                int swY = cy + (rowH - swH) / 2;
                g.fill(swX, swY, swX + swW, swY + swH, entry.enabled ? trackOn() : TOGGLE_OFF_TRACK);
                frame(g, swX, swY, swX + swW, swY + swH, 1, entry.enabled ? pulse(0) : HAIRLINE);
                int knobX = entry.enabled ? (swX + swW - swH + 2) : (swX + 2);
                g.fill(knobX, swY + 2, knobX + swH - 4, swY + swH - 2, entry.enabled ? WHITE : TOGGLE_OFF_KNOB);
            }

            int cfgY = py + cfgTopOffset;
            if (cfgY + 10 < py + panelH - 14) {
                g.fill(px + 14, cfgY, px + panelW - 14, cfgY + 1, HAIRLINE);
                g.text(font, "Presets", px + 14, cfgY + 4, GRAY, false);
                if (System.currentTimeMillis() - cfgMsgAt < 3000L && !cfgMsg.isEmpty()) {
                    g.text(font, cfgMsg, px + panelW - 14 - font.width(cfgMsg), cfgY + 4, GREEN, false);
                }
                if (cfgY + 14 + 3 * 24 <= py + panelH - 10) {
                    drawConfigSlots(g, font, px + 14, cfgY + 14, panelW - 28, mouseX, mouseY);
                }
            }

            g.text(font, "ESC to close", px + 14, py + panelH - 13, GRAY, false);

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

        private void drawPopup(GuiGraphicsExtractor g, Font font, int panelX, int panelY, int panelW, int panelH,
                               int mouseX, int mouseY) {
            if (openFeature == null) return;
            List<Setting> list = FEATURE_SETTINGS.get(openFeature);
            ToggleEntry anchor = null;
            for (ToggleEntry e : entries) {
                if (openFeature.equals(e.featureId)) {
                    anchor = e;
                    break;
                }
            }
            if (list == null || list.isEmpty() || anchor == null) {
                openFeature = null;
                return;
            }

            boolean hint = "pearl".equals(openFeature) || "swap".equals(openFeature);
            int pw = 220;
            int rowStep = 22;
            int ph = 25 + list.size() * rowStep + (hint ? 14 : 0) + 6;
            int px = Math.max(panelX + 6, Math.min(anchor.x, panelX + panelW - pw - 6));
            int py = anchor.y + anchor.h + 4;
            if (py + ph > panelY + panelH - 6) {
                py = Math.max(panelY + 6, anchor.y - ph - 4);
            }
            popupRect = new int[] {px, py, pw, ph};

            softGlow(g, px, py, px + pw, py + ph, 0x80);
            g.fill(px, py, px + pw, py + ph, POPUP_BG);
            gradFrame(g, px, py, px + pw, py + ph, 1, 0xE0);
            g.text(font, anchor.title, px + 10, py + 7, WHITE, true);
            g.fill(px + 9, py + 19, px + pw - 9, py + 20, HAIRLINE);

            int ry = py + 23;
            for (Setting s : list) {
                SettingRow r = new SettingRow(s);
                r.x = px;
                r.y = ry;
                r.w = pw;
                r.h = rowStep;
                rows.add(r);

                boolean hov = mouseX >= px && mouseX <= px + pw && mouseY >= ry && mouseY < ry + rowStep;
                if (hov) {
                    g.fill(px + 5, ry, px + pw - 5, ry + rowStep, 0x16FFFFFF);
                }
                g.text(font, s.label, px + 10, ry + 3, hov ? WHITE : GRAY, false);

                if (s.type == Setting.SLIDER) {
                    String v = s.display();
                    g.text(font, v, px + pw - 10 - font.width(v), ry + 3, accA(), false);
                    int trackX = px + 10;
                    int trackW = pw - 20;
                    int ty = ry + 15;
                    r.trackX = trackX;
                    r.trackW = trackW;
                    g.fill(trackX, ty, trackX + trackW, ty + 3, 0x35FFFFFF);
                    double frac = (s.value - s.min) / (double) Math.max(1, s.max - s.min);
                    int fw = (int) (trackW * frac);
                    fillGradH(g, trackX, ty, fw, 3, 0xF8);
                    g.fill(trackX + fw - 2, ty - 1, trackX + fw + 2, ty + 4, WHITE);
                } else if (s.type == Setting.CHOICE) {
                    String v = "< " + s.display() + " >";
                    g.text(font, v, px + pw - 10 - font.width(v), ry + 3, accA(), false);
                } else {
                    boolean on = s.value == 1;
                    int swW = 22;
                    int swH = 10;
                    int swX = px + pw - 10 - swW;
                    int swY = ry + 2;
                    g.fill(swX, swY, swX + swW, swY + swH, on ? trackOn() : TOGGLE_OFF_TRACK);
                    int knobX = on ? (swX + swW - swH + 2) : (swX + 2);
                    g.fill(knobX, swY + 2, knobX + swH - 4, swY + swH - 2, on ? WHITE : TOGGLE_OFF_KNOB);
                }
                ry += rowStep;
            }

            if (hint) {
                g.text(font, "Key: Binds menu (R-Ctrl)", px + 10, ry + 3, GRAY, false);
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

            for (int[] hit : slotHits) {
                if (mx >= hit[0] && mx <= hit[0] + hit[2] && my >= hit[1] && my <= hit[1] + hit[3]) {
                    if (debounce()) return true;
                    runSlotAction(hit[4], hit[5]);
                    return true;
                }
            }

            for (ToggleEntry entry : entries) {
                if (mx >= entry.x && mx <= entry.x + entry.w && my >= entry.y && my <= entry.y + entry.h) {
                    if (debounce()) return true;
                    if (button == 1) {
                        if (entry.featureId != null) {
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

    // ------------------------------------------------------------------ меню биндов (правый Ctrl)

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
            int panelW = Math.min(width - 28, 468);
            int panelH = Math.min(height - 28, 44 + rowsN * 22 + 20);
            int px = (width - panelW) / 2;
            int py = (height - panelH) / 2;

            int avail = panelH - 44 - 20;
            int rowH = Math.max(14, Math.min(18, avail / rowsN - gap));

            g.fill(0, 0, width, height, BACKDROP_DIM);
            softGlow(g, px, py, px + panelW, py + panelH, 0x80);
            g.fill(px, py, px + panelW, py + panelH, MENU_BG);
            gradFrame(g, px, py, px + panelW, py + panelH, 1, 0xE0);
            fillGradH(g, px + 1, py + 1, panelW - 2, 2, 0xF0);

            g.text(font, "Keybinds", px + 14, py + 11, WHITE, true);
            String foot = capturingId != null
                ? "Press key or M3...   ESC cancel"
                : "LMB: bind   RMB: clear   ESC: back";
            g.text(font, foot, px + panelW - 14 - font.width(foot), py + 11, GRAY, false);

            nameRects.clear();
            boxRects.clear();

            int gridTop = py + 29;
            int padX = 14;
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
                g.fill(cx, cy, cx + cardW, cy + rowH, hovered ? CARD_HOVER : CARD_BG);
                frame(g, cx, cy, cx + cardW, cy + rowH, 1, hovered ? pulse(0) : CARD_BORDER);
                int textY = cy + (rowH - 8) / 2 + 1;
                g.text(font, f.title, cx + 8, textY, on ? WHITE : GRAY, on);

                int bw = 48;
                int bh = rowH - 4;
                int bx = cx + cardW - bw - 3;
                int by = cy + 2;
                boolean capturing = f.id.equals(capturingId);
                Integer key = binds.get(f.id);
                int bound = (key == null || !isSafeKeyCode(key)) ? 0 : key;
                int boxCol = capturing ? pulse(0) : (bound != 0 ? trackOn() : TOGGLE_OFF_TRACK);
                g.fill(bx, by, bx + bw, by + bh, boxCol);
                frame(g, bx, by, bx + bw, by + bh, 1, bound != 0 || capturing ? pulse(0) : HAIRLINE);
                String label = capturing ? "..." : keyName(bound);
                int labelCol = capturing ? INK_DARK : (bound != 0 ? WHITE : GRAY);
                g.text(font, label, bx + (bw - font.width(label)) / 2, by + (bh - 8) / 2 + 1, labelCol, false);

                nameRects.add(new int[] {cx, cy, cardW - bw - 6, rowH});
                boxRects.add(new int[] {bx, by, bw, bh});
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
            case "pills": return "Status Bar";
            case "compass": return "Compass";
            case "modules": return "ArrayList";
            case "armor": return "Equipment";
            case "target": return "Target HUD";
            case "potions": return "Effects";
            default: return "Keystrokes";
        }
    }

    private static int[] fallbackRect(String id, int sw, int sh) {
        int[] o = off(id);
        switch (id) {
            case "pills":
                return new int[] {8 + o[0], 8 + o[1], 144, 35};
            case "compass": {
                int w = S("compass.width");
                return new int[] {sw / 2 - w / 2 + o[0], 8 + o[1], w, 19};
            }
            case "modules":
                return new int[] {sw - 8 - 84 + o[0], 8 + o[1], 84, 44};
            case "armor":
                return new int[] {sw - 8 - 124 + o[0], sh - 8 - 30 + o[1], 124, 30};
            case "target":
                return new int[] {sw / 2 + 14 + o[0], sh / 2 + 14 + o[1], 146, 42};
            case "potions": {
                int[] b = potionsBase(112, 62, sw, sh);
                return new int[] {b[0] + o[0], b[1] + o[1], 112, 62};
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
            super(Component.literal("Move HUD"));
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
            g.fill(x, y, x + w, y + h, hov ? accA() : MENU_BG);
            frame(g, x, y, x + w, y + h, 1, hov ? WHITE : pulse(0));
            g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2 + 1, hov ? INK_DARK : WHITE, false);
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
                int fillCol = ((dragging ? 0x52 : (hover ? 0x3C : 0x22)) << 24) | (accA() & 0xFFFFFF);
                g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], fillCol);
                frame(g, r[0], r[1], r[0] + r[2], r[1] + r[3], selected ? 2 : 1, selected ? WHITE : accA());

                String label = hudName(id);
                int lw = font.width(label);
                int ly = r[1] - 11 >= 0 ? r[1] - 11 : r[1] + r[3] + 2;
                int lx = Math.max(2, Math.min(sw - lw - 4, r[0]));
                g.fill(lx - 2, ly - 1, lx + lw + 2, ly + 9, POPUP_BG);
                g.text(font, label, lx, ly, selected ? WHITE : GRAY, false);
            }

            String hint1 = "Drag with LMB   |   RMB: reset   |   Tab: select   |   Arrows: move";
            int hw = font.width(hint1);
            int hy = sh - 44;
            g.fill((sw - hw) / 2 - 6, hy - 3, (sw + hw) / 2 + 6, hy + 11, MENU_BG);
            g.text(font, hint1, (sw - hw) / 2, hy, WHITE, false);
            button(g, font, resetBtn, sw / 2 - 80, sh - 24, 74, 15, "Reset All", mouseX, mouseY);
            button(g, font, doneBtn, sw / 2 + 6, sh - 24, 74, 15, "Done", mouseX, mouseY);

            boolean down = isLeftDown(mc);
            if (down && !leftWasDown) {
                if (hit(resetBtn, mouseX, mouseY)) {
                    resetHudOffsets();
                } else if (hit(doneBtn, mouseX, mouseY)) {
                    onClose();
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

    // ------------------------------------------------------------------ конфиги (слоты 1..6)

    private static final int CONFIG_SLOTS = 6;

    private static Path configSlotPath(int slot) {
        return FabricLoader.getInstance().getConfigDir().resolve("visualmod_config_" + slot + ".properties");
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
                p.store(out, "VisualMod config " + slot);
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
        return FabricLoader.getInstance().getConfigDir().resolve("visualmod_hud.properties");
    }

    private static Path settingsPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("visualmod_settings.properties");
    }

    private static Path bindsPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("visualmod_binds.properties");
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
                props.store(out, "VisualMod settings");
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
                props.store(out, "VisualMod binds");
            }
        } catch (Exception ignored) {
        }
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
