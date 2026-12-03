package com.miaddon.modules;

import com.miaddon.AutoMinerAddon;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.pathing.PathManagers;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.util.math.MathHelper;

/**
 * Módulo "auto-miner": camina, sprinta, gira la cámara y mantiene el click izquierdo
 * simulando las acciones de un jugador.
 */
public class AutoMiner extends Module {

    /** Direcciones cardinales. "Manual" usa el yaw configurado a mano. */
    public enum Direccion {
        Manual(Float.NaN),
        Sur(0f),
        Oeste(90f),
        Norte(180f),
        Este(-90f);

        public final float yaw;

        Direccion(float yaw) {
            this.yaw = yaw;
        }
    }

    // ------------------------------------------------------------------
    // Grupos de ajustes
    // ------------------------------------------------------------------
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgCamara = settings.createGroup("Cámara");
    private final SettingGroup sgSeguridad = settings.createGroup("Seguridad");

    // --- General ---
    private final Setting<Boolean> caminar = sgGeneral.add(new BoolSetting.Builder()
        .name("caminar")
        .description("Mantiene presionada la tecla W (adelante).")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> sprint = sgGeneral.add(new BoolSetting.Builder()
        .name("sprint")
        .description("Corre continuamente (equivalente a doble W). Funciona también volando.")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> clickIzquierdo = sgGeneral.add(new BoolSetting.Builder()
        .name("click-izquierdo")
        .description("Mantiene presionado el click izquierdo para picar bloques.")
        .defaultValue(true)
        .build());

    // --- Cámara ---
    private final Setting<Boolean> controlarCamara = sgCamara.add(new BoolSetting.Builder()
        .name("controlar-camara")
        .description("Gira la cámara hacia el yaw/pitch objetivo.")
        .defaultValue(true)
        .build());

    private final Setting<Direccion> direccion = sgCamara.add(new EnumSetting.Builder<Direccion>()
        .name("direccion")
        .description("Dirección cardinal. En 'Manual' se usa el yaw objetivo.")
        .defaultValue(Direccion.Manual)
        .visible(controlarCamara::get)
        .build());

    private final Setting<Double> yawObjetivo = sgCamara.add(new DoubleSetting.Builder()
        .name("yaw-objetivo")
        .description("Yaw objetivo (izquierda/derecha).")
        .defaultValue(0)
        .range(-180, 180)
        .sliderRange(-180, 180)
        .visible(() -> controlarCamara.get() && direccion.get() == Direccion.Manual)
        .build());

    private final Setting<Double> pitchObjetivo = sgCamara.add(new DoubleSetting.Builder()
        .name("pitch-objetivo")
        .description("Pitch objetivo (arriba/abajo). 0 = horizonte, 90 = abajo.")
        .defaultValue(0)
        .range(-90, 90)
        .sliderRange(-90, 90)
        .visible(controlarCamara::get)
        .build());

    private final Setting<Double> velocidadRotacion = sgCamara.add(new DoubleSetting.Builder()
        .name("velocidad-rotacion")
        .description("Grados máximos que gira la cámara por tick (rotación suave).")
        .defaultValue(6)
        .min(0.5)
        .sliderRange(0.5, 45)
        .visible(controlarCamara::get)
        .build());

    // --- Seguridad ---
    private final Setting<Boolean> apagarAlDesconectar = sgSeguridad.add(new BoolSetting.Builder()
        .name("apagar-al-desconectar")
        .description("Se desactiva al salir del mundo o servidor.")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> apagarVidaBaja = sgSeguridad.add(new BoolSetting.Builder()
        .name("apagar-vida-baja")
        .description("Se desactiva si la vida baja del umbral.")
        .defaultValue(false)
        .build());

    private final Setting<Double> umbralVida = sgSeguridad.add(new DoubleSetting.Builder()
        .name("umbral-vida")
        .description("Vida (en puntos, 2 = 1 corazón) por debajo de la cual se apaga.")
        .defaultValue(8)
        .min(1)
        .sliderRange(1, 20)
        .visible(apagarVidaBaja::get)
        .build());

    private final Setting<Boolean> pausarConBaritone = sgSeguridad.add(new BoolSetting.Builder()
        .name("pausar-con-baritone")
        .description("Se pausa mientras Baritone esté moviéndote, para no chocar con él.")
        .defaultValue(true)
        .build());

    /** Evita soltar las teclas en cada tick mientras estamos pausados por Baritone. */
    private boolean pausadoPorBaritone = false;

    public AutoMiner() {
        super(AutoMinerAddon.CATEGORY, "auto-miner",
            "Mina automáticamente: camina, sprinta, controla la cámara y pica bloques.");
    }

    // ------------------------------------------------------------------
    // Ciclo de vida del módulo
    // ------------------------------------------------------------------
    @Override
    public void onActivate() {
        pausadoPorBaritone = false;
    }

    @Override
    public void onDeactivate() {
        // Muy importante: soltar todas las teclas para que no quede nada trabado
        soltarTeclas();
        pausadoPorBaritone = false;
    }

    // ------------------------------------------------------------------
    // Eventos
    // ------------------------------------------------------------------
    @EventHandler
    private void alSalirDelJuego(GameLeftEvent event) {
        if (apagarAlDesconectar.get() && isActive()) toggle();
    }

    @EventHandler
    private void alTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        // Apagado por vida baja
        if (apagarVidaBaja.get() && mc.player.getHealth() <= umbralVida.get()) {
            info("Vida baja, desactivando AutoMiner.");
            toggle();
            return;
        }

        // Compatibilidad con Baritone: si está pathfinding, nos hacemos a un lado
        if (pausarConBaritone.get() && PathManagers.get().isPathing()) {
            if (!pausadoPorBaritone) {
                soltarTeclas(); // solo una vez al entrar en pausa
                pausadoPorBaritone = true;
            }
            return;
        }
        pausadoPorBaritone = false;

        // Si hay una pantalla abierta (inventario, chat...), no mantener acciones
        if (mc.currentScreen != null) {
            soltarTeclas();
            return;
        }

        // 1) Cámara
        if (controlarCamara.get()) actualizarCamara();

        // 2) Caminar (W)
        mc.options.forwardKey.setPressed(caminar.get());

        // 3) Sprint (usa la tecla de sprint; funciona también con vuelo creativo)
        if (sprint.get() && caminar.get()) {
            if (!mc.options.sprintKey.isPressed()) mc.options.sprintKey.setPressed(true);
        } else if (mc.options.sprintKey.isPressed()) {
            mc.options.sprintKey.setPressed(false);
        }

        // 4) Click izquierdo (romper bloques)
        mc.options.attackKey.setPressed(clickIzquierdo.get());
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    /** Yaw objetivo según el modo: cardinal o manual. */
    private float yawFinal() {
        Direccion d = direccion.get();
        return d == Direccion.Manual ? yawObjetivo.get().floatValue() : d.yaw;
    }

    /** Gira suavemente la cámara hacia el yaw/pitch objetivo, limitando los grados por tick. */
    private void actualizarCamara() {
        float vel = velocidadRotacion.get().floatValue();

        // wrapDegrees toma siempre el camino más corto (evita giros de 360°)
        float difYaw = MathHelper.wrapDegrees(yawFinal() - mc.player.getYaw());
        float nuevoYaw = mc.player.getYaw() + MathHelper.clamp(difYaw, -vel, vel);

        float difPitch = pitchObjetivo.get().floatValue() - mc.player.getPitch();
        float nuevoPitch = mc.player.getPitch() + MathHelper.clamp(difPitch, -vel, vel);

        mc.player.setYaw(nuevoYaw);
        mc.player.setPitch(MathHelper.clamp(nuevoPitch, -90f, 90f));
    }

    /** Suelta todas las teclas que controla este módulo. */
    private void soltarTeclas() {
        if (mc.options == null) return;
        soltar(mc.options.forwardKey);
        soltar(mc.options.sprintKey);
        soltar(mc.options.attackKey);
    }

    private void soltar(KeyBinding tecla) {
        if (tecla.isPressed()) tecla.setPressed(false);
    }
}
