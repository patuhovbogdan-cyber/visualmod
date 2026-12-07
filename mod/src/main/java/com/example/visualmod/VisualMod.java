package com.example.visualmod;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import org.lwjgl.glfw.GLFW;

/**
 * Визуальный мод: фулбрайт (B), зум (C, удерживать), HUD с FPS/координатами (V).
 * Никаких преимуществ в бою или поиске ресурсов он не даёт.
 */
public class VisualMod implements ClientModInitializer {
    private static final int ZOOM_FOV = 30;

    private static boolean fullbright = false;
    private static boolean hud = true;
    private static boolean zooming = false;
    private static int savedFov = 70;

    private static KeyMapping fullbrightKey;
    private static KeyMapping zoomKey;
    private static KeyMapping hudKey;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("visualmod", "main"));

        fullbrightKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.visualmod.fullbright", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, category));
        zoomKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.visualmod.zoom", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, category));
        hudKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.visualmod.hud", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, category));

        ClientTickEvents.END_CLIENT_TICK.register(VisualMod::tick);

        HudElementRegistry.attachElementBefore(
            VanillaHudElements.CHAT,
            Identifier.fromNamespaceAndPath("visualmod", "info"),
            VisualMod::renderHud);
    }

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
            player.displayClientMessage(Component.literal("HUD: " + (hud ? "ON" : "OFF")), true);
        }

        while (fullbrightKey.consumeClick()) {
            fullbright = !fullbright;
            if (!fullbright) {
                player.removeEffect(MobEffects.NIGHT_VISION);
            }
            player.displayClientMessage(Component.literal("Fullbright: " + (fullbright ? "ON" : "OFF")), true);
        }

        if (fullbright) {
            player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 400, 0, false, false, false));
        }
    }

    private static void renderHud(GuiGraphics graphics, DeltaTracker tickCounter) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (!hud || p == null || mc.options.hideGui) return;

        int x = 4;
        int y = 4;
        int line = 10;
        int white = 0xFFFFFFFF;

        graphics.drawString(mc.font, mc.getFps() + " FPS", x, y, white, true);
        graphics.drawString(mc.font,
            String.format("XYZ: %.1f / %.1f / %.1f", p.getX(), p.getY(), p.getZ()),
            x, y + line, white, true);
        graphics.drawString(mc.font, "Facing: " + p.getDirection().getName(), x, y + line * 2, white, true);
        if (fullbright) {
            graphics.drawString(mc.font, "Fullbright", x, y + line * 3, 0xFFFFFF55, true);
        }
    }
}
