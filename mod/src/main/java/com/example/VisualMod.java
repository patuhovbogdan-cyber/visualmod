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
import net.minecraft.client.gui.screens.LevelLoadingScreen;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import java.awt.Desktop;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;

/**
 * Визуальный мод. Меню: Правый Shift. Бинды: Правый Ctrl.
 * Левый клик по карточке включает функцию, правый открывает её настройки.
 */
public class VisualMod implements ClientModInitializer {
    private static final int SIDEBAR_BG = 0xFA0E1117;
    private static final int CARD_BG = 0xFF1A1922;
    private static final int TOGGLE_OFF_TRACK = 0xFF2D2B38;
    private static final int DARK = 0xFF121218;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFF9CA3AF;
    private static final int GREEN = 0xFF4ADE80;
    private static final int YELLOW = 0xFFFACC15;
    private static final int RED = 0xFFF87171;

    private static final int MOUSE_M3 = 1000;
    private static final int GLFW_KEY_LAST = 348;
    private static final int GLFW_PRESS = 1;
    private static final int CONFIG_SLOTS = 6;

    private static final String[] PALETTE_NAMES = {
        "Violet", "Sunset", "Ocean", "Forest", "Crimson", "Mono",
        "Cyber", "Mint", "Gold", "Sakura", "Ice", "Ember"
    };
    private static final int[][] PALETTES = {
        {0xFFA855F7, 0xFF22D3EE},
        {0xFFFB7185, 0xFFFBBF24},
        {0xFF38BDF8, 0xFF818CF8},
        {0xFF4ADE80, 0xFF2DD4BF},
        {0xFFF43F5E, 0xFFF97316},
        {0xFFE5E7EB, 0xFF9CA3AF},
        {0xFF00F5D4, 0xFF7B2CBF},
        {0xFF34D399, 0xFFA3E635},
        {0xFFFDE047, 0xFFF59E0B},
        {0xFFF472B6, 0xFFC084FC},
        {0xFF67E8F9, 0xFF3B82F6},
        {0xFFFF6B35, 0xFFDC2626}
    };

    private static final String[] SHADER_FILES = {"bloom_tint.fsh", "neon_grid.fsh", "prism_vignette.fsh"};
    private static final long[] TIME_VALUES = {0L, 23000L, 6000L, 12000L, 14000L, 18000L};
    private static final String[] KEY_NAMES = {"keyUp", "keyLeft", "keyDown", "keyRight", "keyJump", "keyAttack", "keyUse"};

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

        reg("keys", Setting.slider("keys.size", "Size", 1, 3, 2, ""));
        reg("keys", Setting.choice("keys.pos", "Position", new String[] {"Left", "Right", "Bottom Left"}, 0));
        reg("keys", Setting.toggle("keys.mouse", "Mouse Buttons", true));
        reg("keys", Setting.toggle("keys.cps", "Show CPS", true));

        reg("world", Setting.choice("world.time", "Time", new String[] {"Off", "Sunrise", "Noon", "Sunset", "Night", "Midnight"}, 0));
        reg("world", Setting.choice("world.weather", "Weather", new String[] {"Off", "Clear", "Rain", "Storm"}, 0));

        reg("theme", Setting.choice("theme.palette", "Palette", PALETTE_NAMES, 0));
        reg("theme", Setting.slider("theme.menu_alpha", "Menu Opacity", 25, 100, 92, "%"));
        reg("theme", Setting.slider("theme.opacity", "HUD Opacity", 20, 100, 70, "%"));
        reg("theme", Setting.slider("theme.speed", "Pulse Speed", 0, 5, 2, "x"));
        reg("theme", Setting.toggle("theme.print_text", "Print Text (No Shadow)", true));

        reg("shader", Setting.choice("shader.preset", "Shader Preset", new String[] {"Bloom Tint", "Neon Grid", "Prism Vignette"}, 0));
        reg("shader", Setting.slider("shader.intensity", "Intensity", 0, 100, 55, "%"));
        reg("shader", Setting.slider("shader.glow", "Wave / Glow", 0, 10, 4, ""));

        reg("compass", Setting.slider("compass.width", "Width", 120, 260, 170, " px"));
        reg("target", Setting.slider("target.hold", "Hold Time", 1, 8, 2, " s"));
        reg("target", Setting.toggle("target.spirits", "Orbiting Spirits", true));
        reg("target", Setting.choice("target.spirit_shape", "Spirit Shape", new String[] {"Orb", "Diamond", "Spark", "Ring"}, 0));
        reg("target", Setting.slider("target.spirit_count", "Spirit Count", 2, 12, 6, ""));
        reg("target", Setting.slider("target.spirit_speed", "Spirit Speed", 1, 10, 4, "x"));
        reg("target", Setting.slider("target.spirit_radius", "Orbit Radius", 4, 24, 11, " px"));
        reg("target", Setting.slider("target.spirit_size", "Spirit Size", 2, 10, 5, " px"));
        reg("target", Setting.slider("target.spirit_trail", "Trail Length", 0, 8, 4, ""));
        reg("target", Setting.choice("target.spirit_color", "Spirit Color", new String[] {"Theme", "HP", "Cyan", "Gold", "Crimson"}, 0));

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

        reg("aura", Setting.slider("aura.range", "Range", 3, 5, 3, " m"));
        reg("aura", Setting.choice("aura.targets", "Targets",
            new String[] {"Players", "Players + Mobs", "All Living"}, 0));
        reg("aura", Setting.toggle("aura.rotate", "Rotate View", true));
        reg("aura", Setting.toggle("aura.crits", "Crits Only", false));
        reg("aura", Setting.toggle("aura.sprint", "Reset Sprint", true));
        reg("aura", Setting.toggle("aura.weapon", "Only With Weapon", false));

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

    private static boolean fullbright = false;
    private static boolean hud = true;
    private static boolean zoomEnabled = false;
    private static boolean hitboxCustomizer = true;
    private static boolean performanceBoost = false;
    private static boolean renderTweaks = false;
    private static boolean keystrokes = true;
    private static boolean worldTweaks = false;
    private static boolean glslShaders = false;
    private static boolean clickPearl = false;
    private static boolean itemSwap = true;
    private static boolean killAura = false;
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

    private static int shaderProgram = 0;
    private static int compiledPresetIdx = -1;
    private static String compiledHash = "";
    private static boolean shaderCompileFailed = false;
    private static String lastShaderErr = "";
    private static final long SHADER_START_MS = System.currentTimeMillis();

    private static boolean middleWas = false;
    private static boolean ctrlWas = false;
    private static int pearlPhase = 0;
    private static int pearlRestoreSlot = -1;
    private static int pearlWait = 0;
    private static long lastPearlMsg = 0L;
    private static boolean pearlRequest = false;

    private static long auraLastClickMs = 0L;
    private static int auraNextDelayMs = 250;
    private static float auraLastYaw = 0.0F;
    private static float auraLastPitch = 0.0F;
    private static boolean auraRotInit = false;
    private static boolean auraSprintDropped = false;

    private static int triggerRestoreSlot = -1;
    private static int triggerRestoreTicks = 0;
    private static long triggerLastClickMs = 0L;
    private static int triggerNextDelayMs = 240;
    private static final ThreadLocalRandom RNG = ThreadLocalRandom.current();

    private static final List<String> savedAlts = new ArrayList<>();
    private static String altStatus = "";
    private static long altStatusAt = 0L;

    private static final Map<String, Integer> binds = new LinkedHashMap<>();
    private static final Map<String, Boolean> bindDown = new HashMap<>();
    private static String capturingId = null;
    private static long captureStart = 0L;
    private static long windowHandleCache = 0L;
    private static Method glfwGetKeyMethod = null;
    private static boolean glfwGetKeyLooked = false;

    private static LivingEntity targetEntity = null;
    private static LivingEntity shownFor = null;
    private static long targetSeenAt = 0;
    private static double targetAlpha = 0.0;
    private static double shownHealth = 0.0;

    private static LivingEntity nearbyTarget = null;
    private static double boxAlpha = 0.0;

    private static final KeyMapping[] keyMaps = new KeyMapping[7];
    private static boolean keyMapsLoaded = false;
    private static final float[] keyAmt = new float[7];
    private static final boolean[] keyWas = new boolean[7];
    private static final Deque<Long> LEFT_CLICKS = new ArrayDeque<>();
    private static final Deque<Long> RIGHT_CLICKS = new ArrayDeque<>();

    private static final Map<String, int[]> offsets = new LinkedHashMap<>();
    private static final Map<String, int[]> LIVE = new HashMap<>();
    private static final Map<String, Long> LIVE_AT = new HashMap<>();

