package com.example;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import java.awt.Desktop;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

public class VisualMod implements ClientModInitializer {

    public static final String MOD_ID = "visualmod";

    private static final int KEY_ESCAPE = 256;
    private static final int KEY_BACKSPACE = 259;
    private static final int KEY_RSHIFT = 344;

    // --- Темы / цвета клиента ---
    public enum ClientTheme {
        CYAN("Cyan Pulse", 0x38BDF8, 0x0EA5E9),
        VIOLET("Nebula Violet", 0xA855F7, 0x6366F1),
        EMERALD("Emerald Mint", 0x10B981, 0x14B8A6),
        ROSE("Crimson Rose", 0xF43F5E, 0xFB7185),
        AMBER("Solar Amber", 0xF59E0B, 0xEA580C);

        public final String title;
        public final int primaryRgb;
        public final int secondaryRgb;

        ClientTheme(String title, int primaryRgb, int secondaryRgb) {
            this.title = title;
            this.primaryRgb = primaryRgb;
            this.secondaryRgb = secondaryRgb;
        }

        public float[] rgbFloats() {
            return new float[] {
                ((primaryRgb >> 16) & 0xFF) / 255f,
                ((primaryRgb >> 8) & 0xFF) / 255f,
                (primaryRgb & 0xFF) / 255f
            };
        }
    }

    public enum Section {
        COMBAT("Combat"),
        MOVEMENT("Movement"),
        VISUALS("Visuals"),
        SETTINGS("Settings");

        public final String label;
        Section(String label) { this.label = label; }
    }

    public enum HudWidgetId {
        STATUS("Status"),
        MODULES("Modules"),
        COMBAT_HUD("Combat Info"),
        SHADER_HUD("Shader & Visuals");

        public final String title;
        HudWidgetId(String title) { this.title = title; }
    }

    public enum ShaderPreset {
        BLOOM_TINT("Bloom & Accent", "bloom_tint.fsh", 0),
        NEON_GRID("Neon Scanlines", "neon_grid.fsh", 1),
        PRISM_VIGNETTE("Prism Vignette", "prism_vignette.fsh", 2);

        public final String title;
        public final String fileName;
        public final int modeId;

        ShaderPreset(String title, String fileName, int modeId) {
            this.title = title;
            this.fileName = fileName;
            this.modeId = modeId;
        }
    }

    // --- Настройки клиента ---
    public static ClientTheme clientTheme = ClientTheme.CYAN;
    public static boolean hudEnabled = true;
    public static boolean hudMoveMode = false;
    public static boolean snapToGrid = true;
    public static boolean cleanPrintText = true;
    public static boolean autoSaveCfg = true;
    public static String activeCfg = "default";

    // --- Combat ---
    public static boolean triggerBot = false;
    public static int triggerTargetMode = 0; // 0: Players, 1: Players+Mobs, 2: All
    public static double triggerRange = 3.4;
    public static boolean triggerCritsOnly = true;
    public static boolean triggerAutoShield = true;
    public static boolean shieldBreaker = true;
    public static boolean critHelper = true;
    public static boolean clickPearl = true;
    public static boolean pearlSwapBack = true;
    public static int pearlDelayTicks = 2;

    private static int pearlPhase = 0;
    private static int pearlRestoreSlot = -1;
    private static int pearlWaitTicks = 0;
    private static int triggerRestoreSlot = -1;
    private static int triggerRestoreTicks = 0;
    private static long lastAttackMs = 0L;
    private static boolean middleWasDown = false;
    private static LivingEntity currentTarget = null;

    // --- Movement ---
    public static boolean sprintAssist = true;
    public static boolean safeWalk = false;
    public static boolean autoStepJump = false;
    public static double moveBoost = 1.04;

    // --- Visuals & Shaders ---
    public static boolean shaderEnabled = true;
    public static ShaderPreset shaderPreset = ShaderPreset.BLOOM_TINT;
    public static float shaderIntensity = 0.65f;
    public static float shaderGlow = 1.6f;
    public static float shaderVignette = 0.30f;
    public static boolean targetRingVisual = true;
    public static boolean movementTrailVisual = true;

    private static final List<Vec3> trailPoints = new ArrayList<>();

    // --- GLSL Shader runtime ---
    private static int glProgram = 0;
    private static boolean glShaderCompiled = false;
    private static boolean glShaderFailed = false;
    private static String lastShaderError = "";
    private static String loadedShaderSourceHash = "";
    private static final long startTimeMs = System.currentTimeMillis();

    // --- HUD позиции ---
    private static final Map<HudWidgetId, int[]> widgetPos = new LinkedHashMap<>();
    private static KeyMapping menuKey;
    private static KeyMapping pearlKey;

    static {
        widgetPos.put(HudWidgetId.STATUS, new int[] {14, 14});
        widgetPos.put(HudWidgetId.MODULES, new int[] {14, 48});
        widgetPos.put(HudWidgetId.COMBAT_HUD, new int[] {14, 178});
        widgetPos.put(HudWidgetId.SHADER_HUD, new int[] {14, 246});
    }

