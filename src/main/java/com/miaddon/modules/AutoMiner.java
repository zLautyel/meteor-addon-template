package com.miaddon.modules;

import com.miaddon.AutoMinerAddon;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.pathing.PathManagers;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.math.MathHelper;

/**
 * Módulo "auto-miner": recorre una ruta rectangular A -> B -> C -> D -> A volando,
 * con la cámara mirando hacia abajo y un autoclicker configurable (como el de Meteor).
 *
 * - NO activa el fly ni el sprint: eso lo hace el servidor / el módulo Sprint de Meteor.
 * - Solo mantiene la tecla W y gira el yaw hacia el siguiente punto.
 */
public class AutoMiner extends Module {

    /** Modo de cada botón del autoclicker. */
    public enum ModoClick {
        Desactivado, // no hace nada
        Mantener,    // botón presionado todo el tiempo
        Pulsar       // un click cada X ticks
    }

    /** Orden de la ruta: A, B, C, D y de vuelta a A. */
    private static final String[] NOMBRES = {"A", "B", "C", "D", "A"};

    // ------------------------------------------------------------------
    // Grupos de ajustes
    // ------------------------------------------------------------------
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRuta = settings.createGroup("Ruta");
    private final SettingGroup sgCamara = settings.createGroup("Cámara");
    private final SettingGroup sgClicks = settings.createGroup("Autoclicker");
    private final SettingGroup sgSeguridad = settings.createGroup("Seguridad");