    private static KeyMapping menuKey;
    private static KeyMapping bindsKey;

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
        ensureModFolders();
        loadOffsets();
        loadSettings();
        loadBinds();
        loadAlts();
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
            new KeyMapping("key.visualmod.binds", InputConstants.KEY_RCONTROL, category));

        ClientTickEvents.END_CLIENT_TICK.register(VisualMod::tick);

        HudElementRegistry.attachElementBefore(
            VanillaHudElements.CHAT,
            Identifier.fromNamespaceAndPath("visualmod", "info"),
            VisualMod::extractHud);
    }

    // ------------------------------------------------------------------ папка клиента и GLSL

    private static Path modRootDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("visualmod");
    }

    private static Path shadersDir() {
        return modRootDir().resolve("shaders");
    }

    private static void ensureModFolders() {
        try {
            Files.createDirectories(modRootDir());
            Files.createDirectories(shadersDir());
            writeDefaultShaderIfMissing(shadersDir().resolve(SHADER_FILES[0]), defaultBloomShader());
            writeDefaultShaderIfMissing(shadersDir().resolve(SHADER_FILES[1]), defaultNeonShader());
            writeDefaultShaderIfMissing(shadersDir().resolve(SHADER_FILES[2]), defaultPrismShader());
        } catch (Throwable ignored) {
        }
    }

    private static void writeDefaultShaderIfMissing(Path path, String code) {
        try {
            if (!Files.exists(path)) {
                Files.writeString(path, code, StandardCharsets.UTF_8);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void openModFolder() {
        ensureModFolders();
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(modRootDir().toFile());
                notifyPlayer("Opened folder: " + modRootDir().toAbsolutePath());
                return;
            }
        } catch (Throwable ignored) {
        }
        notifyPlayer("Folder: " + modRootDir().toAbsolutePath());
    }

    private static void reloadShaders() {
        ensureModFolders();
        shaderCompileFailed = false;
        compiledPresetIdx = -1;
        compiledHash = "";
        lastShaderErr = "";
        notifyPlayer("Shaders queued for reload");
    }

    private static String defaultBloomShader() {
        return """
            #version 150
            uniform vec2 uResolution;
            uniform float uTime;
            uniform vec3 uAccentA;
            uniform vec3 uAccentB;
            uniform float uIntensity;
            uniform float uGlow;
            in vec2 vUv;
            out vec4 fragColor;
            void main() {
                vec2 p = vUv * 2.0 - 1.0;
                p.x *= uResolution.x / max(uResolution.y, 1.0);
                float r = length(p);
                float wave = 0.5 + 0.5 * sin(uTime * (1.0 + uGlow * 0.4) - r * 3.2);
                vec3 col = mix(uAccentA, uAccentB, wave);
                float vig = smoothstep(0.35, 1.55, r);
                float alpha = clamp((0.03 + vig * 0.14 + wave * 0.03) * uIntensity, 0.0, 0.24);
                fragColor = vec4(col, alpha);
            }
            """;
    }

    private static String defaultNeonShader() {
        return """
            #version 150
            uniform vec2 uResolution;
            uniform float uTime;
            uniform vec3 uAccentA;
            uniform vec3 uAccentB;
            uniform float uIntensity;
            uniform float uGlow;
            in vec2 vUv;
            out vec4 fragColor;
            void main() {
                float line = 0.5 + 0.5 * sin(vUv.y * max(uResolution.y, 1.0) * 0.5 + uTime * (2.0 + uGlow));
                vec3 col = mix(uAccentA, uAccentB, vUv.x);
                float alpha = clamp(line * 0.06 * uIntensity, 0.0, 0.14);
                fragColor = vec4(col, alpha);
            }
            """;
    }

    private static String defaultPrismShader() {
        return """
            #version 150
            uniform vec2 uResolution;
            uniform float uTime;
            uniform vec3 uAccentA;
            uniform vec3 uAccentB;
            uniform float uIntensity;
            uniform float uGlow;
            in vec2 vUv;
            out vec4 fragColor;
            void main() {
                vec2 c = vUv - 0.5;
                float ang = atan(c.y, c.x) + uTime * (0.3 + uGlow * 0.15);
                float mixT = 0.5 + 0.5 * sin(ang * 2.0);
                float edge = smoothstep(0.25, 0.95, length(c * 1.6));
                vec3 col = mix(uAccentA, uAccentB, mixT);
                float alpha = clamp(edge * 0.13 * uIntensity, 0.0, 0.20);
                fragColor = vec4(col, alpha);
            }
            """;
    }

    private static boolean ensureShaderProgram() {
        if (shaderCompileFailed) return false;
        int idx = Math.max(0, Math.min(SHADER_FILES.length - 1, S("shader.preset")));
        Path f = shadersDir().resolve(SHADER_FILES[idx]);
        String src;
        try {
            src = Files.exists(f) ? Files.readString(f, StandardCharsets.UTF_8) : defaultBloomShader();
        } catch (Throwable t) {
            shaderCompileFailed = true;
            lastShaderErr = String.valueOf(t.getMessage());
            return false;
        }
        String hash = idx + ":" + Integer.toHexString(src.hashCode());
        if (shaderProgram != 0 && idx == compiledPresetIdx && hash.equals(compiledHash)) {
            return true;
        }
        if (shaderProgram != 0) {
            try {
                GL20.glDeleteProgram(shaderProgram);
            } catch (Throwable ignored) {
            }
            shaderProgram = 0;
        }
        String vsSrc = """
            #version 150
            in vec2 aPos;
            out vec2 vUv;
            void main() {
                vUv = aPos * 0.5 + 0.5;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
            """;
        int vs = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
        GL20.glShaderSource(vs, vsSrc);
        GL20.glCompileShader(vs);
        if (GL20.glGetShaderi(vs, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            lastShaderErr = GL20.glGetShaderInfoLog(vs);
            GL20.glDeleteShader(vs);
            shaderCompileFailed = true;
            return false;
        }
        int fs = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        GL20.glShaderSource(fs, src);
        GL20.glCompileShader(fs);
        if (GL20.glGetShaderi(fs, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            lastShaderErr = GL20.glGetShaderInfoLog(fs);
            GL20.glDeleteShader(vs);
            GL20.glDeleteShader(fs);
            shaderCompileFailed = true;
            return false;
        }
        int prog = GL20.glCreateProgram();
        GL20.glAttachShader(prog, vs);
        GL20.glAttachShader(prog, fs);
        GL20.glBindAttribLocation(prog, 0, "aPos");
        GL20.glLinkProgram(prog);
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(prog, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            lastShaderErr = GL20.glGetProgramInfoLog(prog);
            GL20.glDeleteProgram(prog);
            shaderCompileFailed = true;
            return false;
        }
        shaderProgram = prog;
        compiledPresetIdx = idx;
        compiledHash = hash;
        lastShaderErr = "";
        return true;
    }

    private static void renderGlslPost(Minecraft mc) {
        if (!glslShaders || mc.level == null || mc.player == null || mc.getWindow() == null) return;
        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();
        if (w <= 0 || h <= 0) return;

        int prevProg = 0;
        boolean blendWas = false;
        boolean depthWas = false;
        try {
            if (!ensureShaderProgram() || shaderProgram == 0) return;
            prevProg = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
            blendWas = GL11.glIsEnabled(GL11.GL_BLEND);
            depthWas = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);

            GL20.glUseProgram(shaderProgram);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDisable(GL11.GL_DEPTH_TEST);

            float t = (System.currentTimeMillis() - SHADER_START_MS) / 1000.0f;
            int cA = accA();
            int cB = accB();

            int uRes = GL20.glGetUniformLocation(shaderProgram, "uResolution");
            if (uRes >= 0) GL20.glUniform2f(uRes, (float) w, (float) h);

            int uTime = GL20.glGetUniformLocation(shaderProgram, "uTime");
            if (uTime >= 0) GL20.glUniform1f(uTime, t);

            int uA = GL20.glGetUniformLocation(shaderProgram, "uAccentA");
            if (uA >= 0) GL20.glUniform3f(uA, ((cA >> 16) & 0xFF) / 255f, ((cA >> 8) & 0xFF) / 255f, (cA & 0xFF) / 255f);

            int uB = GL20.glGetUniformLocation(shaderProgram, "uAccentB");
            if (uB >= 0) GL20.glUniform3f(uB, ((cB >> 16) & 0xFF) / 255f, ((cB >> 8) & 0xFF) / 255f, (cB & 0xFF) / 255f);

            int uInt = GL20.glGetUniformLocation(shaderProgram, "uIntensity");
            if (uInt >= 0) GL20.glUniform1f(uInt, S("shader.intensity") / 100.0f);

            int uGlow = GL20.glGetUniformLocation(shaderProgram, "uGlow");
            if (uGlow >= 0) GL20.glUniform1f(uGlow, (float) S("shader.glow"));

            float[] quad = {-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f};
            FloatBuffer buf = BufferUtils.createFloatBuffer(quad.length);
            buf.put(quad).flip();
            GL20.glEnableVertexAttribArray(0);
            GL20.glVertexAttribPointer(0, 2, GL11.GL_FLOAT, false, 0, buf);
            GL11.glDrawArrays(GL11.GL_TRIANGLE_FAN, 0, 4);
            GL20.glDisableVertexAttribArray(0);
        } catch (Throwable t) {
            shaderCompileFailed = true;
            lastShaderErr = String.valueOf(t.getMessage());
        } finally {
            try {
                GL20.glUseProgram(prevProg);
                if (!blendWas) GL11.glDisable(GL11.GL_BLEND);
                if (depthWas) GL11.glEnable(GL11.GL_DEPTH_TEST);
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean textShadow() {
        return S("theme.print_text") == 0;
    }

    private static void drawHudText(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        g.text(font, text, x, y, color, textShadow());
    }

    // ------------------------------------------------------------------ цвета

    private static int accA() {
        int i = Math.max(0, Math.min(PALETTES.length - 1, S("theme.palette")));
        return PALETTES[i][0];
    }

    private static int accB() {
        int i = Math.max(0, Math.min(PALETTES.length - 1, S("theme.palette")));
        return PALETTES[i][1];
    }

    private static int menuBg() {
        int alpha = Math.max(0, Math.min(255, S("theme.menu_alpha") * 255 / 100));
        return (alpha << 24) | 0x121218;
    }

    private static int sidebarBg() {
        int alpha = Math.max(0, Math.min(255, Math.min(100, S("theme.menu_alpha") + 4) * 255 / 100));
        return (alpha << 24) | 0x0E1117;
    }

    private static int panelBg() {
        int alpha = Math.max(0, Math.min(255, S("theme.opacity") * 255 / 100));
        return (alpha << 24) | 0x121218;
    }

    private static int trackOn() {
        return lerpArgb(accA(), DARK, 0.5);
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

    private static int withAlpha(int argb, int alphaPct) {
        int base = (argb >>> 24) & 0xFF;
        int a = Math.max(0, Math.min(255, base * Math.max(0, Math.min(100, alphaPct)) / 100));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    private static int a(int argb) {
        int alpha = (int) (((argb >>> 24) & 0xFF) * hudAlpha * extraAlpha);
        return (alpha << 24) | (argb & 0xFFFFFF);
    }

    private static int hitColor() {
        switch (S("hitbox.color")) {
            case 1: return 0xFFF87171;
            case 2: return 0xFF4ADE80;
            case 3: return 0xFFFFFFFF;
            default: return pulse(0);
        }
    }

    // ------------------------------------------------------------------ экраны и мышь

    private static Object[] screenHolders(Minecraft mc) {
        if (mc == null) return new Object[0];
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
        if (mc == null || screen == null) return false;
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
        if (mc == null) return false;
        try {
            Object mh;
            try {
                mh = Minecraft.class.getField("mouseHandler").get(mc);
            } catch (NoSuchFieldException e) {
                mh = Minecraft.class.getMethod("mouseHandler").invoke(mc);
            }
            if (mh == null) return false;
            Method m = mh.getClass().getMethod(methodName);
            return Boolean.TRUE.equals(m.invoke(mh));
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

    private static long getWindowHandle(Minecraft mc) {
        if (windowHandleCache != 0L) return windowHandleCache;
        if (mc == null) return 0L;
        try {
            Object win = mc.getWindow();
            if (win == null) return 0L;
            for (String n : new String[] {"handle", "getWindow", "window", "address"}) {
                try {
                    Method hm = win.getClass().getMethod(n);
                    if (hm.getParameterCount() == 0 && hm.getReturnType() == long.class) {
                        long h = (Long) hm.invoke(win);
                        if (h != 0L) {
                            windowHandleCache = h;
                            return h;
                        }
                    }
                } catch (NoSuchMethodException ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    private static Method resolveGlfwGetKey() {
        if (glfwGetKeyLooked) return glfwGetKeyMethod;
        glfwGetKeyLooked = true;
        try {
            Class<?> glfwClass = Class.forName("org.lwjgl.glfw.GLFW");
            glfwGetKeyMethod = glfwClass.getMethod("glfwGetKey", long.class, int.class);
        } catch (Throwable ignored) {
            glfwGetKeyMethod = null;
        }
        return glfwGetKeyMethod;
    }

    private static boolean rawKeyDown(Minecraft mc, int key) {
        if (mc == null || isLoadingWorld(mc)) return false;
        if (key == MOUSE_M3) return isMiddleDown(mc);
        if (key < 32 || key > GLFW_KEY_LAST) return false;
        try {
            long handle = getWindowHandle(mc);
            if (handle == 0L) return false;
            Method m = resolveGlfwGetKey();
            if (m != null) {
                Object res = m.invoke(null, handle, key);
                if (res instanceof Integer code) {
                    return code == GLFW_PRESS;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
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
        for (int k = 32; k <= GLFW_KEY_LAST; k++) {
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
            if (key == null || key == 0) {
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

    // ------------------------------------------------------------------ Alt Manager (Offline)

    private static Path altsPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("visualmod_alts.properties");
    }

    private static void loadAlts() {
        savedAlts.clear();
        Path path = altsPath();
        if (!Files.exists(path)) return;
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
            int count = Integer.parseInt(props.getProperty("count", "0").trim());
            for (int i = 0; i < count; i++) {
                String name = props.getProperty("alt." + i, "").trim();
                if (!name.isEmpty() && !savedAlts.contains(name)) {
                    savedAlts.add(name);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void saveAlts() {
        Properties props = new Properties();
        props.setProperty("count", String.valueOf(savedAlts.size()));
        for (int i = 0; i < savedAlts.size(); i++) {
            props.setProperty("alt." + i, savedAlts.get(i));
        }
        try (OutputStream out = Files.newOutputStream(altsPath())) {
            props.store(out, "VisualMod saved alts");
        } catch (Exception ignored) {
        }
    }

    private static void setAltStatus(String msg) {
        altStatus = msg;
        altStatusAt = System.currentTimeMillis();
    }

    private static String getCurrentUsername() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getUser() == null) return "Unknown";
        return mc.getUser().getName();
    }

    private static boolean changeOfflineNick(String newName) {
        String nick = newName == null ? "" : newName.trim();
        if (nick.length() < 3 || nick.length() > 16 || !nick.matches("[A-Za-z0-9_]+")) {
            setAltStatus("Ник: 3-16 символов (A-Z, 0-9, _)");
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return false;
        try {
            Class<?> userClass = Class.forName("net.minecraft.client.User");
            UUID offlineUuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + nick).getBytes(StandardCharsets.UTF_8));
            Object newUser = null;

            for (Constructor<?> c : userClass.getConstructors()) {
                Class<?>[] pt = c.getParameterTypes();
                if (pt.length == 5 && pt[0] == String.class && pt[1] == UUID.class && pt[2] == String.class
                    && pt[3] == Optional.class && pt[4] == Optional.class) {
                    newUser = c.newInstance(nick, offlineUuid, "0", Optional.empty(), Optional.empty());
                    break;
                }
                if (pt.length == 6 && pt[0] == String.class && pt[1] == UUID.class && pt[2] == String.class
                    && pt[3] == Optional.class && pt[4] == Optional.class) {
                    Object typeEnum = pt[5].isEnum() ? pt[5].getEnumConstants()[0] : null;
                    newUser = c.newInstance(nick, offlineUuid, "0", Optional.empty(), Optional.empty(), typeEnum);
                    break;
                }
            }
            if (newUser == null) {
                setAltStatus("Не найден конструктор User");
                return false;
            }

            Field userField = null;
            for (Field f : Minecraft.class.getDeclaredFields()) {
                if (f.getType() == userClass) {
                    userField = f;
                    break;
                }
            }
            if (userField == null) {
                setAltStatus("Не найдено поле user в Minecraft");
                return false;
            }
            userField.setAccessible(true);
            userField.set(mc, newUser);

            if (!savedAlts.contains(nick)) {
                savedAlts.add(nick);
                saveAlts();
            }
            setAltStatus("Ник изменён на " + nick);
            notifyPlayer("Alt Manager -> " + nick);
            return true;
        } catch (Throwable t) {
            setAltStatus("Ошибка: " + t.getClass().getSimpleName());
            return false;
        }
    }

    private static void openAltManager() {
        Minecraft mc = Minecraft.getInstance();
        if (!openScreen(mc, new AltManagerScreen())) {
            notifyPlayer("Alt Manager: setScreen not found");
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
            () -> {
                Minecraft mc = Minecraft.getInstance();
                return mc != null && mc.options != null && mc.options.mainHand().get() == HumanoidArm.LEFT;
            },
            VisualMod::toggleCustomHand));
        l.add(new Feature("hitbox", "Hitbox Customizer", () -> hitboxCustomizer, VisualMod::toggleHitbox));
        l.add(new Feature("zoom", "Zoom", () -> zoomEnabled, VisualMod::toggleZoom));
        l.add(new Feature("perf", "Performance Boost", () -> performanceBoost, VisualMod::togglePerformance));
        l.add(new Feature("tweaks", "Render Tweaks", () -> renderTweaks, VisualMod::toggleRenderTweaks));
        l.add(new Feature("keys", "Keystrokes", () -> keystrokes, VisualMod::toggleKeystrokes));
        l.add(new Feature("world", "World Tweaks", () -> worldTweaks, VisualMod::toggleWorldTweaks));
        l.add(new Feature("shader", "GLSL Shaders", () -> glslShaders, VisualMod::toggleGlslShaders));
        l.add(new Feature("aura", "KillAura", () -> killAura, VisualMod::toggleKillAura));
        l.add(new Feature("trigger", "TriggerBot", () -> triggerBot, VisualMod::toggleTriggerBot));
        l.add(new Feature("pearlon", "Click Pearl: Enable", () -> clickPearl, VisualMod::toggleClickPearl));
        l.add(new Feature("pearl", "Click Pearl: Throw", null, VisualMod::requestPearl));
        l.add(new Feature("swap", "Item Swap", null, VisualMod::requestSwap));
        l.add(new Feature("alts", "Alt Manager", null, VisualMod::openAltManager));
        l.add(new Feature("hud", "HUD Master", () -> hud, VisualMod::toggleHudMaster));
        l.add(new Feature("pills", "Pills (FPS / Coords)", () -> showPills, VisualMod::togglePills));
        l.add(new Feature("compass", "Compass", () -> showCompass, VisualMod::toggleCompass));
        l.add(new Feature("modules", "Modules List", () -> showModules, VisualMod::toggleModules));
        l.add(new Feature("armor", "Armor Durability", () -> showArmor, VisualMod::toggleArmor));
        l.add(new Feature("target", "Target HUD", () -> showTargetHud, VisualMod::toggleTargetHud));
        l.add(new Feature("potions", "Potions HUD", () -> showPotions, VisualMod::togglePotions));
        l.add(new Feature("hudedit", "Move HUD Editor", null, VisualMod::openHudEditor));
        FEATURES = l;
        return l;
    }

    // ------------------------------------------------------------------ Item Swap

    private static boolean isTotem(ItemStack s) {
        return s != null && !s.isEmpty() && s.is(Items.TOTEM_OF_UNDYING);
    }

    private static boolean isSphere(ItemStack s) {
        if (s == null || s.isEmpty()) return false;
        int mode = S("swap.sphere");
        boolean byName = false;
        try {
            String n = s.getHoverName().getString().toLowerCase(Locale.ROOT);
            byName = n.contains("сфер") || n.contains("sphere");
        } catch (Throwable ignored) {
        }
        boolean head = s.is(Items.PLAYER_HEAD);
        if (mode == 0) return byName;
        if (mode == 1) return head;
        return byName || head;
    }

    private static int findSwapSlot(LocalPlayer p, boolean wantTotem) {
        if (p == null) return -1;
        for (int i = 0; i < 36; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.isEmpty()) continue;
            if (wantTotem ? isTotem(st) : isSphere(st)) return i;
        }
        return -1;
    }

    private static boolean containerSwap(Minecraft mc, LocalPlayer p, int menuSlot, int button) {
        if (mc == null || mc.gameMode == null || p == null || p.inventoryMenu == null) return false;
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
        if (!itemSwap || mc == null) return;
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
        if (p == null) return -1;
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
        if (p == null || slot < 0 || slot > 8) return;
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
        if (mc == null || player == null) return;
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

    // ------------------------------------------------------------------ KillAura (SpookyTime bypass)

    private static void toggleKillAura() {
        killAura = !killAura;
        auraLastClickMs = System.currentTimeMillis();
        auraNextDelayMs = RNG.nextInt(235, 315);
        auraRotInit = false;
        auraSprintDropped = false;
        notifyPlayer("KillAura [SpookyTime] -> " + onOff(killAura));
    }

    private static float wrapDegrees(float angle) {
        float a = angle % 360.0F;
        if (a >= 180.0F) a -= 360.0F;
        if (a < -180.0F) a += 360.0F;
        return a;
    }

    private static float applyGcd(Minecraft mc, float target, float prev) {
        if (mc == null || mc.options == null) return target;
        double sens = mc.options.sensitivity().get();
        double f = sens * 0.6D + 0.2D;
        double gcd = f * f * f * 8.0D * 0.15D;
        if (gcd <= 1.0e-6D) return target;
        float delta = wrapDegrees(target - prev);
        float snapped = (float) (Math.round(delta / gcd) * gcd);
        return wrapDegrees(prev + snapped);
    }

    private static boolean hasLineOfSight(LocalPlayer player, Vec3 eye, Vec3 point) {
        HitResult hit = player.level().clip(new ClipContext(
            eye,
            point,
            ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE,
            player
        ));
        return hit.getType() == HitResult.Type.MISS;
    }

    private static LivingEntity findSpookyAuraTarget(LocalPlayer player, double range) {
        if (player == null || player.level() == null) return null;
        Vec3 eye = player.getEyePosition(1.0F);
        double maxDistSq = range * range;
        AABB box = player.getBoundingBox().inflate(range + 0.35D);

        return player.level().getEntitiesOfClass(LivingEntity.class, box, entity -> {
            if (entity == player || !entity.isAlive() || entity.isRemoved() || entity.isSpectator()) return false;
            if (entity.isInvisibleTo(player)) return false;
            if (entity instanceof Player pl && (pl.isCreative() || pl.isSpectator())) return false;

            int targetMode = S("aura.targets");
            if (targetMode == 0 && !(entity instanceof Player)) return false;
            if (targetMode == 1 && !(entity instanceof Player) && entity.getType().getCategory().isFriendly()) return false;

            AABB bb = entity.getBoundingBox();
            Vec3 aim = new Vec3(
                (bb.minX + bb.maxX) * 0.5D,
                bb.minY + (bb.maxY - bb.minY) * 0.65D,
                (bb.minZ + bb.maxZ) * 0.5D
            );
            if (eye.distanceToSqr(aim) > maxDistSq) return false;
            return hasLineOfSight(player, eye, aim);
        }).stream()
            .min(Comparator.comparingDouble(e -> e.distanceToSqr(player)))
            .orElse(null);
    }

    private static boolean rotateSpookyAttack(Minecraft mc, LocalPlayer player, LivingEntity target) {
        if (!auraRotInit) {
            auraLastYaw = player.getYRot();
            auraLastPitch = player.getXRot();
            auraRotInit = true;
        }

        Vec3 eye = player.getEyePosition(1.0F);
        AABB bb = target.getBoundingBox();
        double aimY = bb.minY + (bb.maxY - bb.minY) * (0.56D + RNG.nextDouble() * 0.22D);
        Vec3 aim = new Vec3((bb.minX + bb.maxX) * 0.5D, aimY, (bb.minZ + bb.maxZ) * 0.5D);

        double dx = aim.x - eye.x;
        double dy = aim.y - eye.y;
        double dz = aim.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);

        float rawYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D);
        float rawPitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));

        float maxYawStep = 19.0F + RNG.nextFloat() * 14.0F;
        float maxPitchStep = 9.5F + RNG.nextFloat() * 7.5F;

        float stepYaw = Math.max(-maxYawStep, Math.min(maxYawStep, wrapDegrees(rawYaw - auraLastYaw)));
        float stepPitch = Math.max(-maxPitchStep, Math.min(maxPitchStep, rawPitch - auraLastPitch));

        float candYaw = wrapDegrees(auraLastYaw + stepYaw + (RNG.nextFloat() - 0.5F) * 1.1F);
        float candPitch = Math.max(-89.0F, Math.min(89.0F, auraLastPitch + stepPitch + (RNG.nextFloat() - 0.5F) * 0.7F));

        auraLastYaw = applyGcd(mc, candYaw, auraLastYaw);
        auraLastPitch = Math.max(-89.0F, Math.min(89.0F, applyGcd(mc, candPitch, auraLastPitch)));

        player.setYRot(auraLastYaw);
        player.setXRot(auraLastPitch);

        return Math.abs(wrapDegrees(rawYaw - auraLastYaw)) < 11.5F
            && Math.abs(rawPitch - auraLastPitch) < 10.0F;
    }

    private static void handleSpookyKillAura(Minecraft mc, LocalPlayer player) {
        if (!killAura || mc == null || player == null || mc.gameMode == null || getCurrentScreen(mc) != null) {
            auraRotInit = false;
            auraSprintDropped = false;
            return;
        }
        if (S("trigger.using") == 1 && player.isUsingItem()) return;
        if (S("aura.weapon") == 1) {
            ItemStack main = player.getMainHandItem();
            if (!main.is(ItemTags.SWORDS) && !main.is(ItemTags.AXES)) return;
        }

        double range = Math.max(2.6D, Math.min((double) S("aura.range"), 3.12D));
        LivingEntity target = findSpookyAuraTarget(player, range);
        if (target == null) {
            auraRotInit = false;
            auraSprintDropped = false;
            return;
        }

        boolean aimReady = S("aura.rotate") != 1 || rotateSpookyAttack(mc, player, target);

        long now = System.currentTimeMillis();
        boolean cooldownReady = (now - auraLastClickMs >= auraNextDelayMs)
            && player.getAttackStrengthScale(1.0F) >= 0.93F;

        if (S("aura.sprint") == 1 && cooldownReady && !auraSprintDropped && player.isSprinting()) {
            if (mc.options != null) mc.options.keySprint.setDown(false);
            player.setSprinting(false);
            auraSprintDropped = true;
            return;
        }

        if (!aimReady || !cooldownReady) return;
        if (S("aura.crits") == 1 && !hasTriggerMoveRestrictions(player) && !canTriggerCrit(player)) return;

        auraLastClickMs = now;
        auraNextDelayMs = RNG.nextInt(235, 315);
        auraSprintDropped = false;

        mc.gameMode.attack(player, target);
        swingHand(player, InteractionHand.MAIN_HAND);

        targetEntity = target;
        targetSeenAt = now;
    }

    // ------------------------------------------------------------------ TriggerBot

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
            Minecraft mc = Minecraft.getInstance();
            restoreTriggerSlot(mc != null ? mc.player : null, true);
        }
        notifyPlayer("TriggerBot [" + triggerModeName() + "] -> " + onOff(triggerBot));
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
        if (!(e instanceof LivingEntity living) || player == null) return false;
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
        if (mc == null || player == null) return null;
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
            if (distSq <= maxDist * maxDist) return living;
        }
        return null;
    }

    private static boolean isSpaceHeld(Minecraft mc) {
        return rawKeyDown(mc, 32) || (mc != null && mc.options != null && mc.options.keyJump.isDown());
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
        if (S("trigger.sprint") != 1 || player == null) return;
        if (player.isSprinting()) {
            if (bypassMode != 1 && mc != null && mc.options != null) {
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
        if (player == null) return -1;
        for (int i = 0; i < 9; i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (!st.isEmpty() && st.is(ItemTags.AXES)) return i;
        }
        return -1;
    }

    private static void swingHand(LocalPlayer player, InteractionHand hand) {
        if (player == null) return;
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
            if (triggerRestoreTicks == 0) restoreTriggerSlot(player, true);
        }

        if (!triggerBot || mc == null || player == null || mc.gameMode == null || getCurrentScreen(mc) != null) return;
        if (S("trigger.using") == 1 && player.isUsingItem()) return;

        if (S("trigger.weapon") == 1) {
            ItemStack main = player.getMainHandItem();
            if (!main.is(ItemTags.SWORDS) && !main.is(ItemTags.AXES)) return;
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

        if (bypassMode != 1) prepareTriggerSprint(mc, player, bypassMode);

        triggerLastClickMs = System.currentTimeMillis();
        triggerNextDelayMs = rollTriggerDelay(bypassMode);
        mc.gameMode.attack(player, target);
        swingHand(player, InteractionHand.MAIN_HAND);
    }

    // ------------------------------------------------------------------ Render / World / Perf / Logic

    private static Object nauseaHolder = null;
    private static boolean nauseaLooked = false;

    private static void clearFireVisual(LocalPlayer player) {
        if (player == null) return;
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
        if (player == null) return;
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
        if (player == null) return;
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
        if (o == null) return;
        try {
            Method m = o.getClass().getMethod(name, float.class);
            m.invoke(o, v);
        } catch (Throwable ignored) {
        }
    }

    private static void setClientTime(Object level, long dayTime) {
        if (level == null) return;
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
        if (mc == null || mc.level == null) return;
        Object level = mc.level;
        int t = S("world.time");
        if (t > 0 && t < TIME_VALUES.length) setClientTime(level, TIME_VALUES[t]);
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

    private static void toggleGlslShaders() {
        glslShaders = !glslShaders;
        shaderCompileFailed = false;
        notifyPlayer("GLSL Shaders -> " + onOff(glslShaders));
    }

    private static Object optionInstance(Minecraft mc, String name) {
        if (mc == null || mc.options == null) return null;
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
        if (mc == null || mc.options == null) return;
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
            notifyPlayer("Performance Boost -> OFF (settings restored)");
        }
    }

    private static String onOff(boolean v) {
        return v ? "ON" : "OFF";
    }

    private static void notifyPlayer(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("[VisualMod] " + text));
        }
    }

    private static boolean forceNightVision(LocalPlayer player) {
        if (player == null) return false;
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
        if (option == null) return null;
        for (Field f : option.getClass().getDeclaredFields()) {
            if (f.getName().equals("value")) {
                f.setAccessible(true);
                return f;
            }
        }
        return null;
    }

    private static void setGamma(Minecraft mc, double value) {
        if (mc == null || mc.options == null) return;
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
        if (savedGamma == null || mc == null || mc.options == null) return;
        try {
            Object opt = mc.options.gamma();
            Field f = gammaValueField(opt);
            if (f != null) f.set(opt, savedGamma);
        } catch (Throwable ignored) {
        }
        savedGamma = null;
    }

    private static void applyFullbright(Minecraft mc) {
        if (mc == null || mc.player == null) return;
        if (fullbright) {
            if (!forceNightVision(mc.player)) setGamma(mc, 16.0);
        } else {
            mc.player.removeEffect(MobEffects.NIGHT_VISION);
            restoreGamma(mc);
        }
    }

    private static void applyZoom(Minecraft mc) {
        if (mc == null || mc.options == null) return;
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
        if (mc == null || mc.options == null) return;
        HumanoidArm next = mc.options.mainHand().get() == HumanoidArm.RIGHT ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        mc.options.mainHand().set(next);
        notifyPlayer("Custom Hand -> " + (next == HumanoidArm.LEFT ? "LEFT" : "RIGHT"));
    }

    private static void toggleHitbox() {
        hitboxCustomizer = !hitboxCustomizer;
        notifyPlayer("Hitbox Customizer -> " + onOff(hitboxCustomizer));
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
        notifyPlayer("HUD Master -> " + onOff(hud));
    }

    private static void togglePills() {
        showPills = !showPills;
        notifyPlayer("Pills -> " + onOff(showPills));
    }

    private static void toggleCompass() {
        showCompass = !showCompass;
        notifyPlayer("Compass -> " + onOff(showCompass));
    }

    private static void toggleModules() {
        showModules = !showModules;
        notifyPlayer("Modules List -> " + onOff(showModules));
    }

    private static void toggleArmor() {
        showArmor = !showArmor;
        notifyPlayer("Armor Durability -> " + onOff(showArmor));
    }

    private static void toggleTargetHud() {
        showTargetHud = !showTargetHud;
        notifyPlayer("Target HUD -> " + onOff(showTargetHud));
    }

    private static void togglePotions() {
        showPotions = !showPotions;
        notifyPlayer("Potions HUD -> " + onOff(showPotions));
    }

    private static void resetHudOffsets() {
        for (int[] v : offsets.values()) {
            v[0] = 0;
            v[1] = 0;
        }
        saveOffsets();
        notifyPlayer("HUD offsets reset");
    }

    private static void resetAllSettings() {
        for (Setting s : SETTINGS.values()) {
            s.value = s.def;
        }
        saveSettings();
        notifyPlayer("All settings reset to defaults");
    }

    private static void disableAllVisuals() {
        Minecraft mc = Minecraft.getInstance();
        fullbright = false;
        hitboxCustomizer = false;
        zoomEnabled = false;
        renderTweaks = false;
        worldTweaks = false;
        glslShaders = false;
        killAura = false;
        auraRotInit = false;
        auraSprintDropped = false;
        triggerBot = false;
        restoreTriggerSlot(mc != null ? mc.player : null, true);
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
        if (!openScreen(mc, new BindsScreen())) notifyPlayer("Binds: setScreen not found");
    }

    private static void openHudEditor() {
        Minecraft mc = Minecraft.getInstance();
        if (!openScreen(mc, new HudMoveScreen())) notifyPlayer("HUD editor: setScreen not found");
    }

    private static void onSettingChanged(String feature) {
        saveSettings();
        if ("perf".equals(feature) && performanceBoost) {
            applyPerformance(Minecraft.getInstance(), true);
        } else if ("shader".equals(feature)) {
            compiledPresetIdx = -1;
            compiledHash = "";
        }
    }

    private static boolean isLoadingWorld(Minecraft mc) {
        return mc == null || getCurrentScreen(mc) instanceof LevelLoadingScreen;
    }

    private static void tick(Minecraft mc) {
        if (isLoadingWorld(mc)) return;

        if (closeEditorNextTick) {
            closeEditorNextTick = false;
            Object cur = getCurrentScreen(mc);
            if (cur instanceof HudMoveScreen hs) hs.onClose();
        }

        if (menuKey != null) {
            while (menuKey.consumeClick()) openMenuNextTick = true;
        }
        boolean ctrlDown = rawKeyDown(mc, InputConstants.KEY_RCONTROL);
        if (bindsKey != null) {
            while (bindsKey.consumeClick()) openBindsNextTick = true;
        }
        if (ctrlDown && !ctrlWas) openBindsNextTick = true;
        ctrlWas = ctrlDown;

        if (openMenuNextTick) {
            openMenuNextTick = false;
            if (mc.player != null && getCurrentScreen(mc) == null) {
                if (!openScreen(mc, new VisualMenuScreen())) {
                    mc.player.sendSystemMessage(Component.literal("Menu: setScreen not found"));
                }
            }
        }
        if (openBindsNextTick) {
            openBindsNextTick = false;
            if (mc.player != null && getCurrentScreen(mc) == null) openBinds();
        }

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            auraRotInit = false;
            auraSprintDropped = false;
            restoreTriggerSlot(null, true);
            targetEntity = null;
            shownFor = null;
            nearbyTarget = null;
            return;
        }

        applyZoom(mc);
        pollBinds(mc);

        boolean fromBind = pearlRequest;
        pearlRequest = false;
        boolean pearlPressed = false;
        boolean middle = isMiddleDown(mc);
        if (middle && !middleWas && S("pearl.mouse") == 1 && getCurrentScreen(mc) == null) {
            pearlPressed = true;
        }
        middleWas = middle;
        boolean trigger = fromBind || (clickPearl && pearlPressed);
        if (trigger || pearlPhase == 1) handlePearl(mc, player, trigger);

        handleSpookyKillAura(mc, player);
        handleTriggerBot(mc, player);

        if (renderTweaks) {
            if (S("tweaks.fire") == 1) clearFireVisual(player);
            if (S("tweaks.nausea") == 1) clearNausea(player);
            if (S("tweaks.hurt") == 1) clearHurt(player);
        }
        if (worldTweaks) applyWorld(mc);

        double range = S("hitbox.range");
        LivingEntity closest = null;
        double closestDist = range;
        AABB area = player.getBoundingBox().inflate(range);
        for (Entity entity : mc.level.getEntities(player, area,
            e -> e instanceof LivingEntity living && living.isAlive() && e != player)) {
            double d = player.distanceTo(entity);
            if (d <= closestDist) {
                closestDist = d;
                closest = (LivingEntity) entity;
            }
        }
        nearbyTarget = hitboxCustomizer ? closest : null;

        Entity picked = mc.crosshairPickEntity;
        if (picked instanceof LivingEntity living && living != player && living.isAlive()) {
            targetEntity = living;
            targetSeenAt = System.currentTimeMillis();
        } else if (closest != null) {
            targetEntity = closest;
            targetSeenAt = System.currentTimeMillis();
        }

        if (fullbright) applyFullbright(mc);
    }

    // ------------------------------------------------------------------ HUD

    private static void extractHud(GuiGraphicsExtractor g, DeltaTracker tickCounter) {
        Minecraft mc = Minecraft.getInstance();
        if (g == null || tickCounter == null || isLoadingWorld(mc)) return;
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;

        renderGlslPost(mc);
        updateKeys(mc);
        if (renderTweaks && S("tweaks.hurt") == 1) clearHurt(p);

        hudAlpha += ((hud ? 1.0 : 0.0) - hudAlpha) * 0.18;
        if (hudAlpha < 0.03) return;

        if (hitboxCustomizer) {
            if (S("hitbox.3d") == 1) drawTargetBox3D(g, mc, p, tickCounter);
            else drawTargetBox(g, mc, p, tickCounter);
        }
        if (showPills) drawPills(g, mc, p);
        if (showCompass) drawCompass(g, mc, p);
        if (showModules) drawModules(g, mc);
        if (showArmor) drawArmor(g, mc, p);
        if (showTargetHud) drawTargetNurs(g, mc, p, tickCounter);
        if (showPotions) drawPotions(g, mc, p);
        if (keystrokes) drawKeystrokes(g, mc);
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
        if (boxAlpha < 0.03 || nearbyTarget == null || mc.gameRenderer == null || mc.getWindow() == null) return;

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
        int sw = Math.max(1, mc.getWindow().getGuiScaledWidth());
        int sh = Math.max(1, mc.getWindow().getGuiScaledHeight());

        double fovRad = Math.toRadians(mc.options.fov().get());
        double aspect = (double) sw / sh;
        Matrix4f mvp = new Matrix4f()
            .perspective((float) fovRad, (float) aspect, 0.05f, 1000.0f)
            .rotateX((float) Math.toRadians(cam.xRot()))
            .rotateY((float) Math.toRadians(cam.yRot() + 180.0f));

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        int projected = 0;

        for (Vec3 c : corners) {
            Vector4f v = new Vector4f((float) (c.x - camPos.x), (float) (c.y - camPos.y), (float) (c.z - camPos.z), 1.0f);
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

        int side = Math.max(8, Math.max(maxX - minX, maxY - minY));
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
        return new float[] {(v.x / v.w * 0.5f + 0.5f) * sw, (-v.y / v.w * 0.5f + 0.5f) * sh};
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
            if (solid != 0) rgb = solid & 0xFFFFFF;
            else {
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
        if (boxAlpha < 0.03 || nearbyTarget == null || mc.gameRenderer == null || mc.getWindow() == null) return;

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
        int sw = Math.max(1, mc.getWindow().getGuiScaledWidth());
        int sh = Math.max(1, mc.getWindow().getGuiScaledHeight());
        double fovRad = Math.toRadians(mc.options.fov().get());
        double aspect = (double) sw / sh;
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
            pts[i] = project(mvp, camPos,
                ex + ((i & 1) != 0 ? hw : -hw),
                cyc + ((i & 2) != 0 ? halfH : -halfH),
                ez + ((i & 4) != 0 ? hw : -hw), sw, sh);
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
                    drawLine(g, pa[0], pa[1], pa[0] + (pb[0] - pa[0]) * 0.28f, pa[1] + (pb[1] - pa[1]) * 0.28f, 2, phase, 0xE8, solid);
                    drawLine(g, pb[0], pb[1], pb[0] + (pa[0] - pb[0]) * 0.28f, pb[1] + (pa[1] - pb[1]) * 0.28f, 2, phase, 0xE8, solid);
                } else {
                    drawLine(g, pa[0], pa[1], pb[0], pb[1], 2, phase, 0xE0, solid);
                }
            }
            if (style == 0) {
                double f = 0.5 + 0.5 * Math.sin(time * 1.8);
                double[][] corn = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
                for (int ring = 0; ring < 2; ring++) {
                    double wy = cyc - halfH + 2.0 * halfH * (ring == 0 ? f : 1.0 - f);
                    float[][] rp = new float[4][];
                    for (int c = 0; c < 4; c++) rp[c] = project(mvp, camPos, ex + corn[c][0] * hw, wy, ez + corn[c][1] * hw, sw, sh);
                    for (int c = 0; c < 4; c++) {
                        if (rp[c] != null && rp[(c + 1) % 4] != null) {
                            drawLine(g, rp[c][0], rp[c][1], rp[(c + 1) % 4][0], rp[(c + 1) % 4][1], 1, time + ring * 0.5, 0x90, solid);
                        }
                    }
                }
                for (float[] cp : pts) {
                    if (cp != null) g.fill(Math.round(cp[0]) - 2, Math.round(cp[1]) - 2, Math.round(cp[0]) + 2, Math.round(cp[1]) + 2, a(0xFFFFFFFF));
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

        float r = Math.max(12f, Math.min(54f, Math.abs(bot[1] - top[1]) * 0.26f)) * (float) (0.75 + 0.25 * boxAlpha);
        double speed = S("hitbox.anim") * 0.4;
        double time = System.currentTimeMillis() / 1000.0;
        float ang = S("hitbox.spin") == 1 ? (float) (time * speed * 0.6) : 0f;
        float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
        float cx = c[0], cy = c[1];
        float gap = r * (0.16f + 0.24f * (float) (0.5 + 0.5 * Math.sin(time * (1.5 + speed))));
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
                float ux = dirs[i][0], uy = dirs[i][1], px = -uy, py = ux;
                float tx = ux * (r + gap), ty = uy * (r + gap);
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

    private static void drawPills(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        if (mc.font == null) return;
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
        int x1 = 6 + o[0], y1 = 6 + o[1], x2 = 6 + o[0], y2 = 26 + o[1];
        int w1 = drawPill(g, font, x1, y1, true,
            new String[] {p.getName().getString(), String.valueOf(ping), String.valueOf(fps)},
            new String[] {"", "ms", "FPS"}, new int[] {WHITE, pingColor, WHITE});
        LocalTime now = LocalTime.now();
        int w2 = drawPill(g, font, x2, y2, false,
            new String[] {String.format(Locale.ROOT, "%.0f  %.0f  %.0f", p.getX(), p.getY(), p.getZ()),
                capitalize(p.getDirection().getName()), String.format(Locale.ROOT, "%02d:%02d", now.getHour(), now.getMinute())},
            new String[] {"", "", ""}, new int[] {WHITE, pulse(1), GRAY});
        live("pills", x1, y1, Math.max(w1, w2), (y2 + 16) - y1);
    }

    private static int drawPill(GuiGraphicsExtractor g, Font font, int x, int y, boolean icon,
                                String[] values, String[] units, int[] colors) {
        int h = 16, pad = 8, gap = 6, n = values.length;
        int w = pad * 2 + (icon ? 7 + gap : 0);
        for (int i = 0; i < n; i++) {
            w += font.width(values[i]);
            if (!units[i].isEmpty()) w += font.width(" " + units[i]);
            if (i < n - 1) w += gap + 1 + gap;
        }
        roundRect(g, x, y, w, h, h / 2, a(panelBg()));
        int cx = x + pad, ty = y + 4;
        if (icon) {
            int accent = pulse(0);
            for (int row = 0; row < 7; row++) {
                int half = 3 - Math.abs(row - 3);
                g.fill(cx + 3 - half, y + 4 + row, cx + 3 + half + 1, y + 5 + row, a(accent));
            }
            cx += 7 + gap;
        }
        for (int i = 0; i < n; i++) {
            drawHudText(g, font, values[i], cx, ty, a(colors[i]));
            cx += font.width(values[i]);
            if (!units[i].isEmpty()) {
                String u = " " + units[i];
                drawHudText(g, font, u, cx, ty, a(GRAY));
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

    private static Method faceMethod = null;
    private static boolean faceLooked = false;

    private static void lookFace() {
        faceLooked = true;
        for (String cn : new String[] {"net.minecraft.client.gui.PlayerFaceRenderer", "net.minecraft.client.gui.PlayerFaceExtractor", "net.minecraft.client.renderer.PlayerFaceRenderer"}) {
            try {
                Class<?> c = Class.forName(cn);
                for (Method m : c.getMethods()) {
                    Class<?>[] pt = m.getParameterTypes();
                    if (!Modifier.isStatic(m.getModifiers()) || (pt.length != 5 && pt.length != 6)) continue;
                    if (!pt[0].isAssignableFrom(GuiGraphicsExtractor.class) || !pt[1].getSimpleName().equals("PlayerSkin")) continue;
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
            if (faceMethod.getParameterCount() == 6) faceMethod.invoke(null, g, skin, x, y, size, 0xFFFFFFFF);
            else faceMethod.invoke(null, g, skin, x, y, size);
            return true;
        } catch (Throwable t) {
            faceMethod = null;
            return false;
        }
    }

    private static int spiritColor(double hpFrac) {
        switch (S("target.spirit_color")) {
            case 1: return hpFrac > 0.5 ? GREEN : (hpFrac > 0.25 ? YELLOW : RED);
            case 2: return 0xFF22D3EE;
            case 3: return 0xFFFBBF24;
            case 4: return 0xFFF43F5E;
            default: return pulse(0);
        }
    }

    private static void drawSpiritShape(GuiGraphicsExtractor g, int shape, int cx, int cy, int r, int col) {
        int rad = Math.max(2, r);
        if (shape == 0) roundRect(g, cx - rad, cy - rad, rad * 2, rad * 2, rad, col);
        else if (shape == 1) {
            for (int row = -rad; row <= rad; row++) {
                int span = rad - Math.abs(row);
                g.fill(cx - span, cy + row, cx + span + 1, cy + row + 1, col);
            }
        } else if (shape == 2) {
            g.fill(cx - rad, cy, cx + rad + 1, cy + 1, col);
            g.fill(cx, cy - rad, cx + 1, cy + rad + 1, col);
            g.fill(cx - 1, cy - 1, cx + 2, cy + 2, col);
        } else {
            frame(g, cx - rad, cy - rad, cx + rad + 1, cy + rad + 1, 1, col);
            g.fill(cx - 1, cy - 1, cx + 2, cy + 2, col);
        }
    }

    private static void drawTargetSpirits(GuiGraphicsExtractor g, Minecraft mc, LivingEntity e,
                                          DeltaTracker tickCounter, double hpFrac, double alpha) {
        if (S("target.spirits") != 1 || mc.gameRenderer == null || mc.getWindow() == null) return;
        float pt = tickCounter.getGameTimeDeltaPartialTick(true);
        double ex = e.xo + (e.getX() - e.xo) * pt, ey = e.yo + (e.getY() - e.yo) * pt, ez = e.zo + (e.getZ() - e.zo) * pt;
        Camera cam = mc.gameRenderer.mainCamera();
        int sw = Math.max(1, mc.getWindow().getGuiScaledWidth()), sh = Math.max(1, mc.getWindow().getGuiScaledHeight());
        Matrix4f mvp = new Matrix4f().perspective((float) Math.toRadians(mc.options.fov().get()), (float) sw / sh, 0.05f, 1000.0f)
            .rotateX((float) Math.toRadians(cam.xRot())).rotateY((float) Math.toRadians(cam.yRot() + 180.0f));
        float[] center = project(mvp, cam.position(), ex, ey + (e.getBbHeight() + 0.15) * 0.55, ez, sw, sh);
        if (center == null) return;

        int count = Math.max(2, Math.min(12, S("target.spirit_count")));
        int speed = Math.max(1, S("target.spirit_speed"));
        int baseRadius = Math.max(4, S("target.spirit_radius"));
        int size = Math.max(2, S("target.spirit_size"));
        int trail = Math.max(0, Math.min(8, S("target.spirit_trail")));
        int shape = S("target.spirit_shape");
        int baseCol = spiritColor(hpFrac);
        double time = System.currentTimeMillis() / 1000.0 * (0.8 + speed * 0.45);
        double prevAlpha = extraAlpha;
        extraAlpha = alpha;
        try {
            for (int i = 0; i < count; i++) {
                double phase = (Math.PI * 2.0 * i) / count;
                for (int t = trail; t >= 0; t--) {
                    double ang = time + phase - t * 0.16;
                    double bob = Math.sin(time * 1.9 + phase) * 4.5;
                    int sx = (int) Math.round(center[0] + Math.cos(ang) * baseRadius * (0.85 + 0.25 * Math.cos(ang * 0.5 + i)));
                    int sy = (int) Math.round(center[1] + Math.sin(ang) * baseRadius * 0.65 + bob);
                    double fade = t == 0 ? 1.0 : Math.max(0.12, 1.0 - (t / (double) (trail + 1)));
                    int sr = t == 0 ? size : Math.max(1, (int) Math.round(size * fade * 0.72));
                    int rgb = S("target.spirit_color") != 0 ? (baseCol & 0xFFFFFF) : (lerpArgb(accA(), accB(), i / (double) Math.max(1, count - 1)) & 0xFFFFFF);
                    drawSpiritShape(g, shape, sx, sy, sr, a(((int) Math.round((t == 0 ? 235 : 150) * fade) << 24) | rgb));
                }
            }
        } finally {
            extraAlpha = prevAlpha;
        }
    }

    private static void drawTargetNurs(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, DeltaTracker tickCounter) {
        long since = System.currentTimeMillis() - targetSeenAt;
        boolean near = nearbyTarget != null && nearbyTarget.isAlive() && p.distanceTo(nearbyTarget) <= S("hitbox.range");
        boolean show = near || (targetEntity != null && targetEntity.isAlive() && since < S("target.hold") * 1000L);
        targetAlpha += ((show ? 1.0 : 0.0) - targetAlpha) * 0.2;
        LivingEntity e = near ? nearbyTarget : targetEntity;
        if (targetAlpha < 0.03 || e == null || mc.font == null || mc.getWindow() == null) return;

        Font font = mc.font;
        double max = Math.max(1.0, e.getMaxHealth()), hp = Math.max(0.0, e.getHealth());
        if (shownFor != e) { shownFor = e; shownHealth = hp; }
        shownHealth += (hp - shownHealth) * 0.12;
        double realFrac = Math.max(0.0, Math.min(1.0, hp / max));
        double trailFrac = Math.max(realFrac, Math.min(1.0, shownHealth / max));
        drawTargetSpirits(g, mc, e, tickCounter, realFrac, targetAlpha);

        String name = e.getName().getString();
        String hpText = String.format(Locale.ROOT, "HP: %.1f", hp);
        String pct = (int) Math.round(realFrac * 100.0) + "%";
        int hpColor = realFrac > 0.5 ? GREEN : (realFrac > 0.25 ? YELLOW : RED);
        int w = Math.max(150, 46 + Math.max(font.width(name), font.width(hpText) + 10 + font.width(pct)) + 10);
        int h = 44;
        int[] o = off("target");
        int x = mc.getWindow().getGuiScaledWidth() / 2 + 18 + o[0], y = mc.getWindow().getGuiScaledHeight() / 2 + 18 + o[1];
        live("target", x, y, w, h);

        extraAlpha = targetAlpha;
        try {
            int accent = pulse(0);
            roundRect(g, x - 1, y - 1, w + 2, h + 2, 7, a((0x66 << 24) | (accent & 0xFFFFFF)));
            roundRect(g, x, y, w, h, 6, a(panelBg()));
            if (!drawFace(g, e, x + 6, y + 6, 32)) {
                g.fill(x + 6, y + 6, x + 38, y + 38, a(0xFF1E1D27));
                String letter = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
                drawHudText(g, font, letter, x + 6 + (32 - font.width(letter)) / 2, y + 18, a(accent));
            }
            int tx = x + 46;
            drawHudText(g, font, name, tx, y + 7, a(WHITE));
            drawHudText(g, font, hpText, tx, y + 19, a(GRAY));
            drawHudText(g, font, pct, x + w - 8 - font.width(pct), y + 19, a(hpColor));
            int bx = tx, bw = w - 54, bh = 6, by = y + 31;
            roundRect(g, bx, by, bw, bh, 3, a(0x44FFFFFF));
            int trailW = (int) (bw * trailFrac), fillW = (int) (bw * realFrac);
            if (realFrac > 0.0 && fillW < 2) fillW = 2;
            if (trailW > fillW) g.fill(bx + fillW, by, bx + trailW, by + bh, a(0xAAF87171));
            for (int i = 0; i < fillW; i++) {
                int inset = (i == 0 || (fillW >= bw && i == fillW - 1)) ? 1 : 0;
                g.fill(bx + i, by + inset, bx + i + 1, by + bh - inset, a(lerpArgb(accA(), accB(), bw <= 1 ? 0.0 : (double) i / (bw - 1))));
            }
        } finally {
            extraAlpha = 1.0;
        }
    }

    private static void drawCompass(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        if (mc.font == null || mc.getWindow() == null) return;
        Font font = mc.font;
        int[] o = off("compass");
        int cx = mc.getWindow().getGuiScaledWidth() / 2 + o[0], w = S("compass.width"), h = 16;
        int x = cx - w / 2, y = 6 + o[1];
        live("compass", x, y, w, h);
        panel(g, x, y, w, h, pulse(2));
        double ppd = (w / 2.0 - 10) / 70.0;
        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        double heading = (((double) p.getYRot() + 180.0) % 360.0 + 360.0) % 360.0;
        for (int i = 0; i < names.length; i++) {
            double delta = ((i * 45.0 - heading + 540.0) % 360.0) - 180.0;
            if (Math.abs(delta) > 70) continue;
            int tx = cx + (int) (delta * ppd);
            String name = names[i];
            int color = Math.abs(delta) < 6 ? pulse(0) : (name.length() == 1 ? WHITE : GRAY);
            drawHudText(g, font, name, tx - font.width(name) / 2, y + 4, a(color));
        }
        g.fill(cx - 1, y + h - 2, cx + 2, y + h - 1, a(pulse(0)));
    }

    private static void drawModules(GuiGraphicsExtractor g, Minecraft mc) {
        if (mc.font == null || mc.getWindow() == null || mc.options == null) return;
        Font font = mc.font;
        List<String> list = new ArrayList<>();
        if (fullbright) list.add("Fullbright");
        if (zoomEnabled) list.add("Zoom");
        if (hitboxCustomizer) list.add("Hitbox");
        if (performanceBoost) list.add("Boost");
        if (renderTweaks) list.add("Tweaks");
        if (worldTweaks) list.add("World");
        if (glslShaders) list.add("GLSL");
        if (killAura) list.add("KillAura");
        if (triggerBot) list.add("TriggerBot");
        if (clickPearl) list.add("Pearl");
        list.add(mc.options.mainHand().get() == HumanoidArm.LEFT ? "Hand: Left" : "Hand: Right");
        list.sort((s1, s2) -> Integer.compare(font.width(s2), font.width(s1)));

        int[] o = off("modules");
        int screenW = mc.getWindow().getGuiScaledWidth(), y = 6 + o[1], startY = y, maxW = 0;
        for (int i = 0; i < list.size(); i++) {
            String s = list.get(i);
            int w = font.width(s) + 14;
            maxW = Math.max(maxW, w);
            int x = screenW - 6 - w + o[0];
            panel(g, x, y, w, 14, pulse(i * 1.3));
            drawHudText(g, font, s, x + 8, y + 3, a(WHITE));
            y += 16;
        }
        live("modules", screenW - 6 - maxW + o[0], startY, maxW, Math.max(14, y - 2 - startY));
    }

    private static void drawArmor(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        if (mc.font == null || mc.getWindow() == null) return;
        Font font = mc.font;
        String[] labels = {"HEL", "CHT", "LEG", "BTS", "HND"};
        ItemStack[] stacks = {
            p.getItemBySlot(EquipmentSlot.HEAD), p.getItemBySlot(EquipmentSlot.CHEST),
            p.getItemBySlot(EquipmentSlot.LEGS), p.getItemBySlot(EquipmentSlot.FEET), p.getMainHandItem()
        };
        List<Integer> rows = new ArrayList<>();
        for (int i = 0; i < stacks.length; i++) {
            if (stacks[i] != null && !stacks[i].isEmpty() && stacks[i].isDamageableItem()) rows.add(i);
        }
        if (rows.isEmpty()) return;
        int w = 8 + 26 + 44 + 6 + font.width("100%") + 8, h = 6 + rows.size() * 11 + 3;
        int[] o = off("armor");
        int x = mc.getWindow().getGuiScaledWidth() - w - 6 + o[0], y = mc.getWindow().getGuiScaledHeight() - h - 6 + o[1];
        live("armor", x, y, w, h);
        panel(g, x, y, w, h, pulse(4));
        for (int r = 0; r < rows.size(); r++) {
            int i = rows.get(r);
            ItemStack s = stacks[i];
            int pct = (int) Math.round(100.0 * Math.max(0, s.getMaxDamage() - s.getDamageValue()) / Math.max(1, s.getMaxDamage()));
            int color = pct > 50 ? GREEN : (pct > 25 ? YELLOW : RED);
            int ry = y + 6 + r * 11;
            drawHudText(g, font, labels[i], x + 8, ry, a(GRAY));
            g.fill(x + 34, ry + 2, x + 78, ry + 7, a(0x66FFFFFF));
            g.fill(x + 34, ry + 2, x + 34 + Math.max(1, 44 * pct / 100), ry + 7, a(color));
            drawHudText(g, font, pct + "%", x + 84, ry, a(color));
        }
    }

    // ------------------------------------------------------------------ Potions / Keystrokes / Menus / Configs

    private static final class PotionEntry {
        String name = "Effect", path = null;
        int amplifier = 0, ticks = 0, kind = 0;
        boolean infinite = false;
    }

    private static Method potionBlit = null;
    private static Object potionPipeline = null;
    private static boolean potionBlitLooked = false;

    private static Object call0(Object target, String name) {
        if (target == null) return null;
        try {
            Method m = target.getClass().getMethod(name);
            m.setAccessible(true);
            return m.invoke(target);
        } catch (Throwable t) {
            return null;
        }
    }

    private static List<PotionEntry> collectPotions(LocalPlayer p) {
        List<PotionEntry> out = new ArrayList<>();
        if (p == null) return out;
        try {
            Object col = call0(p, "getActiveEffects");
            if (!(col instanceof Collection<?> c)) return out;
            for (Object inst : c) {
                PotionEntry e = new PotionEntry();
                Object amp = call0(inst, "getAmplifier"), dur = call0(inst, "getDuration"), inf = call0(inst, "isInfiniteDuration");
                if (amp instanceof Number an) e.amplifier = an.intValue();
                if (dur instanceof Number dn) e.ticks = dn.intValue();
                e.infinite = Boolean.TRUE.equals(inf) || e.ticks < 0;
                Object holder = call0(inst, "getEffect"), effect = call0(holder, "value");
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
                for (Method m : key.getClass().getMethods()) {
                    if (m.getParameterCount() != 0 || m.getReturnType() != Identifier.class) continue;
                    Object id = m.invoke(key);
                    if (id != null) {
                        String s = id.toString();
                        int i = s.indexOf(':');
                        return i >= 0 ? s.substring(i + 1) : s;
                    }
                }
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
        return path != null ? path : "Effect";
    }

    private static int potionKind(Object effect) {
        try {
            Object cat = call0(effect, "getCategory");
            if (cat instanceof Enum<?> en) {
                String n = en.name();
                if (n.contains("HARM")) return 1;
                if (n.contains("NEUTRAL")) return 2;
            }
        } catch (Throwable ignored) {
        }
        return 0;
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
                if ((pt.length == 6 || pt.length == 7) && pt[1] == Identifier.class) {
                    potionBlit = m;
                    break;
                }
            }
            if (potionBlit != null) potionPipeline = Class.forName("net.minecraft.client.renderer.RenderPipelines").getField("GUI_TEXTURED").get(null);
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
            if (potionBlit.getParameterCount() == 7) potionBlit.invoke(g, potionPipeline, id, x, y, size, size, a(0xFFFFFFFF));
            else potionBlit.invoke(g, potionPipeline, id, x, y, size, size);
            return true;
        } catch (Throwable t) {
            potionBlit = null;
            return false;
        }
    }

    private static int[] potionsBase(int w, int h, int sw, int sh) {
        int pos = S("potions.pos");
        if (pos == 0) return new int[] {6, 46};
        if (pos == 2) return new int[] {6, sh - h - 6};
        return new int[] {sw - w - 6, (sh - h) / 2};
    }

    private static void drawPotions(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
        if (mc.font == null || mc.getWindow() == null) return;
        List<PotionEntry> list = collectPotions(p);
        if (list.isEmpty()) return;
        if (S("potions.sort") == 1) list.sort(Comparator.comparing(e -> e.name));
        else list.sort(Comparator.comparingInt(e -> e.infinite ? Integer.MAX_VALUE : e.ticks));
        int maxRows = Math.max(1, S("potions.max"));
        if (list.size() > maxRows) list = new ArrayList<>(list.subList(0, maxRows));

        boolean icons = S("potions.icons") == 1, warn = S("potions.warn") == 1;
        Font font = mc.font;
        int n = list.size(), nameW = font.width("Potions"), timeW = 0;
        String[] names = new String[n], times = new String[n];
        for (int i = 0; i < n; i++) {
            PotionEntry e = list.get(i);
            names[i] = e.amplifier + 1 > 1 ? e.name + " " + roman(e.amplifier + 1) : e.name;
            times[i] = fmtPotion(e);
            nameW = Math.max(nameW, font.width(names[i]));
            timeW = Math.max(timeW, font.width(times[i]));
        }
        int iconW = icons ? 18 : 0, w = Math.max(110, 8 + iconW + nameW + 14 + timeW + 8), h = 8 + 12 + 4 + n * 16 + 4;
        int[] base = potionsBase(w, h, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        int[] o = off("potions");
        int x = base[0] + o[0], y = base[1] + o[1];
        live("potions", x, y, w, h);
        roundRect(g, x, y, w, h, 6, a(panelBg()));
        int accent = pulse(0);
        roundRect(g, x + 9, y + 9, 8, 7, 2, a(accent));
        drawHudText(g, font, "Potions", x + 22, y + 8, a(WHITE));
        g.fill(x + 8, y + 21, x + w - 8, y + 22, a(0x33FFFFFF));
        for (int i = 0; i < n; i++) {
            PotionEntry e = list.get(i);
            int rowY = y + 25 + i * 16;
            if (icons && !drawEffectSprite(g, e.path, x + 8, rowY + 1, 12)) {
                roundRect(g, x + 8, rowY + 1, 12, 12, 3, a(e.kind == 1 ? RED : (e.kind == 2 ? GRAY : accent)));
            }
            drawHudText(g, font, names[i], x + 8 + iconW, rowY + 3, a(WHITE));
            boolean low = warn && !e.infinite && e.ticks < 200;
            drawHudText(g, font, times[i], x + w - 8 - font.width(times[i]), rowY + 3, a(low ? RED : GRAY));
        }
    }

    private static void updateKeys(Minecraft mc) {
        if (mc == null || mc.options == null) return;
        if (!keyMapsLoaded) {
            keyMapsLoaded = true;
            for (int i = 0; i < KEY_NAMES.length; i++) {
                try { keyMaps[i] = (KeyMapping) mc.options.getClass().getField(KEY_NAMES[i]).get(mc.options); }
                catch (Throwable ignored) { keyMaps[i] = null; }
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

    private static void drawKey(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, String label, float amt) {
        int bg = lerpArgb(panelBg(), (0xE0 << 24) | (accA() & 0xFFFFFF), amt);
        roundRect(g, x, y, w, h, 4, a(bg));
        int textCol = lerpArgb(WHITE, DARK, amt);
        if (label.isEmpty()) g.fill(x + w / 3, y + h / 2, x + 2 * w / 3, y + h / 2 + 1, a(textCol));
        else g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 9) / 2, a(textCol), false);
    }

    private static int[] keysSize() {
        int k = 18 + 4 * Math.max(1, Math.min(3, S("keys.size"))), gap = 3;
        boolean mouse = S("keys.mouse") == 1;
        int mouseH = (int) (k * 0.8), spaceH = (int) (k * 0.55);
        return new int[] {k * 3 + gap * 2, k * 2 + gap + (mouse ? gap + mouseH : 0) + gap + spaceH, k, gap, mouseH, spaceH};
    }

    private static int[] keysBase(int totalW, int totalH, int sw, int sh) {
        int pos = S("keys.pos");
        return new int[] {pos == 1 ? sw - totalW - 6 : 6, pos == 2 ? sh - totalH - 6 : (sh - totalH) / 2 + 24};
    }

    private static void drawKeystrokes(GuiGraphicsExtractor g, Minecraft mc) {
        if (mc.font == null || mc.getWindow() == null) return;
        Font font = mc.font;
        int[] sz = keysSize(), base = keysBase(sz[0], sz[1], mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()), o = off("keys");
        int x0 = base[0] + o[0], y0 = base[1] + o[1], k = sz[2], gap = sz[3];
        live("keys", x0, y0, sz[0], sz[1]);
        drawKey(g, font, x0 + k + gap, y0, k, k, "W", keyAmt[0]);
        int y1 = y0 + k + gap;
        drawKey(g, font, x0, y1, k, k, "A", keyAmt[1]);
        drawKey(g, font, x0 + k + gap, y1, k, k, "S", keyAmt[2]);
        drawKey(g, font, x0 + 2 * (k + gap), y1, k, k, "D", keyAmt[3]);
        int y = y1 + k + gap;
        if (S("keys.mouse") == 1) {
            int w = (sz[0] - gap) / 2;
            drawKey(g, font, x0, y, w, sz[4], S("keys.cps") == 1 ? "LMB " + LEFT_CLICKS.size() : "LMB", keyAmt[5]);
            drawKey(g, font, x0 + w + gap, y, sz[0] - w - gap, sz[4], S("keys.cps") == 1 ? "RMB " + RIGHT_CLICKS.size() : "RMB", keyAmt[6]);
            y += sz[4] + gap;
        }
        drawKey(g, font, x0, y, sz[0], sz[5], "", keyAmt[4]);
    }

    private static final class SettingRow {
        final Setting s;
        int x, y, w, h, trackX, trackW;
        SettingRow(Setting s) { this.s = s; }
    }

    private static final class ToggleEntry {
        final String title, desc, featureId, bindId;
        final boolean enabled;
        final Runnable onToggle;
        int x, y, w, h;
        ToggleEntry(String title, String desc, boolean enabled, Runnable onToggle, String featureId, String bindId) {
            this.title = title; this.desc = desc; this.enabled = enabled; this.onToggle = onToggle; this.featureId = featureId; this.bindId = bindId;
        }
    }

    private static void gradRound(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int c1, int c2) {
        r = Math.min(r, Math.min(w, h) / 2);
        for (int i = 0; i < w; i++) {
            int inset = 0;
            if (i < r) { double d = r - i - 0.5; inset = (int) Math.round(r - Math.sqrt(Math.max(0.0, r * r - d * d))); }
            else if (i >= w - r) { double d = i - (w - r) + 0.5; inset = (int) Math.round(r - Math.sqrt(Math.max(0.0, r * r - d * d))); }
            g.fill(x + i, y + inset, x + i + 1, y + h - inset, lerpArgb(c1, c2, w <= 1 ? 0.0 : (double) i / (w - 1)));
        }
    }

    private static final class VisualMenuScreen extends Screen {
        private int tab = 0, scroll = 0, maxScroll = 0, menuAlphaTrackX = 0, menuAlphaTrackW = 0, menuAlphaTrackY = 0, confirmDelSlot = -1;
        private final List<int[]> sideRects = new ArrayList<>(), slotHits = new ArrayList<>(), swatchRects = new ArrayList<>();
        private final List<ToggleEntry> entries = new ArrayList<>();
        private final List<SettingRow> rows = new ArrayList<>();
        private final int[] searchRect = new int[4], folderRect = new int[4];
        private String openFeature = null, query = "", cfgMsg = "";
        private int[] popupRect = null;
        private SettingRow dragRow = null;
        private boolean leftWasDown = isLeftDown(Minecraft.getInstance()), rightWasDown = isRightDown(Minecraft.getInstance()), draggingMenuAlpha = false, searchFocus = false;
        private long confirmDelAt = 0L, cfgMsgAt = 0L, bsSince = 0L, bsLast = 0L;
        private final boolean[] kPrev = new boolean[400];

        private VisualMenuScreen() { super(Component.literal("Visuals")); }
        @Override public boolean isPauseScreen() { return false; }
        private void flash(String text) { cfgMsg = text; cfgMsgAt = System.currentTimeMillis(); }
        private ToggleEntry e(String title, String desc, boolean on, Runnable action, String feature, String bind) { return new ToggleEntry(title, desc, on, action, feature, bind); }

        private List<ToggleEntry> buildTab(int t) {
            List<ToggleEntry> l = new ArrayList<>();
            Minecraft mc = minecraft != null ? minecraft : Minecraft.getInstance();
            boolean leftHand = mc != null && mc.options != null && mc.options.mainHand().get() == HumanoidArm.LEFT;
            if (t == 0) {
                l.add(e("Full Bright", "Maximum brightness without a potion", fullbright, VisualMod::toggleFullbright, null, "fullbright"));
                l.add(e("Custom Hand", "Swaps the main hand model side", leftHand, VisualMod::toggleCustomHand, null, "hand"));
                l.add(e("Hitbox Customizer", "Animated box and marker on targets", hitboxCustomizer, VisualMod::toggleHitbox, "hitbox", "hitbox"));
                l.add(e("Zoom", "Narrow FOV for distant targets", zoomEnabled, VisualMod::toggleZoom, "zoom", "zoom"));
                l.add(e("Performance Boost", "Lower distances and effects for FPS", performanceBoost, VisualMod::togglePerformance, "perf", "perf"));
                l.add(e("Render Tweaks", "Removes fire, nausea and hurt shake", renderTweaks, VisualMod::toggleRenderTweaks, "tweaks", "tweaks"));
                l.add(e("Keystrokes", "WASD, mouse buttons and CPS", keystrokes, VisualMod::toggleKeystrokes, "keys", "keys"));
                l.add(e("World Tweaks", "Client time and weather override", worldTweaks, VisualMod::toggleWorldTweaks, "world", "world"));
                l.add(e("GLSL Shaders", "Screen post effect from .fsh files", glslShaders, VisualMod::toggleGlslShaders, "shader", "shader"));
            } else if (t == 1) {
                l.add(e("HUD Master", "Shows or hides the whole HUD", hud, VisualMod::toggleHudMaster, "theme", "hud"));
                l.add(e("Pills (FPS / Coords)", "FPS, ping, coordinates and time", showPills, VisualMod::togglePills, null, "pills"));
                l.add(e("Compass", "Heading bar at the top", showCompass, VisualMod::toggleCompass, "compass", "compass"));
                l.add(e("Modules List", "Active modules on the right", showModules, VisualMod::toggleModules, null, "modules"));
                l.add(e("Armor Durability", "Armor and hand item durability", showArmor, VisualMod::toggleArmor, null, "armor"));
                l.add(e("Target HUD", "Health card and orbiting spirits", showTargetHud, VisualMod::toggleTargetHud, "target", "target"));
                l.add(e("Potions HUD", "Active effects with timers", showPotions, VisualMod::togglePotions, "potions", "potions"));
            } else if (t == 2) {
                l.add(e("KillAura", "SpookyTime bypass aura with aim", killAura, VisualMod::toggleKillAura, "aura", "aura"));
                l.add(e("TriggerBot", "Attacks the entity under the crosshair", triggerBot, VisualMod::toggleTriggerBot, "trigger", "trigger"));
                l.add(e("Click Pearl", "Throws an ender pearl on middle click", clickPearl, VisualMod::toggleClickPearl, "pearl", "pearlon"));
                l.add(e("Item Swap", "Totem and sphere offhand swap", itemSwap, VisualMod::toggleItemSwap, "swap", "swap"));
            } else if (t == 3) {
                l.add(e("Alt Manager", "Change offline username & saved alts", false, VisualMod::openAltManager, null, "alts"));
                l.add(e("Reload GLSL", "Recompiles the shader files", false, VisualMod::reloadShaders, null, null));
                l.add(e("Open Mod Folder", "config/visualmod with shaders", false, VisualMod::openModFolder, null, null));
                l.add(e("Reset HUD Offsets", "Puts HUD panels back in place", false, VisualMod::resetHudOffsets, null, null));
                l.add(e("Reset All Settings", "Restores default values", false, VisualMod::resetAllSettings, null, null));
                l.add(e("Disable All Visuals", "Turns off every visual module", false, VisualMod::disableAllVisuals, null, null));
            }
            return l;
        }

        private void rebuildEntries() {
            entries.clear();
            String q = query.trim().toLowerCase(Locale.ROOT);
            if (!q.isEmpty()) {
                for (int t = 0; t <= 3; t++) for (ToggleEntry en : buildTab(t))
                    if (en.title.toLowerCase(Locale.ROOT).contains(q) || en.desc.toLowerCase(Locale.ROOT).contains(q)) entries.add(en);
            } else if (tab <= 3) entries.addAll(buildTab(tab));
        }

        private void pollKeys(Minecraft mc) {
            long now = System.currentTimeMillis();
            for (int k = 32; k <= 90; k++) {
                if (!(k == 32 || (k >= 48 && k <= 57) || (k >= 65 && k <= 90))) continue;
                boolean d = rawKeyDown(mc, k);
                if (d && !kPrev[k] && searchFocus && query.length() < 24) { query += (k >= 65 && k <= 90) ? (char) (k + 32) : (char) k; scroll = 0; }
                kPrev[k] = d;
            }
            boolean bs = rawKeyDown(mc, 259);
            if (bs && searchFocus && !query.isEmpty()) {
                if (bsSince == 0L) { bsSince = now; bsLast = now; query = query.substring(0, query.length() - 1); }
                else if (now - bsSince > 350L && now - bsLast > 40L) { bsLast = now; query = query.substring(0, query.length() - 1); }
            }
            if (!bs) bsSince = 0L;
            boolean down = rawKeyDown(mc, 264), up = rawKeyDown(mc, 265);
            if (down && !kPrev[264]) scroll += 44;
            if (up && !kPrev[265]) scroll -= 44;
            kPrev[264] = down; kPrev[265] = up;
        }

        private void cfgButton(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, String label, boolean enabled, int mx, int my) {
            boolean hov = enabled && mx >= x && mx <= x + w && my >= y && my <= y + h;
            roundRect(g, x, y, w, h, 4, !enabled ? 0xFF201F29 : (hov ? accA() : 0xFF2D2B38));
            g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 9) / 2, !enabled ? 0xFF4B4958 : (hov ? DARK : WHITE), false);
        }

        private void drawConfigSlots(GuiGraphicsExtractor g, Font font, int x0, int y0, int totalW, int mouseX, int mouseY) {
            slotHits.clear();
            if (confirmDelSlot >= 0 && System.currentTimeMillis() - confirmDelAt > 3000L) confirmDelSlot = -1;
            int gapX = 10, gapY = 8, cardH = 40, cardW = (totalW - gapX) / 2;
            for (int i = 0; i < CONFIG_SLOTS; i++) {
                int slot = i + 1, cx = x0 + (i % 2) * (cardW + gapX), cy = y0 + (i / 2) * (cardH + gapY);
                boolean exists = configExists(slot);
                if (exists) gradRound(g, cx, cy, cardW, cardH, 6, lerpArgb(accA(), 0xFF121218, 0.55), lerpArgb(accB(), 0xFF121218, 0.55));
                else roundRect(g, cx, cy, cardW, cardH, 6, withAlpha(CARD_BG, S("theme.menu_alpha")));
                g.text(font, "Config " + slot, cx + 10, cy + 8, WHITE, false);
                g.text(font, exists ? configDate(slot) : "Empty", cx + 10, cy + 22, exists ? 0xCCFFFFFF : GRAY, false);
                int bw = 32, bh = 16, by = cy + (cardH - bh) / 2, xDel = cx + cardW - 8 - bw, xLoad = xDel - 5 - bw, xSave = xLoad - 5 - bw;
                cfgButton(g, font, xSave, by, bw, bh, "Save", true, mouseX, mouseY);
                cfgButton(g, font, xLoad, by, bw, bh, "Load", exists, mouseX, mouseY);
                cfgButton(g, font, xDel, by, bw, bh, confirmDelSlot == slot ? "Sure?" : "Del", exists, mouseX, mouseY);
                slotHits.add(new int[] {xSave, by, bw, bh, slot, 0});
                if (exists) { slotHits.add(new int[] {xLoad, by, bw, bh, slot, 1}); slotHits.add(new int[] {xDel, by, bw, bh, slot, 2}); }
            }
        }

        private void runSlotAction(int slot, int action) {
            if (action == 0) { confirmDelSlot = -1; flash(saveConfig(slot) ? "Config " + slot + " saved" : "Config " + slot + ": save failed"); }
            else if (action == 1) { confirmDelSlot = -1; flash(loadConfig(slot) ? "Config " + slot + " loaded" : "Config " + slot + ": load failed"); }
            else if (confirmDelSlot == slot) { deleteConfig(slot); confirmDelSlot = -1; flash("Config " + slot + " deleted"); }
            else { confirmDelSlot = slot; confirmDelAt = System.currentTimeMillis(); }
        }

        private void sideIcon(GuiGraphicsExtractor g, int id, int cx, int cy, int col) {
            frame(g, cx - 4, cy - 4, cx + 4, cy + 4, 1, col);
        }

        private void setMenuAlphaFromX(int mx) {
            Setting s = SETTINGS.get("theme.menu_alpha");
            if (s == null || menuAlphaTrackW <= 0) return;
            int v = s.min + (int) Math.round(Math.max(0.0, Math.min(1.0, (mx - menuAlphaTrackX) / (double) menuAlphaTrackW)) * (s.max - s.min));
            if (v != s.value) { s.value = v; onSettingChanged("theme"); }
        }

        private void drawStyleBar(GuiGraphicsExtractor g, Font font, int x, int y, int w, int mouseX, int mouseY) {
            swatchRects.clear();
            int menuA = S("theme.menu_alpha"), palIdx = Math.max(0, Math.min(PALETTES.length - 1, S("theme.palette"))), alphaBoxW = 148;
            roundRect(g, x, y, alphaBoxW, 22, 6, withAlpha(0xFF16151D, menuA));
            g.text(font, "Alpha", x + 8, y + 4, GRAY, false);
            g.text(font, menuA + "%", x + alphaBoxW - 8 - font.width(menuA + "%"), y + 4, accA(), false);
            menuAlphaTrackX = x + 8; menuAlphaTrackW = alphaBoxW - 16; menuAlphaTrackY = y + 16;
            g.fill(menuAlphaTrackX, menuAlphaTrackY, menuAlphaTrackX + menuAlphaTrackW, menuAlphaTrackY + 2, 0x33FFFFFF);
            Setting alphaSetting = SETTINGS.get("theme.menu_alpha");
            double frac = alphaSetting == null ? 1.0 : (alphaSetting.value - alphaSetting.min) / (double) Math.max(1, alphaSetting.max - alphaSetting.min);
            int fw = (int) (menuAlphaTrackW * frac);
            if (fw > 0) gradRound(g, menuAlphaTrackX, menuAlphaTrackY, fw, 2, 1, accA(), accB());
            int swAreaX = x + alphaBoxW + 8, swAreaW = w - alphaBoxW - 8;
            roundRect(g, swAreaX, y, swAreaW, 22, 6, withAlpha(0xFF16151D, menuA));
            int gap = 4, count = PALETTES.length, swW = Math.max(12, (swAreaW - 12 - gap * (count - 1)) / count), sx = swAreaX + 6, sy = y + 5;
            for (int i = 0; i < count; i++) {
                int bx = sx + i * (swW + gap);
                gradRound(g, bx, sy, swW, 12, 3, PALETTES[i][0], PALETTES[i][1]);
                if (i == palIdx) frame(g, bx - 1, sy - 1, bx + swW + 1, sy + 13, 1, WHITE);
                swatchRects.add(new int[] {bx, sy, swW, 12, i});
            }
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            if (minecraft == null || minecraft.font == null) return;
            lastMouseX = mouseX; lastMouseY = mouseY;
            pollKeys(minecraft); rebuildEntries(); rows.clear(); popupRect = null;
            Font font = minecraft.font;
            int menuA = S("theme.menu_alpha"), sidebarW = 128, panelW = Math.min(width - 24, 640), panelH = Math.min(height - 24, 336);
            int px = (width - panelW) / 2, py = (height - panelH) / 2;
            roundRect(g, px, py, panelW, panelH, 8, menuBg());
            roundRect(g, px, py, sidebarW, panelH, 8, sidebarBg());
            gradRound(g, px + 10, py + 10, 24, 24, 7, accA(), accB());
            g.text(font, "VisualMod", px + 40, py + 12, WHITE, true);

            sideRects.clear();
            String[] mainNames = {"Visuals", "HUD", "Combat", "Utility"}, otherNames = {"Configs", "Binds", "Alts", "Move HUD"};
            int y = py + 58;
            for (int i = 0; i < mainNames.length; i++) { drawSideItem(g, font, px + 8, y, sidebarW - 16, 20, i, mainNames[i], tab == i && query.isEmpty(), mouseX, mouseY); y += 23; }
            y += 14;
            for (int i = 0; i < otherNames.length; i++) { int id = 4 + i; drawSideItem(g, font, px + 8, y, sidebarW - 16, 20, id, otherNames[i], id == 4 && tab == 4 && query.isEmpty(), mouseX, mouseY); y += 22; }
            drawSideItem(g, font, px + 8, py + panelH - 28, sidebarW - 16, 20, 8, "Close", false, mouseX, mouseY);

            int contentX = px + sidebarW + 12, contentW = panelW - sidebarW - 24, topY = py + 10, folderW = 22, searchW = contentW - folderW - 8;
            searchRect[0] = contentX; searchRect[1] = topY; searchRect[2] = searchW; searchRect[3] = 22;
            roundRect(g, contentX, topY, searchW, 22, 6, withAlpha(0xFF16151D, menuA));
            g.text(font, query.isEmpty() && !searchFocus ? "Search" : query, contentX + 22, topY + 7, query.isEmpty() && !searchFocus ? GRAY : WHITE, false);
            folderRect[0] = contentX + searchW + 8; folderRect[1] = topY; folderRect[2] = folderW; folderRect[3] = 22;
            roundRect(g, folderRect[0], topY, folderW, 22, 6, withAlpha(0xFF16151D, menuA));
            drawStyleBar(g, font, contentX, topY + 27, contentW, mouseX, mouseY);

            int gridTop = topY + 57, viewBottom = py + panelH - 22;
            if (tab == 4 && query.isEmpty()) {
                slotHits.clear();
                drawConfigSlots(g, font, contentX, gridTop, contentW, mouseX, mouseY);
            } else {
                slotHits.clear();
                int cardW = (contentW - 10) / 2, cardH = 36, stride = 44;
                maxScroll = Math.max(0, Math.max(1, (entries.size() + 1) / 2) * stride - 8 - (viewBottom - gridTop));
                scroll = Math.max(0, Math.min(maxScroll, scroll));
                for (int i = 0; i < entries.size(); i++) {
                    ToggleEntry en = entries.get(i);
                    int cx = contentX + (i % 2) * (cardW + 10), cy = gridTop + (i / 2) * stride - scroll;
                    boolean visible = cy >= gridTop && cy + cardH <= viewBottom;
                    en.x = cx; en.y = cy; en.w = visible ? cardW : 0; en.h = visible ? cardH : 0;
                    if (!visible) continue;
                    if (en.enabled) gradRound(g, cx, cy, cardW, cardH, 6, withAlpha(accA(), menuA), withAlpha(accB(), menuA));
                    else roundRect(g, cx, cy, cardW, cardH, 6, withAlpha(CARD_BG, menuA));
                    g.text(font, en.title, cx + 10, cy + 8, WHITE, en.enabled);
                    g.text(font, en.desc, cx + 10, cy + 21, en.enabled ? 0xCCFFFFFF : GRAY, false);
                }
            }

            drawPopup(g, font, mouseX, mouseY);
            if (draggingMenuAlpha) { if (isLeftDown(minecraft)) setMenuAlphaFromX(mouseX); else draggingMenuAlpha = false; }
            if (dragRow != null) { if (isLeftDown(minecraft)) setSliderFromX(dragRow, mouseX); else dragRow = null; }
            boolean down = isLeftDown(minecraft);
            if (down && !leftWasDown) handleClickAt(mouseX, mouseY, 0);
            leftWasDown = down;
            boolean rdown = isRightDown(minecraft);
            if (rdown && !rightWasDown) handleClickAt(mouseX, mouseY, 1);
            rightWasDown = rdown;
        }

        private void drawSideItem(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, int id, String label, boolean active, int mx, int my) {
            if (active) gradRound(g, x, y, w, h, 6, accA(), accB());
            sideIcon(g, id, x + 12, y + h / 2, active ? WHITE : GRAY);
            g.text(font, label, x + 26, y + (h - 8) / 2 + 1, active ? WHITE : GRAY, active);
            sideRects.add(new int[] {x, y, w, h, id});
        }

        private void drawPopup(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
            if (openFeature == null) return;
            List<Setting> list = FEATURE_SETTINGS.get(openFeature);
            ToggleEntry anchor = null;
            for (ToggleEntry en : entries) if (openFeature.equals(en.featureId)) anchor = en;
            if (list == null || list.isEmpty() || anchor == null) { openFeature = null; return; }
            int pw = 248, ph = 32;
            for (Setting s : list) ph += (s.type == Setting.SLIDER) ? 26 : 20;
            int px = Math.max(6, Math.min(anchor.x, width - pw - 6)), py = Math.min(height - ph - 6, anchor.y + anchor.h + 4);
            popupRect = new int[] {px, py, pw, ph};
            roundRect(g, px, py, pw, ph, 8, withAlpha(0xFF16151D, Math.max(70, S("theme.menu_alpha"))));
            g.text(font, anchor.title + " settings", px + 12, py + 9, WHITE, false);
            int ry = py + 26;
            for (Setting s : list) {
                SettingRow r = new SettingRow(s);
                r.x = px; r.y = ry; r.w = pw; r.h = (s.type == Setting.SLIDER) ? 26 : 20;
                rows.add(r);
                g.text(font, s.label, px + 12, ry + 5, GRAY, false);
                if (s.type == Setting.SLIDER) {
                    r.trackX = px + 12; r.trackW = pw - 24;
                    g.fill(r.trackX, ry + 18, r.trackX + r.trackW, ry + 21, 0x33FFFFFF);
                    int fw = (int) (r.trackW * ((s.value - s.min) / (double) Math.max(1, s.max - s.min)));
                    if (fw > 0) gradRound(g, r.trackX, ry + 18, fw, 3, 1, accA(), accB());
                    g.text(font, s.display(), px + pw - 12 - font.width(s.display()), ry + 5, accA(), false);
                } else {
                    g.text(font, s.display(), px + pw - 12 - font.width(s.display()), ry + 5, accA(), false);
                }
                ry += r.h;
            }
        }

        private void setSliderFromX(SettingRow row, int mx) {
            int v = row.s.min + (int) Math.round(Math.max(0.0, Math.min(1.0, (mx - row.trackX) / (double) Math.max(1, row.trackW))) * (row.s.max - row.s.min));
            if (v != row.s.value) { row.s.value = v; onSettingChanged(openFeature); }
        }

        private void handleSettingClick(SettingRow row, int mx, int button) {
            Setting s = row.s;
            if (s.type == Setting.SLIDER) { if (button == 1) { s.value = s.def; onSettingChanged(openFeature); } else { dragRow = row; setSliderFromX(row, mx); } return; }
            if (debounce()) return;
            if (s.type == Setting.CHOICE) s.value = (s.value + (button == 1 ? s.max : 1)) % (s.max + 1);
            else s.value = 1 - s.value;
            onSettingChanged(openFeature);
        }

        @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { clickEvents++; return handleClickAt(lastMouseX, lastMouseY, event != null ? event.button() : 0) || super.mouseClicked(event, doubleClick); }
        private boolean inRect(int[] r, int mx, int my) { return mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]; }

        private boolean handleClickAt(int mx, int my, int button) {
            if (popupRect != null && inRect(popupRect, mx, my)) {
                for (SettingRow r : rows) if (my >= r.y && my < r.y + r.h) { handleSettingClick(r, mx, button); break; }
                return true;
            }
            if (menuAlphaTrackW > 0 && mx >= menuAlphaTrackX - 4 && mx <= menuAlphaTrackX + menuAlphaTrackW + 4 && my >= menuAlphaTrackY - 14 && my <= menuAlphaTrackY + 6) {
                if (button == 1) { Setting s = SETTINGS.get("theme.menu_alpha"); if (s != null) { s.value = s.def; onSettingChanged("theme"); } }
                else { draggingMenuAlpha = true; setMenuAlphaFromX(mx); }
                return true;
            }
            for (int[] sw : swatchRects) if (inRect(sw, mx, my)) { if (!debounce()) { SETTINGS.get("theme.palette").value = sw[4]; onSettingChanged("theme"); } return true; }
            for (int[] r : sideRects) if (inRect(r, mx, my)) {
                if (debounce()) return true;
                int id = r[4]; openFeature = null; searchFocus = false;
                if (id <= 4) { tab = id; query = ""; scroll = 0; }
                else if (id == 5) openBinds();
                else if (id == 6) openAltManager();
                else if (id == 7) openHudEditor();
                else onClose();
                return true;
            }
            if (inRect(searchRect, mx, my)) { searchFocus = true; openFeature = null; return true; }
            if (inRect(folderRect, mx, my)) { if (!debounce()) openModFolder(); return true; }
            searchFocus = false;
            if (tab == 4 && query.isEmpty()) for (int[] hit : slotHits) if (inRect(hit, mx, my)) { if (!debounce()) runSlotAction(hit[4], hit[5]); return true; }
            for (ToggleEntry en : entries) if (en.w > 0 && mx >= en.x && mx <= en.x + en.w && my >= en.y && my <= en.y + en.h) {
                if (debounce()) return true;
                if (button == 1) { if (en.featureId != null) openFeature = en.featureId.equals(openFeature) ? null : en.featureId; }
                else if (en.onToggle != null) en.onToggle.run();
                return true;
            }
            openFeature = null;
            return false;
        }

        private boolean debounce() { long now = System.currentTimeMillis(); if (now - lastClickTimeMs < 250) return true; lastClickTimeMs = now; return false; }
    }

    private static final class AltManagerScreen extends Screen {
        private String input;
        private boolean leftWasDown = isLeftDown(Minecraft.getInstance());
        private boolean rightWasDown = isRightDown(Minecraft.getInstance());
        private final List<int[]> altRows = new ArrayList<>();
        private final int[] applyBtn = new int[4];
        private final int[] randomBtn = new int[4];
        private final int[] backBtn = new int[4];
        private final boolean[] kPrev = new boolean[400];
        private long bsSince = 0L;
        private long bsLast = 0L;

        private AltManagerScreen() {
            super(Component.literal("Alt Manager"));
            this.input = getCurrentUsername();
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        private void pollInput(Minecraft mc) {
            long now = System.currentTimeMillis();
            boolean shift = rawKeyDown(mc, 340) || rawKeyDown(mc, 344);
            for (int k = 48; k <= 90; k++) {
                boolean isNum = k >= 48 && k <= 57;
                boolean isLetter = k >= 65 && k <= 90;
                if (!isNum && !isLetter) continue;
                boolean d = rawKeyDown(mc, k);
                if (d && !kPrev[k] && input.length() < 16) {
                    char ch = (char) k;
                    if (isLetter && !shift) ch = Character.toLowerCase(ch);
                    input += ch;
                }
                kPrev[k] = d;
            }
            boolean minus = rawKeyDown(mc, 45);
            if (minus && !kPrev[45] && shift && input.length() < 16) {
                input += '_';
            }
            kPrev[45] = minus;

            boolean bs = rawKeyDown(mc, 259);
            if (bs && !input.isEmpty()) {
                if (bsSince == 0L) {
                    bsSince = now;
                    bsLast = now;
                    input = input.substring(0, input.length() - 1);
                } else if (now - bsSince > 350L && now - bsLast > 45L) {
                    bsLast = now;
                    input = input.substring(0, input.length() - 1);
                }
            }
            if (!bs) bsSince = 0L;

            boolean enter = rawKeyDown(mc, 257);
            if (enter && !kPrev[257]) {
                changeOfflineNick(input);
            }
            kPrev[257] = enter;
        }

        private boolean in(int[] r, int mx, int my) {
            return mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
        }

        private void drawBtn(GuiGraphicsExtractor g, Font font, int[] r, String text, boolean accent, int mx, int my) {
            boolean hov = in(r, mx, my);
            int bg = accent ? (hov ? accB() : accA()) : (hov ? 0xFF343242 : 0xFF262432);
            roundRect(g, r[0], r[1], r[2], r[3], 5, bg);
            g.text(font, text, r[0] + (r[2] - font.width(text)) / 2, r[1] + (r[3] - 8) / 2, accent ? DARK : WHITE, false);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            if (minecraft == null || minecraft.font == null) return;
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            pollInput(minecraft);

            Font font = minecraft.font;
            int panelW = Math.min(width - 24, 420);
            int panelH = Math.min(height - 24, 290);
            int px = (width - panelW) / 2;
            int py = (height - panelH) / 2;

            roundRect(g, px, py, panelW, panelH, 8, menuBg());
            g.text(font, "Alt Manager (Offline)", px + 16, py + 14, WHITE, true);
            String cur = "Текущий: " + getCurrentUsername();
            g.text(font, cur, px + panelW - 16 - font.width(cur), py + 14, accA(), false);

            int boxX = px + 16, boxY = py + 38, boxW = panelW - 32, boxH = 24;
            roundRect(g, boxX, boxY, boxW, boxH, 5, 0xFF16151D);
            frame(g, boxX, boxY, boxX + boxW, boxY + boxH, 1, accA());
            String blink = (System.currentTimeMillis() / 500L) % 2 == 0 ? "_" : "";
            g.text(font, input + blink, boxX + 8, boxY + 8, WHITE, false);

            int bw = (boxW - 16) / 3;
            applyBtn[0] = boxX; applyBtn[1] = boxY + 32; applyBtn[2] = bw; applyBtn[3] = 22;
            randomBtn[0] = boxX + bw + 8; randomBtn[1] = boxY + 32; randomBtn[2] = bw; randomBtn[3] = 22;
            backBtn[0] = boxX + (bw + 8) * 2; backBtn[1] = boxY + 32; backBtn[2] = bw; backBtn[3] = 22;

            drawBtn(g, font, applyBtn, "Сменить ник", true, mouseX, mouseY);
            drawBtn(g, font, randomBtn, "Случайный", false, mouseX, mouseY);
            drawBtn(g, font, backBtn, "Назад", false, mouseX, mouseY);

            if (!altStatus.isEmpty() && System.currentTimeMillis() - altStatusAt < 4000L) {
                g.text(font, altStatus, boxX, boxY + 60, GREEN, false);
            }

            altRows.clear();
            int listY = boxY + 76;
            g.text(font, "Сохранённые аккаунты (ЛКМ - вход, ПКМ - удалить):", boxX, listY - 12, GRAY, false);
            int maxVisible = Math.max(1, (py + panelH - 14 - listY) / 22);
            for (int i = 0; i < Math.min(savedAlts.size(), maxVisible); i++) {
                String alt = savedAlts.get(i);
                int ry = listY + i * 22;
                boolean active = alt.equals(getCurrentUsername());
                boolean hov = mouseX >= boxX && mouseX <= boxX + boxW && mouseY >= ry && mouseY <= ry + 18;
                roundRect(g, boxX, ry, boxW, 18, 4, active ? trackOn() : (hov ? 0xFF282634 : CARD_BG));
                g.text(font, alt, boxX + 8, ry + 5, active ? WHITE : GRAY, false);
                altRows.add(new int[] {boxX, ry, boxW, 18, i});
            }

            boolean down = isLeftDown(minecraft);
            if (down && !leftWasDown) {
                if (in(applyBtn, mouseX, mouseY)) {
                    changeOfflineNick(input);
                } else if (in(randomBtn, mouseX, mouseY)) {
                    input = "Player_" + RNG.nextInt(1000, 9999);
                    changeOfflineNick(input);
                } else if (in(backBtn, mouseX, mouseY)) {
                    onClose();
                } else {
                    for (int[] row : altRows) {
                        if (in(row, mouseX, mouseY)) {
                            String chosen = savedAlts.get(row[4]);
                            input = chosen;
                            changeOfflineNick(chosen);
                            break;
                        }
                    }
                }
            }
            leftWasDown = down;

            boolean rdown = isRightDown(minecraft);
            if (rdown && !rightWasDown) {
                for (int[] row : altRows) {
                    if (in(row, mouseX, mouseY)) {
                        String removed = savedAlts.remove(row[4]);
                        saveAlts();
                        setAltStatus("Удалён: " + removed);
                        break;
                    }
                }
            }
            rightWasDown = rdown;
        }
    }

    private static final class BindsScreen extends Screen {
        private final List<int[]> nameRects = new ArrayList<>(), boxRects = new ArrayList<>();
        private boolean leftWasDown = isLeftDown(Minecraft.getInstance()), rightWasDown = isRightDown(Minecraft.getInstance());
        private BindsScreen() { super(Component.literal("Binds")); capturingId = null; }
        @Override public boolean isPauseScreen() { return false; }
        @Override public void onClose() { capturingId = null; super.onClose(); }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            if (minecraft == null || minecraft.font == null) return;
            lastMouseX = mouseX; lastMouseY = mouseY;
            Font font = minecraft.font;
            List<Feature> fs = features();
            int cols = 2, gap = 6, rowsN = Math.max(1, (fs.size() + 1) / 2);
            int panelW = Math.min(width - 24, 560), panelH = Math.min(height - 24, 82 + rowsN * 28);
            int px = (width - panelW) / 2, py = (height - panelH) / 2, rowH = Math.max(14, Math.min(22, (panelH - 82) / rowsN - gap));
            roundRect(g, px, py, panelW, panelH, 8, menuBg());
            g.text(font, "Binds", px + 36, py + 13, WHITE, false);
            nameRects.clear(); boxRects.clear();
            scanCapture(minecraft);
            int cardW = (panelW - 44) / cols;
            for (int i = 0; i < fs.size(); i++) {
                Feature f = fs.get(i);
                int cx = px + 16 + (i % cols) * (cardW + 12), cy = py + 40 + (i / cols) * (rowH + gap);
                roundRect(g, cx, cy, cardW, rowH, 5, withAlpha(CARD_BG, S("theme.menu_alpha")));
                g.text(font, f.title, cx + 10, cy + (rowH - 9) / 2, WHITE, false);
                int bw = 56, bh = rowH - 6, bx = cx + cardW - bw - 4, by = cy + 3;
                int bound = binds.getOrDefault(f.id, 0);
                roundRect(g, bx, by, bw, bh, 4, f.id.equals(capturingId) ? pulse(0) : (bound != 0 ? trackOn() : TOGGLE_OFF_TRACK));
                String label = f.id.equals(capturingId) ? "..." : keyName(bound);
                g.text(font, label, bx + (bw - font.width(label)) / 2, by + (bh - 9) / 2, WHITE, false);
                nameRects.add(new int[] {cx, cy, cardW - bw - 8, rowH});
                boxRects.add(new int[] {bx, by, bw, bh});
            }
            boolean down = isLeftDown(minecraft); if (down && !leftWasDown) handleClickAt(mouseX, mouseY, 0); leftWasDown = down;
            boolean rdown = isRightDown(minecraft); if (rdown && !rightWasDown) handleClickAt(mouseX, mouseY, 1); rightWasDown = rdown;
        }

        private boolean handleClickAt(int mx, int my, int button) {
            List<Feature> fs = features();
            for (int i = 0; i < boxRects.size() && i < fs.size(); i++) {
                int[] b = boxRects.get(i);
                if (mx >= b[0] && mx <= b[0] + b[2] && my >= b[1] && my <= b[1] + b[3]) {
                    Feature f = fs.get(i);
                    if (button == 1) { binds.remove(f.id); saveBinds(); capturingId = null; }
                    else { capturingId = f.id; captureStart = System.currentTimeMillis(); }
                    return true;
                }
            }
            return false;
        }
    }

    private static final class HudMoveScreen extends Screen {
        private static final String[] IDS = {"pills", "compass", "modules", "armor", "target", "potions", "keys"};
        private String dragId = null, selId = "pills";
        private double dragOffsetX = 0.0, dragOffsetY = 0.0;
        private boolean leftWasDown = isLeftDown(Minecraft.getInstance());
        private HudMoveScreen() { super(Component.literal("Move HUD")); }
        @Override public boolean isPauseScreen() { return false; }
        @Override public void onClose() { saveOffsets(); super.onClose(); }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            if (minecraft == null || minecraft.font == null) return;
            for (String id : IDS) {
                int[] r = hudRect(id, width, height);
                frame(g, r[0], r[1], r[0] + r[2], r[1] + r[3], id.equals(selId) ? 2 : 1, accA());
                g.text(minecraft.font, hudName(id), r[0] + 2, Math.max(2, r[1] - 10), WHITE, false);
            }
            boolean down = isLeftDown(minecraft);
            if (down && !leftWasDown) {
                for (String id : IDS) {
                    int[] r = hudRect(id, width, height);
                    if (mouseX >= r[0] && mouseX <= r[0] + r[2] && mouseY >= r[1] && mouseY <= r[1] + r[3]) {
                        dragId = id; selId = id; dragOffsetX = mouseX - r[0]; dragOffsetY = mouseY - r[1]; break;
                    }
                }
            }
            if (down && dragId != null) {
                int[] r = hudRect(dragId, width, height), o = off(dragId);
                o[0] += (int) Math.round(mouseX - dragOffsetX) - r[0];
                o[1] += (int) Math.round(mouseY - dragOffsetY) - r[1];
            }
            if (!down && leftWasDown && dragId != null) { dragId = null; saveOffsets(); }
            leftWasDown = down;
        }
    }

    private static String hudName(String id) { return id; }
    private static int[] hudRect(String id, int sw, int sh) {
        int[] r = liveRect(id);
        if (r != null) return r;
        int[] o = off(id);
        return new int[] {6 + o[0], 6 + o[1], 120, 32};
    }

    private static Path configSlotPath(int slot) { return FabricLoader.getInstance().getConfigDir().resolve("visualmod_config_" + slot + ".properties"); }
    private static boolean configExists(int slot) { return Files.exists(configSlotPath(slot)); }
    private static String configDate(int slot) {
        try { return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(LocalDateTime.ofInstant(Instant.ofEpochMilli(Files.getLastModifiedTime(configSlotPath(slot)).toMillis()), ZoneId.systemDefault())); }
        catch (Exception e) { return "saved"; }
    }
    private static void putFlag(Properties p, String key, boolean value) { p.setProperty("f." + key, String.valueOf(value)); }
    private static boolean getFlag(Properties p, String key, boolean def) { String v = p.getProperty("f." + key); return v == null ? def : Boolean.parseBoolean(v.trim()); }

    private static boolean saveConfig(int slot) {
        Properties p = new Properties();
        for (Setting st : SETTINGS.values()) p.setProperty("s." + st.id, String.valueOf(st.value));
        putFlag(p, "fullbright", fullbright); putFlag(p, "hud", hud); putFlag(p, "zoom", zoomEnabled);
        putFlag(p, "hitbox", hitboxCustomizer); putFlag(p, "performance", performanceBoost); putFlag(p, "renderTweaks", renderTweaks);
        putFlag(p, "keystrokes", keystrokes); putFlag(p, "worldTweaks", worldTweaks); putFlag(p, "glslShaders", glslShaders);
        putFlag(p, "clickPearl", clickPearl); putFlag(p, "itemSwap", itemSwap); putFlag(p, "killAura", killAura); putFlag(p, "triggerBot", triggerBot);
        try (OutputStream out = Files.newOutputStream(configSlotPath(slot))) { p.store(out, "VisualMod config " + slot); return true; }
        catch (Exception ex) { return false; }
    }

    private static boolean loadConfig(int slot) {
        Path path = configSlotPath(slot);
        if (!Files.exists(path)) return false;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(path)) { p.load(in); } catch (Exception ex) { return false; }
        for (Setting st : SETTINGS.values()) {
            String v = p.getProperty("s." + st.id);
            if (v != null) try { st.value = Math.max(st.min, Math.min(st.max, Integer.parseInt(v.trim()))); } catch (NumberFormatException ignored) {}
        }
        fullbright = getFlag(p, "fullbright", fullbright); hud = getFlag(p, "hud", hud); zoomEnabled = getFlag(p, "zoom", zoomEnabled);
        hitboxCustomizer = getFlag(p, "hitbox", hitboxCustomizer); renderTweaks = getFlag(p, "renderTweaks", renderTweaks);
        keystrokes = getFlag(p, "keystrokes", keystrokes); worldTweaks = getFlag(p, "worldTweaks", worldTweaks);
        glslShaders = getFlag(p, "glslShaders", glslShaders); clickPearl = getFlag(p, "clickPearl", clickPearl);
        itemSwap = getFlag(p, "itemSwap", itemSwap); killAura = getFlag(p, "killAura", killAura); triggerBot = getFlag(p, "triggerBot", triggerBot);
        saveSettings();
        return true;
    }

    private static void deleteConfig(int slot) { try { Files.deleteIfExists(configSlotPath(slot)); } catch (Exception ignored) {} }
    private static Path configPath() { return FabricLoader.getInstance().getConfigDir().resolve("visualmod_hud.properties"); }
    private static Path settingsPath() { return FabricLoader.getInstance().getConfigDir().resolve("visualmod_settings.properties"); }
    private static Path bindsPath() { return FabricLoader.getInstance().getConfigDir().resolve("visualmod_binds.properties"); }

    private static void loadOffsets() {
        Path path = configPath();
        if (!Files.exists(path)) return;
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
            for (String key : offsets.keySet()) offsets.put(key, new int[] {Integer.parseInt(props.getProperty(key + ".x", "0").trim()), Integer.parseInt(props.getProperty(key + ".y", "0").trim())});
        } catch (Exception ignored) {}
    }

    private static void saveOffsets() {
        Properties props = new Properties();
        for (Map.Entry<String, int[]> e : offsets.entrySet()) { props.setProperty(e.getKey() + ".x", String.valueOf(e.getValue()[0])); props.setProperty(e.getKey() + ".y", String.valueOf(e.getValue()[1])); }
        try (OutputStream out = Files.newOutputStream(configPath())) { props.store(out, "VisualMod HUD offsets"); } catch (Exception ignored) {}
    }

    private static void loadSettings() {
        Path path = settingsPath();
        if (!Files.exists(path)) return;
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
            for (Setting s : SETTINGS.values()) { String v = props.getProperty(s.id); if (v != null) try { s.value = Math.max(s.min, Math.min(s.max, Integer.parseInt(v.trim()))); } catch (NumberFormatException ignored) {} }
        } catch (Exception ignored) {}
    }

    private static void saveSettings() {
        Properties props = new Properties();
        for (Setting s : SETTINGS.values()) props.setProperty(s.id, String.valueOf(s.value));
        try (OutputStream out = Files.newOutputStream(settingsPath())) { props.store(out, "VisualMod settings"); } catch (Exception ignored) {}
    }

    private static void loadBinds() {
        Path path = bindsPath();
        if (!Files.exists(path)) return;
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
            for (String id : props.stringPropertyNames()) try { int k = Integer.parseInt(props.getProperty(id).trim()); if (k != 0) binds.put(id, k); } catch (NumberFormatException ignored) {}
        } catch (Exception ignored) {}
    }

    private static void saveBinds() {
        Properties props = new Properties();
        for (Map.Entry<String, Integer> e : binds.entrySet()) props.setProperty(e.getKey(), String.valueOf(e.getValue()));
        try (OutputStream out = Files.newOutputStream(bindsPath())) { props.store(out, "VisualMod binds"); } catch (Exception ignored) {}
    }

    private static void roundRect(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
        for (int dy = 0; dy < h; dy++) {
            int inset = 0;
            if (dy < r) { double d = r - dy - 0.5; inset = (int) Math.round(r - Math.sqrt(Math.max(0.0, r * r - d * d))); }
            else if (dy >= h - r) { double d = dy - (h - r) + 0.5; inset = (int) Math.round(r - Math.sqrt(Math.max(0.0, r * r - d * d))); }
            g.fill(x + inset, y + dy, x + w - inset, y + dy + 1, color);
        }
    }

    private static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int accent) {
        int bg = a(panelBg());
        g.fill(x + 1, y, x + w - 1, y + h, bg);
        g.fill(x, y + 1, x + w, y + h - 1, bg);
        g.fill(x, y + 1, x + 2, y + h - 1, a(accent));
    }

    private static String capitalize(String s) { return (s == null || s.isEmpty()) ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
