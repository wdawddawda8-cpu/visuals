package pl.visuals;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public class VisualsClient implements ClientModInitializer {
    private static final int CIRCLE_TICKS = 12;

    private final List<Circle> circles = new ArrayList<>();
    private boolean enabled = true;
    private boolean wasOnGround = true;
    private int ticks = 0;
    private LivingEntity target;
    private int targetTicks = 0;

    private static final class Circle {
        final Vec3 pos;
        int age = 0;
        Circle(Vec3 pos) { this.pos = pos; }
    }

    @Override
    public void onInitializeClient() {
        KeyMapping toggle = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "Visuals ON/OFF", GLFW.GLFW_KEY_RIGHT_SHIFT, KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (toggle.consumeClick()) enabled = !enabled;
            if (mc.level == null || mc.player == null) {
                circles.clear();
                target = null;
                return;
            }
            if (enabled && !mc.isPaused()) tick(mc);
        });

        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (enabled && level.isClientSide() && entity instanceof LivingEntity living) {
                setTarget(living);
                hitParticles(living);
            }
            return InteractionResult.PASS;
        });

        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath("visuals", "target_hud"),
                (graphics, delta) -> drawTargetHud(graphics));
    }

    private void tick(Minecraft mc) {
        ticks++;
        var player = mc.player;

        // Jump circle: start w momencie wybicia
        boolean onGround = player.onGround();
        if (wasOnGround && !onGround && player.getDeltaMovement().y > 0) {
            circles.add(new Circle(new Vec3(player.getX(), player.yo + 0.05, player.getZ())));
        }
        wasOnGround = onGround;

        circles.removeIf(c -> c.age >= CIRCLE_TICKS);
        for (Circle c : circles) {
            double radius = 0.3 + c.age * 0.12;
            for (int i = 0; i < 36; i++) {
                double a = Math.PI * 2 * i / 36;
                dust(mc, c.pos.x + Math.cos(a) * radius, c.pos.y, c.pos.z + Math.sin(a) * radius,
                        rainbow(i / 36f), 0.5f);
            }
            c.age++;
        }

        // Slad: tylko gdy sie ruszasz
        double dx = player.getX() - player.xo;
        double dz = player.getZ() - player.zo;
        if (dx * dx + dz * dz > 0.005) {
            for (int i = 0; i < 3; i++) {
                double t = i / 3.0;
                dust(mc, player.xo + dx * t, player.getY() + 0.15, player.zo + dz * t,
                        rainbow(ticks / 60f), 0.7f);
            }
        }

        // China hat: tylko w widoku z trzeciej osoby (F5), zeby nie zaslanial ekranu
        if (!mc.options.getCameraType().isFirstPerson() && !player.isInvisible() && ticks % 2 == 0) {
            double top = player.getY() + player.getBbHeight() + 0.35;
            for (int ring = 0; ring <= 4; ring++) {
                double radius = 0.14 * ring;
                double y = top - 0.07 * ring;
                int points = Math.max(1, ring * 8);
                for (int i = 0; i < points; i++) {
                    double a = Math.PI * 2 * i / points;
                    dust(mc, player.getX() + Math.cos(a) * radius, y, player.getZ() + Math.sin(a) * radius,
                            rainbow((float) i / points + ticks / 60f), 0.35f);
                }
            }
        }

        // Target HUD: cel pod celownikiem lub ostatnio uderzony
        if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity living
                && !living.isInvisible()) {
            setTarget(living);
        } else if (targetTicks > 0) {
            targetTicks--;
        }
        if (target != null && (targetTicks <= 0 || !target.isAlive() || target.isRemoved())) target = null;
    }

    private void setTarget(LivingEntity living) {
        target = living;
        targetTicks = 60; // 3 sekundy
    }

    private void hitParticles(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        var random = mc.level.random;
        for (int i = 0; i < 20; i++) {
            mc.level.addParticle(i % 2 == 0 ? ParticleTypes.CRIT : ParticleTypes.ENCHANTED_HIT,
                    e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(),
                    (random.nextDouble() - 0.5) * 0.8,
                    random.nextDouble() * 0.5,
                    (random.nextDouble() - 0.5) * 0.8);
        }
    }

    private void drawTargetHud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        LivingEntity t = target;
        if (!enabled || t == null || mc.options.hideGui) return;

        int w = 130, h = 38;
        int x = g.guiWidth() / 2 + 20;
        int y = g.guiHeight() / 2 + 20;
        float hp = Mth.clamp(t.getHealth() / t.getMaxHealth(), 0f, 1f);

        g.fill(x, y, x + w, y + h, 0xB0101018);
        g.fill(x, y, x + 2, y + h, 0xFF000000 | rainbow(ticks / 60f));
        g.drawString(mc.font, mc.font.plainSubstrByWidth(t.getName().getString(), w - 12),
                x + 7, y + 5, 0xFFFFFFFF, true);
        g.drawString(mc.font, String.format("HP %.1f  Pancerz %d", t.getHealth(), t.getArmorValue()),
                x + 7, y + 17, 0xFFBBBBBB, true);
        g.fill(x + 7, y + 30, x + w - 7, y + 33, 0xFF333333);
        g.fill(x + 7, y + 30, x + 7 + (int) ((w - 14) * hp), y + 33,
                0xFF000000 | Mth.hsvToRgb(hp / 3f, 0.9f, 1f));
    }

    private static int rainbow(float hue) {
        return Mth.hsvToRgb(hue - (float) Math.floor(hue), 0.7f, 1f);
    }

    private static void dust(Minecraft mc, double x, double y, double z, int color, float size) {
        mc.level.addParticle(new DustParticleOptions(color, size), x, y, z, 0, 0, 0);
    }
}