    // --- General ---
    private final Setting<Boolean> caminar = sgGeneral.add(new BoolSetting.Builder()
        .name("caminar")
        .description("Mantiene presionada la tecla W (adelante).")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> usarRuta = sgGeneral.add(new BoolSetting.Builder()
        .name("usar-ruta")
        .description("Sigue la ruta A -> B -> C -> D -> A girando el yaw solo. Si está apagado, camina hacia donde mires.")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> repetir = sgGeneral.add(new BoolSetting.Builder()
        .name("repetir-circuito")
        .description("Al llegar de nuevo a A, repite el circuito. Si está apagado, se desactiva al terminar.")
        .defaultValue(true)
        .visible(usarRuta::get)
        .build());

    // --- Ruta (solo X y Z; la altura la controlas tú volando) ---
    private final Setting<Integer> aX = coord("a-x", "Coordenada X del punto A.", 0);
    private final Setting<Integer> aZ = coord("a-z", "Coordenada Z del punto A.", 0);
    private final Setting<Integer> bX = coord("b-x", "Coordenada X del punto B.", 20);
    private final Setting<Integer> bZ = coord("b-z", "Coordenada Z del punto B.", 0);
    private final Setting<Integer> cX = coord("c-x", "Coordenada X del punto C.", 20);
    private final Setting<Integer> cZ = coord("c-z", "Coordenada Z del punto C.", 20);
    private final Setting<Integer> dX = coord("d-x", "Coordenada X del punto D.", 0);
    private final Setting<Integer> dZ = coord("d-z", "Coordenada Z del punto D.", 20);

    private final Setting<Double> radioLlegada = sgRuta.add(new DoubleSetting.Builder()
        .name("radio-llegada")
        .description("A cuántos bloques de un punto se considera que llegaste. Súbelo si vuelas muy rápido.")
        .defaultValue(1.5)
        .min(0.3)
        .sliderRange(0.3, 5)
        .build());

    private final Setting<Boolean> frenarAlGirar = sgRuta.add(new BoolSetting.Builder()
        .name("frenar-al-girar")
        .description("Suelta la W mientras giras en las esquinas, para no pasarte del punto.")
        .defaultValue(true)
        .build());

    // --- Cámara (solo hacia abajo) ---
    private final Setting<Double> pitchAbajo = sgCamara.add(new DoubleSetting.Builder()
        .name("pitch-abajo")
        .description("Inclinación hacia abajo. 90 = mirando directo al suelo, 0 = horizonte.")
        .defaultValue(90)
        .range(0, 90)
        .sliderRange(0, 90)
        .build());

    private final Setting<Double> velocidadRotacion = sgCamara.add(new DoubleSetting.Builder()
        .name("velocidad-rotacion")
        .description("Grados máximos que gira la cámara por tick (rotación suave).")
        .defaultValue(10)
        .min(0.5)
        .sliderRange(0.5, 45)
        .build());

    // --- Autoclicker (igual que el de Meteor) ---
    private final Setting<ModoClick> modoIzq = sgClicks.add(new EnumSetting.Builder<ModoClick>()
        .name("click-izquierdo")
        .description("Modo del click izquierdo: Mantener (presionado) o Pulsar (un click cada X ticks).")
        .defaultValue(ModoClick.Mantener)
        .build());

    private final Setting<Integer> retardoIzq = sgClicks.add(new IntSetting.Builder()
        .name("retardo-izquierdo")
        .description("Ticks entre cada click izquierdo (20 ticks = 1 segundo).")
        .defaultValue(10)
        .min(0)
        .sliderMax(60)
        .visible(() -> modoIzq.get() == ModoClick.Pulsar)
        .build());

    private final Setting<ModoClick> modoDer = sgClicks.add(new EnumSetting.Builder<ModoClick>()
        .name("click-derecho")
        .description("Modo del click derecho: Mantener (presionado) o Pulsar (un click cada X ticks).")
        .defaultValue(ModoClick.Desactivado)
        .build());

    private final Setting<Integer> retardoDer = sgClicks.add(new IntSetting.Builder()
        .name("retardo-derecho")
        .description("Ticks entre cada click derecho (20 ticks = 1 segundo).")
        .defaultValue(10)
        .min(0)
        .sliderMax(60)
        .visible(() -> modoDer.get() == ModoClick.Pulsar)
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
        .description("Se pausa (suelta todo) mientras Baritone esté moviéndote, para no chocar con él.")
        .defaultValue(true)
        .build());

    // ------------------------------------------------------------------
    // Estado interno
    // ------------------------------------------------------------------
    private boolean pausadoPorBaritone = false;

    /** Índice del punto objetivo: 0 = ir a A, 1 = B, 2 = C, 3 = D, 4 = volver a A. */
    private int indice = 0;
    /** Punto desde el que sale el tramo actual (para detectar si nos pasamos). */
    private double prevX, prevZ;
    /** Yaw hacia el que hay que mirar para llegar al punto objetivo. */
    private float yawRuta = 0f;

    // Estado del autoclicker
    private int temporizadorIzq = 0, temporizadorDer = 0;
    private boolean sosteniendoIzq = false, sosteniendoDer = false;

    public AutoMiner() {
        super(AutoMinerAddon.CATEGORY, "auto-miner",
            "Recorre una ruta rectangular volando, mirando hacia abajo, con autoclicker.");
    }

    /** Crea un ajuste de coordenada entera en el grupo "Ruta". */
    private Setting<Integer> coord(String nombre, String descripcion, int valorPorDefecto) {
        return sgRuta.add(new IntSetting.Builder()
            .name(nombre)
            .description(descripcion)
            .defaultValue(valorPorDefecto)
            .range(-30000000, 30000000)
            .sliderRange(-500, 500)
            .build());
    }

    // ------------------------------------------------------------------
    // Ciclo de vida del módulo
    // ------------------------------------------------------------------
    @Override
    public void onActivate() {
        pausadoPorBaritone = false;
        indice = 0; // primero se va a A, luego B, C, D y A
        temporizadorIzq = 0;
        temporizadorDer = 0;
        if (mc.player != null) {
            prevX = mc.player.getX();
            prevZ = mc.player.getZ();
            yawRuta = mc.player.getYaw();
        }
    }

    @Override
    public void onDeactivate() {
        // Muy importante: soltar todo para que no quede nada trabado
        soltarTodo();
        pausadoPorBaritone = false;
    }

    /** Se muestra junto al nombre del módulo en el HUD: el punto al que va. */
    @Override
    public String getInfoString() {
        return usarRuta.get() ? "-> " + NOMBRES[Math.min(indice, NOMBRES.length - 1)] : null;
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

        // Compatibilidad con Baritone: si está pathfinding, soltamos todo y nos quedamos quietos
        if (pausarConBaritone.get() && PathManagers.get().isPathing()) {
            if (!pausadoPorBaritone) {
                soltarTodo(); // solo una vez al entrar en pausa
                pausadoPorBaritone = true;
            }
            return;
        }
        pausadoPorBaritone = false;

        // Con una pantalla abierta (inventario, chat...) no caminamos.
        // Los clicks en modo "Mantener" se siguen presionando (Minecraft los suelta al abrir la pantalla).
        if (mc.currentScreen != null) {
            mc.options.forwardKey.setPressed(false);
            gestionarClicks();
            return;
        }

        boolean avanzar = caminar.get();
        float vel = velocidadRotacion.get().floatValue();

        // 1) Ruta: calcular hacia dónde mirar y girar el yaw suavemente
        if (usarRuta.get()) {
            if (!actualizarRuta()) {
                info("Ruta completada.");
                toggle();
                return;
            }
            float yawActual = mc.player.getYaw();
            // wrapDegrees toma siempre el camino más corto (evita giros de 360°)
            float dif = MathHelper.wrapDegrees(yawRuta - yawActual);
            mc.player.setYaw(yawActual + MathHelper.clamp(dif, -vel, vel));

            // Si aún estamos girando mucho (esquina), soltar W para no pasarnos
            if (frenarAlGirar.get() && Math.abs(dif) > 25f) avanzar = false;
        }

        // 2) Cámara: siempre hacia abajo
        float difPitch = pitchAbajo.get().floatValue() - mc.player.getPitch();
        float nuevoPitch = mc.player.getPitch() + MathHelper.clamp(difPitch, -vel, vel);
        mc.player.setPitch(MathHelper.clamp(nuevoPitch, -90f, 90f));

        // 3) Caminar (W)
        mc.options.forwardKey.setPressed(avanzar);

        // 4) Autoclicker
        gestionarClicks();
    }

    // ------------------------------------------------------------------
    // Ruta
    // ------------------------------------------------------------------

    /** Coordenadas (x, z) del punto de la ruta con ese índice: A, B, C, D, A. */
    private double[] puntoObjetivo(int i) {
        return switch (i) {
            case 1 -> new double[]{bX.get() + 0.5, bZ.get() + 0.5};
            case 2 -> new double[]{cX.get() + 0.5, cZ.get() + 0.5};
            case 3 -> new double[]{dX.get() + 0.5, dZ.get() + 0.5};
            default -> new double[]{aX.get() + 0.5, aZ.get() + 0.5}; // 0 y 4 = A
        };
    }

    /**
     * Avanza al siguiente punto si ya llegamos (o nos pasamos) y calcula el yaw hacia el objetivo.
     * Devuelve false si la ruta terminó (y "repetir-circuito" está apagado).
     */
    private boolean actualizarRuta() {
        double px = mc.player.getX();
        double pz = mc.player.getZ();

        // Máximo 5 avances por tick por seguridad (por si hay puntos repetidos)
        for (int i = 0; i < NOMBRES.length; i++) {
            double[] obj = puntoObjetivo(indice);
            double dx = obj[0] - px;
            double dz = obj[1] - pz;
            double sx = obj[0] - prevX; // dirección del tramo
            double sz = obj[1] - prevZ;

            boolean llegado = Math.hypot(dx, dz) <= radioLlegada.get();
            // "Pasado": el objetivo quedó detrás nuestro respecto a la dirección del tramo
            boolean pasado = (sx * sx + sz * sz) > 1.0E-6 && (dx * sx + dz * sz) <= 0;

            if (!llegado && !pasado) {
                // Yaw de Minecraft: sur = 0, oeste = 90, norte = 180, este = -90
                yawRuta = (float) Math.toDegrees(Math.atan2(-dx, dz));
                return true;
            }

            // Punto alcanzado: el siguiente tramo sale desde este punto
            prevX = obj[0];
            prevZ = obj[1];
            indice++;
            if (indice >= NOMBRES.length) {
                if (repetir.get()) indice = 1; // vuelve a B (ya estamos en A)
                else return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Autoclicker
    // ------------------------------------------------------------------
    private void gestionarClicks() {
        // Click izquierdo
        switch (modoIzq.get()) {
            case Mantener -> {
                mc.options.attackKey.setPressed(true);
                sosteniendoIzq = true;
            }
            case Pulsar -> {
                liberarIzq();
                if (mc.currentScreen == null && ++temporizadorIzq > retardoIzq.get()) {
                    Utils.leftClick();
                    temporizadorIzq = 0;
                }
            }
            case Desactivado -> liberarIzq();
        }

        // Click derecho
        switch (modoDer.get()) {
            case Mantener -> {
                mc.options.useKey.setPressed(true);
                sosteniendoDer = true;
            }
            case Pulsar -> {
                liberarDer();
                if (mc.currentScreen == null && ++temporizadorDer > retardoDer.get()) {
                    Utils.rightClick();
                    temporizadorDer = 0;
                }
            }
            case Desactivado -> liberarDer();
        }
    }

    private void liberarIzq() {
        if (sosteniendoIzq) {
            mc.options.attackKey.setPressed(false);
            sosteniendoIzq = false;
        }
    }

    private void liberarDer() {
        if (sosteniendoDer) {
            mc.options.useKey.setPressed(false);
            sosteniendoDer = false;
        }
    }

    /** Suelta todas las teclas que controla este módulo. */
    private void soltarTodo() {
        if (mc.options == null) return;
        mc.options.forwardKey.setPressed(false);
        liberarIzq();
        liberarDer();
    }
}
