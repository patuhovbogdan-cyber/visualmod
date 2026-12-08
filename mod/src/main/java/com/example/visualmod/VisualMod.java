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
import org.lwjgl.glfw.GLFW;

import java.io.InputStream;
import java.io.OutputStream;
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
 * Визуальный мод: фулбрайт (B), зум (C, удерживать), HUD (V), смена основной руки (H).
 * Никаких преимуществ в бою или поиске ресурсов он не даёт.
 */
public class VisualMod implements ClientModInitializer {
    private static final int ZOOM_FOV = 30;
    private static final double TARGET_BOX_RANGE = 6.0;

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
    private static double extraAlpha = 1.0;

    // Информация о существе под прицелом
    private static LivingEntity targetEntity = null;
    private static LivingEntity shownFor = null;
    private static long targetSeenAt = 0;
    private static double targetAlpha = 0.0;
    private static double shownHealth = 0.0;

    // Квадрат цели при подходе
    private static LivingEntity nearbyTarget = null;
    private static double boxAlpha = 0.0;

    // Прямое перетаскивание деталей HUD мышью
    private static final Map<String, int[]> offsets = new LinkedHashMap<>();
    private static final Map<String, int[]> bounds = new HashMap<>();
    private static String draggingId = null;
    private static int dragStartMouseX = 0;
    private static int dragStartMouseY = 0;
    private static int dragStartOffX = 0;
    private static int dragStartOffY = 0;
    private static boolean prevLeftDown = false;
    private static boolean prevRightDown = false;

    private static KeyMapping fullbrightKey;
    private static KeyMapping zoomKey;
    private static KeyMapping hudKey;
    private static KeyMapping handsKey;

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

        // Поиск ближайшей живой цели при подходе ближе TARGET_BOX_RANGE
        LivingEntity closest = null;
        double closestDist = TARGET_BOX_RANGE;
        if (mc.level != null) {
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

        // Существо, на которое сейчас наведён прицел (в обычной дальности игры)
        Entity picked = mc.crosshairPickEntity;
        if (picked instanceof LivingEntity living && living != player && living.isAlive()) {
            targetEntity = living;
            targetSeenAt = System.currentTimeMillis();
        }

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

        updateHudDragging(mc);
    }

    private static void updateHudDragging(Minecraft mc) {
        if (!hud || mc.player == null) {
            draggingId = null;
            prevLeftDown = false;
            prevRightDown = false;
            return;
        }

        long handle = mc.getWindow().handle();
        boolean leftDown = GLFW.glfwGetMouseButton(handle, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        boolean rightDown = GLFW.glfwGetMouseButton(handle, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;

        double scale = mc.getWindow().getGuiScale();
        int mx = (int) (mc.mouseHandler.xpos() / scale);
        int my = (int) (mc.mouseHandler.ypos() / scale);

        if (leftDown && !prevLeftDown) {
            String hit = hitTest(mx, my);
            if (hit != null) {
                draggingId = hit;
                dragStartMouseX = mx;
                dragStartMouseY = my;
                int[] cur = off(hit);
                dragStartOffX = cur[0];
                dragStartOffY = cur[1];
            }
        } else if (leftDown && draggingId != null) {
            int[] cur = off(draggingId);
            cur[0] = dragStartOffX + (mx - dragStartMouseX);
            cur[1] = dragStartOffY + (my - dragStartMouseY);
        } else if (!leftDown && prevLeftDown && draggingId != null) {
            draggingId = null;
            saveOffsets();
        }

        if (rightDown && !prevRightDown) {
            String hit = hitTest(mx, my);
            if (hit != null) {
                offsets.put(hit, new int[] {0, 0});
                saveOffsets();
            }
        }

        prevLeftDown = leftDown;
        prevRightDown = rightDown;
    }

    // ------------------------------------------------------------------ HUD

    private static void extractHud(GuiGraphicsExtractor g, DeltaTracker tickCounter) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return;

        // Плавное появление и исчезновение
        hudAlpha += ((hud ? 1.0 : 0.0) - hudAlpha) * 0.18;
        if (hudAlpha < 0.03) return;

        bounds.clear();
        drawTargetBox(g, mc, p, tickCounter);
        drawPills(g, mc, p);
        drawCompass(g, mc, p);
        drawModules(g, mc);
        drawArmor(g, mc, p);
        drawTarget(g, mc);
        drawDragHighlight(g, mc);
    }

    private static int[] off(String id) {
        return offsets.computeIfAbsent(id, k -> new int[] {0, 0});
    }

    private static void recordBounds(String id, int x, int y, int w, int h) {
        bounds.put(id, new int[] {x, y, w, h});
    }

    private static void drawDragHighlight(GuiGraphicsExtractor g, Minecraft mc) {
        if (draggingId == null) return;
        int[] b = bounds.get(draggingId);
        if (b == null) return;
        int x = b[0], y = b[1], w = b[2], h = b[3];
        int col = pulse(0);
        g.fill(x - 1, y - 1, x + w + 1, y, col);
        g.fill(
