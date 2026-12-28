package com.repetidor;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

public class Repetidor implements ClientModInitializer {
    private record Paso(boolean[] teclas, float yaw, float pitch, int slot) {}

    private static final int MAX_PASOS = 30 * 20; // 30 segundos a 20 ticks

    private final List<Paso> pasos = new ArrayList<>();
    private boolean grabando, repitiendo;
    private int indice;
    private Vec3 inicio;
    private boolean volviendo;
    private int ticksVuelta;
    private boolean[] antes = new boolean[9];
    private KeyMapping teclaGrabar, teclaRepetir;

    @Override
    public void onInitializeClient() {
        teclaGrabar = crear("Repetidor: grabar", GLFW.GLFW_KEY_R);
        teclaRepetir = crear("Repetidor: repetir", GLFW.GLFW_KEY_P);
        ClientTickEvents.START_CLIENT_TICK.register(this::tick);
    }

    private KeyMapping crear(String nombre, int tecla) {
        return KeyBindingHelper.registerKeyBinding(
            new KeyMapping(nombre, InputConstants.Type.KEYSYM, tecla, KeyMapping.Category.MISC));
    }

    private KeyMapping[] controles(Minecraft mc) {
        var o = mc.options;
        return new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight,
            o.keyJump, o.keyShift, o.keySprint, o.keyAttack, o.keyUse};
    }

    private void tick(Minecraft mc) {
        if (mc.player == null) {
            grabando = repitiendo = false;
            return;
        }
        // Cualquier pantalla (inventario, chat, pausa, cofre) detiene todo
        if (mc.screen != null) {
            if (grabando || repitiendo) detener(mc, "Detenido");
            return;
        }
        while (teclaGrabar.consumeClick()) {
            if (grabando) {
                detener(mc, "Grabación guardada");
            } else {
                detener(mc, "Grabando...");
                pasos.clear();
                grabando = true;
                inicio = mc.player.position();
            }
        }
        while (teclaRepetir.consumeClick()) {
            if (repitiendo) {
                detener(mc, "Detenido");
            } else if (!pasos.isEmpty()) {
                detener(mc, "Repitiendo...");
                repitiendo = true;
                volviendo = true; // primero va al punto donde empezó la grabación
                ticksVuelta = 0;
                indice = 0;
                antes = new boolean[9];
            }
        }
        if (grabando) grabar(mc);
        else if (repitiendo) repetir(mc);
    }

    private void grabar(Minecraft mc) {
        KeyMapping[] c = controles(mc);
        boolean[] estado = new boolean[c.length];
        for (int i = 0; i < c.length; i++) estado[i] = c[i].isDown();
        pasos.add(new Paso(estado, mc.player.getYRot(), mc.player.getXRot(),
            mc.player.getInventory().getSelectedSlot()));
        if (pasos.size() >= MAX_PASOS) {
            detener(mc, "Límite de 30 s: grabación guardada");
        }
    }

    private void volver(Minecraft mc) {
        double dx = inicio.x - mc.player.getX();
        double dz = inicio.z - mc.player.getZ();
        double distancia = Math.sqrt(dx * dx + dz * dz);
        for (KeyMapping k : controles(mc)) k.setDown(false);
        if (distancia < 0.3) {
            volviendo = false;
            antes = new boolean[9];
            return;
        }
        if (++ticksVuelta > 200) { // 10 segundos sin llegar
            detener(mc, "No pude volver al inicio");
            return;
        }
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        mc.options.keyUp.setDown(true);
        mc.options.keyShift.setDown(distancia < 1.0); // frena al llegar
        mc.options.keyJump.setDown(mc.player.horizontalCollision);
    }

    private void repetir(Minecraft mc) {
        if (volviendo) {
            volver(mc);
            return;
        }
        Paso p = pasos.get(indice);
        KeyMapping[] c = controles(mc);
        for (int i = 0; i < c.length; i++) {
            // Registrar el clic en el momento en que se pulsa
            if (p.teclas()[i] && !antes[i]) {
                KeyMapping.click(KeyBindingHelper.getBoundKeyOf(c[i]));
            }
            c[i].setDown(p.teclas()[i]);
        }
        antes = p.teclas();
        mc.player.setYRot(p.yaw());
        mc.player.setXRot(p.pitch());
        mc.player.getInventory().setSelectedSlot(p.slot());
        indice = (indice + 1) % pasos.size();
        if (indice == 0) {
            volviendo = true;
            ticksVuelta = 0;
        }
    }

    private void detener(Minecraft mc, String mensaje) {
        if (repitiendo) {
            for (KeyMapping k : controles(mc)) k.setDown(false);
        }
        grabando = repitiendo = false;
        mc.player.displayClientMessage(Component.literal("[Repetidor] " + mensaje), true);
    }
}