    @Override
    public void onInitializeClient() {
        ensureFilesAndShaders();
        loadCfg(activeCfg);

        KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        menuKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.visualmod.menu", InputConstants.KEY_RSHIFT, cat)
        );
        pearlKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.visualmod.pearl", InputConstants.KEY_G, cat)
        );

        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
        HudElementRegistry.attachElementBefore(
            VanillaHudElements.CHAT,
            Identifier.fromNamespaceAndPath(MOD_ID, "hud_layer"),
            this::renderHudLayer
        );
    }

    // --- Помощники экрана, мыши и анимации ---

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

    private static boolean isMiddleDown(Minecraft mc) {
        return mouseFlag(mc, "isMiddlePressed");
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

    private static int extractKeyCode(KeyEvent event) {
        if (event == null) return -1;
        for (String name : new String[] {"keyCode", "key", "code"}) {
            try {
                Method m = event.getClass().getMethod(name);
                if (m.getParameterCount() == 0 && m.getReturnType() == int.class) {
                    return (Integer) m.invoke(event);
                }
            } catch (Throwable ignored) {
            }
            try {
                Field f = event.getClass().getField(name);
                if (f.getType() == int.class) {
                    return f.getInt(event);
                }
            } catch (Throwable ignored) {
            }
        }
        return -1;
    }

    private static char extractChar(CharacterEvent event) {
        if (event == null) return 0;
        for (String name : new String[] {"codepoint", "codePoint", "character", "ch"}) {
            try {
                Method m = event.getClass().getMethod(name);
                if (m.getParameterCount() == 0) {
                    Object val = m.invoke(event);
                    if (val instanceof Character c) return c;
                    if (val instanceof Integer i) return (char) i.intValue();
                }
            } catch (Throwable ignored) {
            }
            try {
                Field f = event.getClass().getField(name);
                Object val = f.get(event);
                if (val instanceof Character c) return c;
                if (val instanceof Integer i) return (char) i.intValue();
            } catch (Throwable ignored) {
            }
        }
        return 0;
    }

    // --- Файлы, папка клиента и CFG ---

    public static Path clientDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("visualmod");
    }

    public static Path cfgDir() {
        return clientDir().resolve("cfg");
    }

    public static Path shadersDir() {
        return clientDir().resolve("shaders");
    }

    public static void ensureFilesAndShaders() {
        try {
            Files.createDirectories(clientDir());
            Files.createDirectories(cfgDir());
            Files.createDirectories(shadersDir());

            writeIfMissing(shadersDir().resolve("bloom_tint.fsh"), defaultBloomShader());
            writeIfMissing(shadersDir().resolve("neon_grid.fsh"), defaultNeonShader());
            writeIfMissing(shadersDir().resolve("prism_vignette.fsh"), defaultPrismShader());
        } catch (IOException ignored) {
        }
    }

    private static void writeIfMissing(Path target, String content) throws IOException {
        if (!Files.exists(target)) {
            Files.writeString(target, content, StandardCharsets.UTF_8);
        }
    }

    public static void openDir(Path path) {
        try {
            Files.createDirectories(path);
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(path.toFile());
            }
        } catch (IOException e) {
            chat("Не удалось открыть папку: " + e.getMessage());
        }
    }

    public static List<String> listCfgNames() {
        List<String> list = new ArrayList<>();
        try {
            Files.createDirectories(cfgDir());
            try (var s = Files.list(cfgDir())) {
                s.filter(p -> p.getFileName().toString().endsWith(".cfg"))
                    .map(p -> {
                        String n = p.getFileName().toString();
                        return n.substring(0, n.length() - 4);
                    })
                    .sorted()
                    .forEach(list::add);
            }
        } catch (IOException ignored) {
        }
        if (!list.contains("default")) {
            list.add(0, "default");
        }
        return list;
    }

    public static void saveCfg(String name) {
        String clean = sanitizeCfgName(name);
        activeCfg = clean;
        ensureFilesAndShaders();

        Properties p = new Properties();
        p.setProperty("theme", clientTheme.name());
        p.setProperty("hudEnabled", String.valueOf(hudEnabled));
        p.setProperty("snapToGrid", String.valueOf(snapToGrid));
        p.setProperty("cleanPrintText", String.valueOf(cleanPrintText));

        p.setProperty("triggerBot", String.valueOf(triggerBot));
        p.setProperty("triggerTargetMode", String.valueOf(triggerTargetMode));
        p.setProperty("triggerRange", String.valueOf(triggerRange));
        p.setProperty("triggerCritsOnly", String.valueOf(triggerCritsOnly));
        p.setProperty("triggerAutoShield", String.valueOf(triggerAutoShield));
        p.setProperty("shieldBreaker", String.valueOf(shieldBreaker));
        p.setProperty("critHelper", String.valueOf(critHelper));
        p.setProperty("clickPearl", String.valueOf(clickPearl));
        p.setProperty("pearlSwapBack", String.valueOf(pearlSwapBack));
        p.setProperty("pearlDelayTicks", String.valueOf(pearlDelayTicks));

        p.setProperty("sprintAssist", String.valueOf(sprintAssist));
        p.setProperty("safeWalk", String.valueOf(safeWalk));
        p.setProperty("autoStepJump", String.valueOf(autoStepJump));
        p.setProperty("moveBoost", String.valueOf(moveBoost));

        p.setProperty("shaderEnabled", String.valueOf(shaderEnabled));
        p.setProperty("shaderPreset", shaderPreset.name());
        p.setProperty("shaderIntensity", String.valueOf(shaderIntensity));
        p.setProperty("shaderGlow", String.valueOf(shaderGlow));
        p.setProperty("shaderVignette", String.valueOf(shaderVignette));
        p.setProperty("targetRingVisual", String.valueOf(targetRingVisual));
        p.setProperty("movementTrailVisual", String.valueOf(movementTrailVisual));

        for (Map.Entry<HudWidgetId, int[]> e : widgetPos.entrySet()) {
            p.setProperty("hud." + e.getKey().name() + ".x", String.valueOf(e.getValue()[0]));
            p.setProperty("hud." + e.getKey().name() + ".y", String.valueOf(e.getValue()[1]));
        }

        Path file = cfgDir().resolve(clean + ".cfg");
        try (OutputStream out = Files.newOutputStream(file)) {
            p.store(out, "VisualMod CFG: " + clean);
        } catch (IOException e) {
            chat("Ошибка сохранения CFG: " + e.getMessage());
        }
    }

    public static void loadCfg(String name) {
        String clean = sanitizeCfgName(name);
        Path file = cfgDir().resolve(clean + ".cfg");
        if (!Files.exists(file)) {
            saveCfg(clean);
            return;
        }
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(in);
        } catch (IOException e) {
            chat("Ошибка загрузки CFG: " + e.getMessage());
            return;
        }

        activeCfg = clean;
        clientTheme = parseEnum(ClientTheme.class, p.getProperty("theme"), ClientTheme.CYAN);
        hudEnabled = parseBool(p.getProperty("hudEnabled"), true);
        snapToGrid = parseBool(p.getProperty("snapToGrid"), true);
        cleanPrintText = parseBool(p.getProperty("cleanPrintText"), true);

        triggerBot = parseBool(p.getProperty("triggerBot"), false);
        triggerTargetMode = (int) parseNum(p.getProperty("triggerTargetMode"), 0);
        triggerRange = parseNum(p.getProperty("triggerRange"), 3.4);
        triggerCritsOnly = parseBool(p.getProperty("triggerCritsOnly"), true);
        triggerAutoShield = parseBool(p.getProperty("triggerAutoShield"), true);
        shieldBreaker = parseBool(p.getProperty("shieldBreaker"), true);
        critHelper = parseBool(p.getProperty("critHelper"), true);
        clickPearl = parseBool(p.getProperty("clickPearl"), true);
        pearlSwapBack = parseBool(p.getProperty("pearlSwapBack"), true);
        pearlDelayTicks = Math.max(1, (int) parseNum(p.getProperty("pearlDelayTicks"), 2));

        sprintAssist = parseBool(p.getProperty("sprintAssist"), true);
        safeWalk = parseBool(p.getProperty("safeWalk"), false);
        autoStepJump = parseBool(p.getProperty("autoStepJump"), false);
        moveBoost = Math.max(1.0, Math.min(1.20, parseNum(p.getProperty("moveBoost"), 1.04)));

        shaderEnabled = parseBool(p.getProperty("shaderEnabled"), true);
        shaderPreset = parseEnum(ShaderPreset.class, p.getProperty("shaderPreset"), ShaderPreset.BLOOM_TINT);
        shaderIntensity = (float) parseNum(p.getProperty("shaderIntensity"), 0.65);
        shaderGlow = (float) parseNum(p.getProperty("shaderGlow"), 1.6);
        shaderVignette = (float) parseNum(p.getProperty("shaderVignette"), 0.30);
        targetRingVisual = parseBool(p.getProperty("targetRingVisual"), true);
        movementTrailVisual = parseBool(p.getProperty("movementTrailVisual"), true);

        for (HudWidgetId id : HudWidgetId.values()) {
            int[] def = widgetPos.getOrDefault(id, new int[] {14, 14});
            int x = (int) parseNum(p.getProperty("hud." + id.name() + ".x"), def[0]);
            int y = (int) parseNum(p.getProperty("hud." + id.name() + ".y"), def[1]);
            widgetPos.put(id, new int[] {x, y});
        }

        glShaderCompiled = false;
        glShaderFailed = false;
    }

    public static void deleteCfg(String name) {
        String clean = sanitizeCfgName(name);
        if ("default".equals(clean)) return;
        try {
            Files.deleteIfExists(cfgDir().resolve(clean + ".cfg"));
            if (clean.equals(activeCfg)) {
                loadCfg("default");
            }
        } catch (IOException ignored) {
        }
    }

    private static String sanitizeCfgName(String raw) {
        if (raw == null || raw.isBlank()) return "default";
        String s = raw.trim().replaceAll("[^a-zA-Z0-9_-]", "_");
        return s.isEmpty() ? "default" : s;
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> cls, String val, E def) {
        if (val == null) return def;
        try {
            return Enum.valueOf(cls, val.trim());
        } catch (IllegalArgumentException e) {
            return def;
        }
    }

    private static boolean parseBool(String val, boolean def) {
        return val == null ? def : Boolean.parseBoolean(val.trim());
    }

    private static double parseNum(String val, double def) {
        if (val == null) return def;
        try {
            return Double.parseDouble(val.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static void autoSave() {
        if (autoSaveCfg) {
            saveCfg(activeCfg);
        }
    }

    private static void chat(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("[VisualMod] " + msg));
        }
    }

    // --- Главный клиентский тик ---

    private void onClientTick(Minecraft mc) {
        while (menuKey.consumeClick()) {
            if (mc.player != null && getCurrentScreen(mc) == null) {
                openScreen(mc, new MainMenuScreen());
            }
        }

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            trailPoints.clear();
            currentTarget = null;
            return;
        }

        tickMovement(mc, player);
        tickCombat(mc, player);

        if (movementTrailVisual) {
            Vec3 pos = player.position();
            if (trailPoints.isEmpty() || trailPoints.get(trailPoints.size() - 1).distanceToSqr(pos) > 0.04) {
                trailPoints.add(pos);
                if (trailPoints.size() > 36) {
                    trailPoints.remove(0);
                }
            }
        } else if (!trailPoints.isEmpty()) {
            trailPoints.clear();
        }
    }

    // --- Движение (Movement) ---

    private void tickMovement(Minecraft mc, LocalPlayer player) {
        boolean forward = mc.options.keyUp.isDown();
        boolean back = mc.options.keyDown.isDown();
        boolean left = mc.options.keyLeft.isDown();
        boolean right = mc.options.keyRight.isDown();
        boolean moving = forward || back || left || right;

        if (sprintAssist && forward && !player.isCrouching() && !player.isUsingItem()) {
            player.setSprinting(true);
        }

        if (safeWalk && player.onGround() && !player.isCrouching() && !mc.options.keyJump.isDown() && moving) {
            Vec3 vel = player.getDeltaMovement();
            double nextX = player.getX() + vel.x * 1.4;
            double nextZ = player.getZ() + vel.z * 1.4;
            BlockPos belowNext = BlockPos.containing(nextX, player.getY() - 0.5, nextZ);
            BlockState stateBelow = mc.level.getBlockState(belowNext);
            if (stateBelow.isAir()) {
                player.setDeltaMovement(0.0, vel.y, 0.0);
            }
        }

        if (autoStepJump && player.onGround() && moving && !mc.options.keyJump.isDown() && player.horizontalCollision) {
            player.jumpFromGround();
        }

        if (moveBoost > 1.001 && moving && player.onGround() && !player.isCrouching()) {
            Vec3 vel = player.getDeltaMovement();
            double horizSq = vel.x * vel.x + vel.z * vel.z;
            if (horizSq > 0.0004) {
                player.setDeltaMovement(vel.x * moveBoost, vel.y, vel.z * moveBoost);
            }
        }
    }

    // --- Бой и утилиты (Combat) ---

    private void tickCombat(Minecraft mc, LocalPlayer player) {
        if (pearlPhase == 1) {
            pearlWaitTicks--;
            if (pearlWaitTicks <= 0) {
                if (pearlSwapBack && pearlRestoreSlot >= 0) {
                    setHotbarSlot(player, pearlRestoreSlot);
                }
                pearlRestoreSlot = -1;
                pearlPhase = 0;
            }
        }

        if (triggerRestoreTicks > 0) {
            triggerRestoreTicks--;
            if (triggerRestoreTicks == 0 && triggerRestoreSlot >= 0) {
                setHotbarSlot(player, triggerRestoreSlot);
                triggerRestoreSlot = -1;
            }
        }

        boolean pearlTriggered = false;
        while (pearlKey.consumeClick()) {
            pearlTriggered = true;
        }
        boolean midDown = isMiddleDown(mc);
        if (clickPearl && getCurrentScreen(mc) == null && midDown && !middleWasDown) {
            pearlTriggered = true;
        }
        middleWasDown = midDown;

        if (clickPearl && pearlTriggered && pearlPhase == 0) {
            throwEnderPearl(mc, player);
        }

        LivingEntity target = findTarget(mc, player, Math.max(triggerRange, 4.5));
        currentTarget = target;

        if (!triggerBot || mc.gameMode == null || getCurrentScreen(mc) != null || target == null) {
            return;
        }
        if (player.distanceTo(target) > triggerRange) {
            return;
        }

        if ((triggerAutoShield || shieldBreaker) && target.isBlocking()) {
            int axeSlot = findAxeSlot(player);
            int curSlot = getHotbarSlot(player);
            if (axeSlot >= 0 && curSlot >= 0 && axeSlot != curSlot && triggerRestoreSlot < 0) {
                triggerRestoreSlot = curSlot;
                triggerRestoreTicks = 2;
                setHotbarSlot(player, axeSlot);
                return;
            }
        }

        if (player.getAttackStrengthScale(1.0F) < 0.92F) {
            return;
        }
        if (System.currentTimeMillis() - lastAttackMs < 180L) {
            return;
        }

        if (triggerCritsOnly && !isCritReady(player)) {
            return;
        }

        if (player.isSprinting()) {
            mc.options.keySprint.setDown(false);
            player.setSprinting(false);
        }

        lastAttackMs = System.currentTimeMillis();
        mc.gameMode.attack(player, target);
        swingHand(player, InteractionHand.MAIN_HAND);
    }

    public static boolean isCritReady(LocalPlayer p) {
        return !p.onGround()
            && p.fallDistance > 0.0F
            && !p.onClimbable()
            && !p.isInWater()
            && !p.isInLava()
            && !p.hasEffect(MobEffects.BLINDNESS)
            && !p.isPassenger()
            && !p.getAbilities().flying;
    }

    private void throwEnderPearl(Minecraft mc, LocalPlayer player) {
        if (mc.gameMode == null) return;
        int pearlSlot = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (!st.isEmpty() && st.is(Items.ENDER_PEARL)) {
                pearlSlot = i;
                break;
            }
        }
        if (pearlSlot < 0) {
            chat("В хотбаре нет Ender Pearl");
            return;
        }
        int prev = getHotbarSlot(player);
        if (prev != pearlSlot) {
            setHotbarSlot(player, pearlSlot);
        }
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        if (pearlSwapBack && prev >= 0 && prev != pearlSlot) {
            pearlRestoreSlot = prev;
            pearlWaitTicks = Math.max(1, pearlDelayTicks);
            pearlPhase = 1;
        }
    }

    private LivingEntity findTarget(Minecraft mc, LocalPlayer player, double range) {
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle();
        Vec3 end = eye.add(look.scale(range));
        AABB box = player.getBoundingBox().expandTowards(look.scale(range)).inflate(0.5D);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(
            player,
            eye,
            end,
            box,
            e -> isValidTarget(player, e),
            range * range
        );
        if (hit != null && hit.getEntity() instanceof LivingEntity living) {
            return living;
        }
        return null;
    }

    private boolean isValidTarget(LocalPlayer self, Entity e) {
        if (!(e instanceof LivingEntity living)) return false;
        if (living == self || !living.isAlive() || living.isRemoved() || living.isSpectator()) return false;
        if (living instanceof Player pl && (pl.isCreative() || pl.isSpectator())) return false;
        return switch (triggerTargetMode) {
            case 0 -> living instanceof Player;
            case 1 -> living instanceof Player || !living.getType().getCategory().isFriendly();
            default -> true;
        };
    }

    private int findAxeSlot(LocalPlayer player) {
        for (int i = 0; i < 9; i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (!st.isEmpty() && st.is(ItemTags.AXES)) {
                return i;
            }
        }
        return -1;
    }

    private int getHotbarSlot(LocalPlayer p) {
        try {
            return (Integer) p.getInventory().getClass().getMethod("getSelectedSlot").invoke(p.getInventory());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private void setHotbarSlot(LocalPlayer p, int slot) {
        if (slot < 0 || slot > 8) return;
        try {
            p.getInventory().getClass().getMethod("setSelectedSlot", int.class).invoke(p.getInventory(), slot);
        } catch (Throwable ignored) {
        }
    }

    // --- Реальный GLSL шейдерный рендер (LWJGL OpenGL) ---

    private void ensureGlShaderCompiled() {
        if (glShaderCompiled || glShaderFailed) return;
        Path file = shadersDir().resolve(shaderPreset.fileName);
        String src;
        try {
            if (Files.exists(file)) {
                src = Files.readString(file, StandardCharsets.UTF_8);
            } else {
                src = defaultBloomShader();
            }
        } catch (IOException e) {
            glShaderFailed = true;
            lastShaderError = "Чтение файла: " + e.getMessage();
            return;
        }

        String hash = Integer.toHexString(src.hashCode()) + ":" + shaderPreset.fileName;
        if (glProgram != 0 && hash.equals(loadedShaderSourceHash)) {
            glShaderCompiled = true;
            return;
        }

        if (glProgram != 0) {
            GL20.glDeleteProgram(glProgram);
            glProgram = 0;
        }

        String vertSrc = """
            #version 150
            in vec2 aPos;
            out vec2 vUv;
            void main() {
                vUv = aPos * 0.5 + 0.5;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
            """;

        int vs = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
        GL20.glShaderSource(vs, vertSrc);
        GL20.glCompileShader(vs);
        if (GL20.glGetShaderi(vs, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            lastShaderError = "Vertex shader: " + GL20.glGetShaderInfoLog(vs);
            GL20.glDeleteShader(vs);
            glShaderFailed = true;
            return;
        }

        int fs = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        GL20.glShaderSource(fs, src);
        GL20.glCompileShader(fs);
        if (GL20.glGetShaderi(fs, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            lastShaderError = "Fragment shader: " + GL20.glGetShaderInfoLog(fs);
            GL20.glDeleteShader(vs);
            GL20.glDeleteShader(fs);
            glShaderFailed = true;
            return;
        }

        int prog = GL20.glCreateProgram();
        GL20.glAttachShader(prog, vs);
        GL20.glAttachShader(prog, fs);
        GL20.glBindAttribLocation(prog, 0, "aPos");
        GL20.glLinkProgram(prog);

        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);

        if (GL20.glGetProgrami(prog, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            lastShaderError = "Link error: " + GL20.glGetProgramInfoLog(prog);
            GL20.glDeleteProgram(prog);
            glShaderFailed = true;
            return;
        }

        glProgram = prog;
        loadedShaderSourceHash = hash;
        glShaderCompiled = true;
        lastShaderError = "";
    }

    private void applyGlShaderOverlay(Minecraft mc) {
        if (!shaderEnabled) return;
        ensureGlShaderCompiled();
        if (!glShaderCompiled || glProgram == 0) return;

        int fbWidth = mc.getWindow().getWidth();
        int fbHeight = mc.getWindow().getHeight();
        if (fbWidth <= 0 || fbHeight <= 0) return;

        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        boolean blendWas = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depthWas = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);

        try {
            GL20.glUseProgram(glProgram);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDisable(GL11.GL_DEPTH_TEST);

            float timeSec = (System.currentTimeMillis() - startTimeMs) / 1000.0f;
            float[] rgb = clientTheme.rgbFloats();

            int locRes = GL20.glGetUniformLocation(glProgram, "uResolution");
            if (locRes >= 0) GL20.glUniform2f(locRes, (float) fbWidth, (float) fbHeight);

            int locTime = GL20.glGetUniformLocation(glProgram, "uTime");
            if (locTime >= 0) GL20.glUniform1f(locTime, timeSec);

            int locAccent = GL20.glGetUniformLocation(glProgram, "uAccent");
            if (locAccent >= 0) GL20.glUniform3f(locAccent, rgb[0], rgb[1], rgb[2]);

            int locInt = GL20.glGetUniformLocation(glProgram, "uIntensity");
            if (locInt >= 0) GL20.glUniform1f(locInt, shaderIntensity);

            int locGlow = GL20.glGetUniformLocation(glProgram, "uGlow");
            if (locGlow >= 0) GL20.glUniform1f(locGlow, shaderGlow);

            int locVig = GL20.glGetUniformLocation(glProgram, "uVignette");
            if (locVig >= 0) GL20.glUniform1f(locVig, shaderVignette);

            int locMode = GL20.glGetUniformLocation(glProgram, "uMode");
            if (locMode >= 0) GL20.glUniform1i(locMode, shaderPreset.modeId);

            float[] quad = {
                -1f, -1f,
                 1f, -1f,
                 1f,  1f,
                -1f,  1f
            };
            GL20.glEnableVertexAttribArray(0);
            java.nio.FloatBuffer buf = org.lwjgl.BufferUtils.createFloatBuffer(quad.length);
            buf.put(quad).flip();
            GL20.glVertexAttribPointer(0, 2, GL11.GL_FLOAT, false, 0, buf);
            GL11.glDrawArrays(GL11.GL_TRIANGLE_FAN, 0, 4);
            GL20.glDisableVertexAttribArray(0);
        } catch (Throwable t) {
            glShaderFailed = true;
            lastShaderError = t.getMessage();
        } finally {
            GL20.glUseProgram(prevProgram);
            if (!blendWas) GL11.glDisable(GL11.GL_BLEND);
            if (depthWas) GL11.glEnable(GL11.GL_DEPTH_TEST);
        }
    }

    private static String defaultBloomShader() {
        return """
            #version 150
            uniform vec2 uResolution;
            uniform float uTime;
            uniform vec3 uAccent;
            uniform float uIntensity;
            uniform float uGlow;
            uniform float uVignette;
            uniform int uMode;

            in vec2 vUv;
            out vec4 fragColor;

            void main() {
                vec2 uv = vUv;
                vec2 centered = uv * 2.0 - 1.0;
                float r = length(centered * vec2(uResolution.x / max(uResolution.y, 1.0), 1.0));

                float wave = 0.5 + 0.5 * sin(uTime * 1.8 - r * uGlow * 2.5);
                float vig = smoothstep(0.45, 1.45, r) * uVignette;

                vec3 col = uAccent * (0.06 + 0.08 * wave) * uIntensity;
                float alpha = clamp(vig * 0.45 + (0.03 + 0.04 * wave) * uIntensity * 0.35, 0.0, 0.55);

                fragColor = vec4(clamp(col, 0.0, 1.0), alpha);
            }
            """;
    }

    private static String defaultNeonShader() {
        return """
            #version 150
            uniform vec2 uResolution;
            uniform float uTime;
            uniform vec3 uAccent;
            uniform float uIntensity;
            uniform float uGlow;
            uniform float uVignette;

            in vec2 vUv;
            out vec4 fragColor;

            void main() {
                float scan = 0.5 + 0.5 * sin(vUv.y * uResolution.y * 0.35 + uTime * 4.0);
                float sweep = smoothstep(0.18, 0.0, abs(fract(vUv.y * 0.5 - uTime * 0.12 * max(uGlow, 0.4)) - 0.5));
                vec2 c = vUv * 2.0 - 1.0;
                float vig = smoothstep(0.5, 1.5, length(c)) * uVignette;

                vec3 col = uAccent * (scan * 0.12 + sweep * 0.25);
                float alpha = clamp((scan * 0.04 + sweep * 0.08 + vig * 0.35) * uIntensity, 0.0, 0.45);
                fragColor = vec4(clamp(col, 0.0, 1.0), alpha);
            }
            """;
    }

    private static String defaultPrismShader() {
        return """
            #version 150
            uniform vec2 uResolution;
            uniform float uTime;
            uniform vec3 uAccent;
            uniform float uIntensity;
            uniform float uGlow;
            uniform float uVignette;

            in vec2 vUv;
            out vec4 fragColor;

            void main() {
                vec2 p = (vUv - 0.5) * vec2(uResolution.x / max(uResolution.y, 1.0), 1.0);
                float angle = atan(p.y, p.x);
                float ring = 0.5 + 0.5 * cos(length(p) * 12.0 * max(uGlow, 0.5) - uTime * 2.2 + angle * 2.0);
                float edge = smoothstep(0.35, 1.35, length(vUv * 2.0 - 1.0)) * uVignette;

                vec3 prism = mix(uAccent, vec3(1.0) - uAccent * 0.35, ring * 0.45);
                float alpha = clamp((ring * 0.05 + edge * 0.42) * uIntensity, 0.0, 0.5);
                fragColor = vec4(clamp(prism, 0.0, 1.0), alpha);
            }
            """;
    }

    // --- Новый HUD с «печатным» текстом и перемещением ---

    private void renderHudLayer(GuiGraphicsExtractor g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        applyGlShaderOverlay(mc);

        if (!hudEnabled) return;
        Font font = mc.font;
        int accent = 0xFF000000 | clientTheme.primaryRgb;
        int bg = 0xCC0E131C;
        int line = 0x2EFFFFFF;
        int fg = 0xFFF8FAFC;
        int muted = 0xFF94A3B8;
        boolean shadow = !cleanPrintText;

        int[] pStatus = widgetPos.get(HudWidgetId.STATUS);
        String timeStr = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        String statusText = String.format(Locale.ROOT, "%d fps  ·  %s  ·  cfg: %s", mc.getFps(), timeStr, activeCfg);
        int wStatus = Math.max(168, font.width(statusText) + 22);
        drawPrintCard(g, pStatus[0], pStatus[1], wStatus, 24, bg, line, accent);
        g.text(font, statusText, pStatus[0] + 10, pStatus[1] + 8, fg, shadow);

        int[] pMods = widgetPos.get(HudWidgetId.MODULES);
        List<String> mods = collectActiveModules();
        int hMods = 22 + Math.max(1, mods.size()) * 13;
        drawPrintCard(g, pMods[0], pMods[1], 164, hMods, bg, line, accent);
        g.text(font, "ACTIVE MODULES", pMods[0] + 10, pMods[1] + 7, accent, shadow);
        int yCursor = pMods[1] + 20;
        if (mods.isEmpty()) {
            g.text(font, "— none", pMods[0] + 10, yCursor, muted, shadow);
        } else {
            for (String m : mods) {
                g.text(font, "— " + m, pMods[0] + 10, yCursor, fg, shadow);
                yCursor += 13;
            }
        }

        int[] pCombat = widgetPos.get(HudWidgetId.COMBAT_HUD);
        drawPrintCard(g, pCombat[0], pCombat[1], 164, 46, bg, line, accent);
        g.text(font, "COMBAT", pCombat[0] + 10, pCombat[1] + 7, accent, shadow);
        String tLine = currentTarget != null
            ? String.format(Locale.ROOT, "%s (%.1f HP)", currentTarget.getName().getString(), currentTarget.getHealth())
            : "Target: none";
        g.text(font, tLine, pCombat[0] + 10, pCombat[1] + 20, fg, shadow);
        String critState = isCritReady(mc.player) ? "CRIT READY" : "NORMAL";
        g.text(font, String.format(Locale.ROOT, "Range %.1f · %s", triggerRange, critState),
            pCombat[0] + 10, pCombat[1] + 32, muted, shadow);

        int[] pShader = widgetPos.get(HudWidgetId.SHADER_HUD);
        drawPrintCard(g, pShader[0], pShader[1], 164, 46, bg, line, accent);
        g.text(font, "SHADER FX", pShader[0] + 10, pShader[1] + 7, accent, shadow);
        String shStatus = !shaderEnabled ? "OFF" : (glShaderFailed ? "FALLBACK" : shaderPreset.title);
        g.text(font, shStatus, pShader[0] + 10, pShader[1] + 20, glShaderFailed ? 0xFFF87171 : fg, shadow);
        g.text(font, String.format(Locale.ROOT, "I %.2f · G %.1f · V %.2f", shaderIntensity, shaderGlow, shaderVignette),
            pShader[0] + 10, pShader[1] + 32, muted, shadow);

        if (targetRingVisual && currentTarget != null) {
            int cx = mc.getWindow().getGuiScaledWidth() / 2;
            int cy = mc.getWindow().getGuiScaledHeight() / 2;
            g.fill(cx - 10, cy - 1, cx - 5, cy + 1, accent);
            g.fill(cx + 5, cy - 1, cx + 10, cy + 1, accent);
            g.fill(cx - 1, cy - 10, cx + 1, cy - 5, accent);
            g.fill(cx - 1, cy + 5, cx + 1, cy + 10, accent);
        }

        if (hudMoveMode) {
            for (Map.Entry<HudWidgetId, int[]> e : widgetPos.entrySet()) {
                int[] pos = e.getValue();
                g.fill(pos[0] - 1, pos[1] - 1, pos[0] + 165, pos[1] + 24, 0x26FFFFFF);
                g.text(font, "Move: " + e.getKey().title, pos[0], pos[1] - 10, accent, false);
            }
        }
    }

    private List<String> collectActiveModules() {
        List<String> out = new ArrayList<>();
        if (triggerBot) out.add("TriggerBot");
        if (shieldBreaker) out.add("Shield Breaker");
        if (critHelper) out.add("Crit Helper");
        if (clickPearl) out.add("Click Pearl");
        if (sprintAssist) out.add("Sprint Assist");
        if (safeWalk) out.add("Safe Walk");
        if (autoStepJump) out.add("Auto Step");
        if (moveBoost > 1.001) out.add(String.format(Locale.ROOT, "Speed %.2fx", moveBoost));
        if (shaderEnabled) out.add("Shader: " + shaderPreset.title);
        return out;
    }

    private static void drawPrintCard(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                      int bg, int line, int accent) {
        g.fill(x, y, x + w, y + h, bg);
        g.fill(x, y, x + 2, y + h, accent);
        g.fill(x, y, x + w, y + 1, line);
        g.fill(x, y + h - 1, x + w, y + h, line);
        g.fill(x + w - 1, y, x + w, y + h, line);
    }

    // --- Меню с боковой панелью: Combat / Movement / Visuals / Settings ---

    private static final class MainMenuScreen extends Screen {
        private Section section = Section.VISUALS;
        private HudWidgetId dragging = null;
        private int dragDx = 0;
        private int dragDy = 0;
        private String cfgNameBuffer = activeCfg;

        protected MainMenuScreen() {
            super(Component.literal("VisualMod Menu"));
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            Font font = minecraft.font;
            boolean sh = !cleanPrintText;
            int accent = 0xFF000000 | clientTheme.primaryRgb;

            int pw = Math.min(640, width - 32);
            int ph = Math.min(370, height - 32);
            int px = (width - pw) / 2;
            int py = (height - ph) / 2;
            int sideW = 144;

            g.fill(0, 0, width, height, 0x8A05080F);
            drawPrintCard(g, px, py, pw, ph, 0xF50C1018, 0x35FFFFFF, accent);

            g.fill(px, py, px + sideW, py + ph, 0xFA121722);
            g.fill(px + sideW, py, px + sideW + 1, py + ph, 0x26FFFFFF);

            g.text(font, "VISUALMOD", px + 14, py + 14, accent, sh);
            g.text(font, "CFG: " + activeCfg, px + 14, py + 26, 0xFF94A3B8, sh);

            int ny = py + 50;
            for (Section s : Section.values()) {
                boolean active = (s == section);
                if (active) {
                    g.fill(px + 8, ny, px + sideW - 8, ny + 26, 0x24FFFFFF);
                    g.fill(px + 8, ny, px + 10, ny + 26, accent);
                }
                g.text(font, s.label, px + 18, ny + 9, active ? 0xFFFFFFFF : 0xFFCBD5E1, sh);
                ny += 32;
            }

            int cx = px + sideW + 18;
            int cy = py + 16;
            int cw = pw - sideW - 34;

            g.text(font, section.label, cx, cy, 0xFFFFFFFF, sh);
            g.fill(cx, cy + 13, cx + cw, cy + 14, 0x22FFFFFF);

            int ry = cy + 22;
            switch (section) {
                case COMBAT -> {
                    drawBtn(g, font, cx, ry, 250, 20, "TriggerBot: " + onOff(triggerBot), triggerBot, accent, sh);
                    drawBtn(g, font, cx + 260, ry, 180, 20, "Targets: " + targetModeLabel(), false, accent, sh);

                    drawBtn(g, font, cx, ry + 26, 250, 20, String.format(Locale.ROOT, "Range: %.1f m", triggerRange), false, accent, sh);
                    drawBtn(g, font, cx + 260, ry + 26, 180, 20, "Crits Only: " + onOff(triggerCritsOnly), triggerCritsOnly, accent, sh);

                    drawBtn(g, font, cx, ry + 52, 250, 20, "Auto Shield: " + onOff(triggerAutoShield), triggerAutoShield, accent, sh);
                    drawBtn(g, font, cx + 260, ry + 52, 180, 20, "Shield Breaker: " + onOff(shieldBreaker), shieldBreaker, accent, sh);

                    drawBtn(g, font, cx, ry + 78, 250, 20, "Crit Indicator: " + onOff(critHelper), critHelper, accent, sh);
                    drawBtn(g, font, cx + 260, ry + 78, 180, 20, "Click Pearl: " + onOff(clickPearl), clickPearl, accent, sh);

                    drawBtn(g, font, cx, ry + 104, 250, 20, "Pearl Swap Back: " + onOff(pearlSwapBack), pearlSwapBack, accent, sh);
                    drawBtn(g, font, cx + 260, ry + 104, 180, 20, "Swap Delay: " + pearlDelayTicks + "t", false, accent, sh);
                }
                case MOVEMENT -> {
                    drawBtn(g, font, cx, ry, 250, 20, "Sprint Assist: " + onOff(sprintAssist), sprintAssist, accent, sh);
                    drawBtn(g, font, cx + 260, ry, 180, 20, "Safe Walk: " + onOff(safeWalk), safeWalk, accent, sh);

                    drawBtn(g, font, cx, ry + 26, 250, 20, "Auto Step/Jump: " + onOff(autoStepJump), autoStepJump, accent, sh);
                    drawBtn(g, font, cx + 260, ry + 26, 180, 20, String.format(Locale.ROOT, "Speed Factor: %.2fx", moveBoost), moveBoost > 1.001, accent, sh);
                }
                case VISUALS -> {
                    drawBtn(g, font, cx, ry, 220, 20, "GLSL Shaders: " + onOff(shaderEnabled), shaderEnabled, accent, sh);
                    drawBtn(g, font, cx + 230, ry, 210, 20, "Shader: " + shaderPreset.title, true, accent, sh);

                    drawBtn(g, font, cx, ry + 26, 220, 20, String.format(Locale.ROOT, "Intensity: %.2f", shaderIntensity), false, accent, sh);
                    drawBtn(g, font, cx + 230, ry + 26, 210, 20, String.format(Locale.ROOT, "Glow Radius: %.1f", shaderGlow), false, accent, sh);

                    drawBtn(g, font, cx, ry + 52, 220, 20, String.format(Locale.ROOT, "Vignette: %.2f", shaderVignette), false, accent, sh);
                    drawBtn(g, font, cx + 230, ry + 52, 210, 20, "Reload Shader GLSL", false, accent, sh);

                    drawBtn(g, font, cx, ry + 78, 220, 20, "Crosshair Ring: " + onOff(targetRingVisual), targetRingVisual, accent, sh);
                    drawBtn(g, font, cx + 230, ry + 78, 210, 20, "Move Trail: " + onOff(movementTrailVisual), movementTrailVisual, accent, sh);

                    drawBtn(g, font, cx, ry + 104, 220, 20, "Print Typography: " + onOff(cleanPrintText), cleanPrintText, accent, sh);

                    g.text(font, "Shader path: config/visualmod/shaders/" + shaderPreset.fileName, cx, ry + 134, 0xFF94A3B8, sh);
                    if (!lastShaderError.isEmpty()) {
                        g.text(font, "GLSL Err: " + lastShaderError, cx, ry + 148, 0xFFF87171, false);
                    }
                }
                case SETTINGS -> {
                    drawBtn(g, font, cx, ry, 220, 20, "Client Color: " + clientTheme.title, true, accent, sh);
                    drawBtn(g, font, cx + 230, ry, 210, 20, "HUD Visible: " + onOff(hudEnabled), hudEnabled, accent, sh);

                    drawBtn(g, font, cx, ry + 26, 220, 20, "Move HUD (Drag): " + onOff(hudMoveMode), hudMoveMode, accent, sh);
                    drawBtn(g, font, cx + 230, ry + 26, 210, 20, "Grid Snap: " + onOff(snapToGrid), snapToGrid, accent, sh);

                    drawBtn(g, font, cx, ry + 52, 220, 20, "Open Client Folder", false, accent, sh);
                    drawBtn(g, font, cx + 230, ry + 52, 210, 20, "Open CFG Folder", false, accent, sh);

                    drawBtn(g, font, cx, ry + 78, 140, 20, "Save [" + cfgNameBuffer + "]", false, accent, sh);
                    drawBtn(g, font, cx + 148, ry + 78, 140, 20, "Load [" + cfgNameBuffer + "]", false, accent, sh);
                    drawBtn(g, font, cx + 296, ry + 78, 144, 20, "AutoSave: " + onOff(autoSaveCfg), autoSaveCfg, accent, sh);

                    List<String> cfgs = listCfgNames();
                    int bx = cx;
                    int by = ry + 106;
                    for (String name : cfgs) {
                        boolean cur = name.equals(cfgNameBuffer);
                        int bw = Math.max(54, font.width(name) + 16);
                        drawBtn(g, font, bx, by, bw, 18, name, cur, accent, sh);
                        bx += bw + 6;
                        if (bx + 60 > cx + cw) {
                            bx = cx;
                            by += 22;
                        }
                    }
                }
            }

            if (hudMoveMode) {
                for (Map.Entry<HudWidgetId, int[]> e : widgetPos.entrySet()) {
                    int[] pos = e.getValue();
                    g.fill(pos[0] - 2, pos[1] - 2, pos[0] + 166, pos[1] + 24, 0x38FFFFFF);
                    g.text(font, "[Drag " + e.getKey().title + "]", pos[0], pos[1] - 10, accent, false);
                }
            }
        }

        private void drawBtn(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                             String label, boolean highlight, int accent, boolean shadow) {
            g.fill(x, y, x + w, y + h, highlight ? 0x2EFFFFFF : 0x1AFFFFFF);
            g.fill(x, y, x + w, y + 1, highlight ? accent : 0x28FFFFFF);
            g.fill(x, y + h - 1, x + w, y + h, 0x28FFFFFF);
            g.text(font, label, x + 8, y + (h - 8) / 2 + 1, highlight ? accent : 0xFFF1F5F9, shadow);
        }

        private String targetModeLabel() {
            return switch (triggerTargetMode) {
                case 0 -> "Players";
                case 1 -> "Players+Mobs";
                default -> "All";
            };
        }

        private String onOff(boolean b) {
            return b ? "ON" : "OFF";
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            double mx = event.x();
            double my = event.y();

            if (hudMoveMode) {
                for (Map.Entry<HudWidgetId, int[]> e : widgetPos.entrySet()) {
                    int[] pos = e.getValue();
                    if (in(mx, my, pos[0] - 2, pos[1] - 2, 168, 48)) {
                        dragging = e.getKey();
                        dragDx = (int) mx - pos[0];
                        dragDy = (int) my - pos[1];
                        return true;
                    }
                }
            }

            int pw = Math.min(640, width - 32);
            int ph = Math.min(370, height - 32);
            int px = (width - pw) / 2;
            int py = (height - ph) / 2;
            int sideW = 144;

            if (in(mx, my, px, py, sideW, ph)) {
                int ny = py + 50;
                for (Section s : Section.values()) {
                    if (in(mx, my, px + 8, ny, sideW - 16, 26)) {
                        section = s;
                        return true;
                    }
                    ny += 32;
                }
            }

            int cx = px + sideW + 18;
            int cw = pw - sideW - 34;
            int ry = py + 38;

            if (section == Section.COMBAT) {
                if (in(mx, my, cx, ry, 250, 20)) triggerBot = !triggerBot;
                else if (in(mx, my, cx + 260, ry, 180, 20)) triggerTargetMode = (triggerTargetMode + 1) % 3;
                else if (in(mx, my, cx, ry + 26, 250, 20)) triggerRange = triggerRange >= 5.0 ? 2.8 : triggerRange + 0.3;
                else if (in(mx, my, cx + 260, ry + 26, 180, 20)) triggerCritsOnly = !triggerCritsOnly;
                else if (in(mx, my, cx, ry + 52, 250, 20)) triggerAutoShield = !triggerAutoShield;
                else if (in(mx, my, cx + 260, ry + 52, 180, 20)) shieldBreaker = !shieldBreaker;
                else if (in(mx, my, cx, ry + 78, 250, 20)) critHelper = !critHelper;
                else if (in(mx, my, cx + 260, ry + 78, 180, 20)) clickPearl = !clickPearl;
                else if (in(mx, my, cx, ry + 104, 250, 20)) pearlSwapBack = !pearlSwapBack;
                else if (in(mx, my, cx + 260, ry + 104, 180, 20)) pearlDelayTicks = pearlDelayTicks >= 6 ? 1 : pearlDelayTicks + 1;
            } else if (section == Section.MOVEMENT) {
                if (in(mx, my, cx, ry, 250, 20)) sprintAssist = !sprintAssist;
                else if (in(mx, my, cx + 260, ry, 180, 20)) safeWalk = !safeWalk;
                else if (in(mx, my, cx, ry + 26, 250, 20)) autoStepJump = !autoStepJump;
                else if (in(mx, my, cx + 260, ry + 26, 180, 20)) moveBoost = moveBoost >= 1.16 ? 1.00 : moveBoost + 0.04;
            } else if (section == Section.VISUALS) {
                if (in(mx, my, cx, ry, 220, 20)) {
                    shaderEnabled = !shaderEnabled;
                } else if (in(mx, my, cx + 230, ry, 210, 20)) {
                    ShaderPreset[] vals = ShaderPreset.values();
                    shaderPreset = vals[(shaderPreset.ordinal() + 1) % vals.length];
                    glShaderCompiled = false;
                    glShaderFailed = false;
                } else if (in(mx, my, cx, ry + 26, 220, 20)) {
                    shaderIntensity = shaderIntensity >= 1.2f ? 0.25f : shaderIntensity + 0.2f;
                } else if (in(mx, my, cx + 230, ry + 26, 210, 20)) {
                    shaderGlow = shaderGlow >= 3.0f ? 0.6f : shaderGlow + 0.6f;
                } else if (in(mx, my, cx, ry + 52, 220, 20)) {
                    shaderVignette = shaderVignette >= 0.75f ? 0.0f : shaderVignette + 0.15f;
                } else if (in(mx, my, cx + 230, ry + 52, 210, 20)) {
                    glShaderCompiled = false;
                    glShaderFailed = false;
                    ensureFilesAndShaders();
                } else if (in(mx, my, cx, ry + 78, 220, 20)) {
                    targetRingVisual = !targetRingVisual;
                } else if (in(mx, my, cx + 230, ry + 78, 210, 20)) {
                    movementTrailVisual = !movementTrailVisual;
                } else if (in(mx, my, cx, ry + 104, 220, 20)) {
                    cleanPrintText = !cleanPrintText;
                }
            } else if (section == Section.SETTINGS) {
                if (in(mx, my, cx, ry, 220, 20)) {
                    ClientTheme[] vals = ClientTheme.values();
                    clientTheme = vals[(clientTheme.ordinal() + 1) % vals.length];
                } else if (in(mx, my, cx + 230, ry, 210, 20)) {
                    hudEnabled = !hudEnabled;
                } else if (in(mx, my, cx, ry + 26, 220, 20)) {
                    hudMoveMode = !hudMoveMode;
                } else if (in(mx, my, cx + 230, ry + 26, 210, 20)) {
                    snapToGrid = !snapToGrid;
                } else if (in(mx, my, cx, ry + 52, 220, 20)) {
                    openDir(clientDir());
                } else if (in(mx, my, cx + 230, ry + 52, 210, 20)) {
                    openDir(cfgDir());
                } else if (in(mx, my, cx, ry + 78, 140, 20)) {
                    saveCfg(cfgNameBuffer);
                } else if (in(mx, my, cx + 148, ry + 78, 140, 20)) {
                    loadCfg(cfgNameBuffer);
                } else if (in(mx, my, cx + 296, ry + 78, 144, 20)) {
                    autoSaveCfg = !autoSaveCfg;
                } else {
                    List<String> cfgs = listCfgNames();
                    int bx = cx;
                    int by = ry + 106;
                    for (String name : cfgs) {
                        int bw = Math.max(54, minecraft.font.width(name) + 16);
                        if (in(mx, my, bx, by, bw, 18)) {
                            cfgNameBuffer = name;
                            loadCfg(name);
                            return true;
                        }
                        bx += bw + 6;
                        if (bx + 60 > cx + cw) {
                            bx = cx;
                            by += 22;
                        }
                    }
                }
            }

            autoSave();
            return super.mouseClicked(event, doubleClick);
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
            if (dragging != null) {
                int nx = (int) event.x() - dragDx;
                int ny = (int) event.y() - dragDy;
                if (snapToGrid) {
                    nx = Math.round(nx / 4.0f) * 4;
                    ny = Math.round(ny / 4.0f) * 4;
                }
                nx = Math.max(4, Math.min(width - 168, nx));
                ny = Math.max(4, Math.min(height - 32, ny));
                widgetPos.put(dragging, new int[] {nx, ny});
                return true;
            }
            return super.mouseDragged(event, dx, dy);
        }

        @Override
        public boolean mouseReleased(MouseButtonEvent event) {
            if (dragging != null) {
                dragging = null;
                autoSave();
                return true;
            }
            return super.mouseReleased(event);
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            int code = extractKeyCode(event);
            if (code == KEY_ESCAPE || code == KEY_RSHIFT) {
                onClose();
                return true;
            }
            if (section == Section.SETTINGS && code == KEY_BACKSPACE && !cfgNameBuffer.isEmpty()) {
                cfgNameBuffer = cfgNameBuffer.substring(0, cfgNameBuffer.length() - 1);
                return true;
            }
            return super.keyPressed(event);
        }

        @Override
        public boolean charTyped(CharacterEvent event) {
            char codePoint = extractChar(event);
            if (codePoint != 0 && section == Section.SETTINGS && cfgNameBuffer.length() < 24) {
                if (Character.isLetterOrDigit(codePoint) || codePoint == '_' || codePoint == '-') {
                    cfgNameBuffer += codePoint;
                    return true;
                }
            }
            return super.charTyped(event);
        }

        private static boolean in(double mx, double my, int x, int y, int w, int h) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }
}
