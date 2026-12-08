package com.example.visualmod;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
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
    }

    // ------------------------------------------------------------------ HUD

    private static void extractHud(GuiGraphicsExtractor g, DeltaTracker tickCounter) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return;

        // Плавное появление и исчезновение
        hudAlpha += ((hud ? 1.0 : 0.0) - hudAlpha) * 0.18;
        if (hudAlpha < 0.03) return;

        drawTargetBox(g, mc, p, tickCounter);
        drawPills(g, mc, p);
        drawCompass(g, mc, p);
        drawModules(g, mc);
        drawArmor(g, mc, p);
        drawTarget(g, mc);
    }

    /** Квадрат вокруг цели при подходе ближе TARGET_BOX_RANGE в стиле Pulse Visuals. */
    private static void drawTargetBox(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, DeltaTracker tickCounter) {
        boolean showBox = nearbyTarget != null && nearbyTarget.isAlive()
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
            // Внешняя рамка квадрата (2px)
            g.fill(left - 1, top - 1, right + 1, top + 1, borderCol);
            g.fill(left - 1, bottom - 1, right + 1, bottom + 1, borderCol);
            g.fill(left - 1, top - 1, left + 1, bottom + 1, borderCol);
            g.fill(right - 1, top - 1, right + 1, bottom + 1, borderCol);
        } finally {
            extraAlpha = 1.0;
        }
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
        for (int i = 0
