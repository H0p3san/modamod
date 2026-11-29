package com.modamod.client;

import com.modamod.maniqui.ManiquiBlockEntity;
import com.modamod.maniqui.ManiquiRenderer;
import com.modamod.maniqui.ManiquiScreenHandler;
import com.modamod.maniqui.ElegirEmoteManiquiPayload;
import com.modamod.maniqui.TonoManiquiPayload;
import com.modamod.render.SkinTextureAccess;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Maniquí (2026-09-30): la grilla de 16 slots en el mismo lugar que el
 * Guardarropas (reusa su fondo), más Girar/Detener e "Intercambiar conmigo"
 * (la ropa del maniquí pasa a Trinkets y la tuya al maniquí). El preview de
 * la izquierda te muestra con la ropa del maniquí puesta — la figura real
 * ya se ve en el mundo.
 */
public class ManiquiScreen extends HandledScreen<ManiquiScreenHandler> {

    private static final Identifier TEXTURE = Identifier.of("modamod", "textures/gui/container/maniqui.png");
    private static final int ANCHO = ManiquiScreenHandler.ANCHO;
    private static final int ALTO = ManiquiScreenHandler.ALTO;

    private static final int PREVIEW_X1_LOCAL = 8, PREVIEW_Y1_LOCAL = 18, PREVIEW_X2_LOCAL = 160, PREVIEW_Y2_LOCAL = 296;
    /** Columna derecha: sliders de la pose, skin, emote y botones. */
    private static final int X_DER = 398, ANCHO_DER = 154;
    private static final int X_EMOTES = 173, Y_EMOTES = 150, ANCHO_EMOTES = 214, ALTO_EMOTES = 153;
    private static final int FILAS_EMOTES = 7, TAMANO_PIXEL_ROSTRO = 16;
    private float anguloVista = 0f;
    private PanelDeRopa panel;
    private ButtonWidget btnVista;
    private ButtonWidget btnGirar;

    public ManiquiScreen(ManiquiScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.backgroundWidth = ANCHO;
        this.backgroundHeight = ALTO;
        this.titleX = 172;
        this.titleY = 6;
        this.playerInventoryTitleX = 172;
        this.playerInventoryTitleY = 311;
    }

    @Override
    protected void init() {
        // Estilo del mod con el metal del mueble (2026-09-30, "armame la gui...
        // con el estilo del mod y los colores de sus acentos metalicos").
        EstiloPergamino.usarTema(EstiloPergamino.Tema.AZUL);
        super.init();
        panel = new PanelDeRopa(handler, handler.be::fila, ManiquiScreenHandler.X_GRILLA, ManiquiScreenHandler.Y_GRILLA, false,
                this.x, this.y, this::addDrawableChild, this::clickBoton);

        btnVista = new EstiloPergamino.BotonPergamino(this.x + PREVIEW_X1_LOCAL, this.y + 300, PREVIEW_X2_LOCAL - PREVIEW_X1_LOCAL, 16, Text.literal(""), b -> anguloVista = Math.floorMod(Math.round(anguloVista) + 90, 360));
        this.addDrawableChild(btnVista);

        // Columna derecha (2026-10-19): sliders de la pose, skin, emote y los botones, en pares.
        int dx = this.x + X_DER, mitad = (ANCHO_DER - 4) / 2;
        for (int i = 0; i < sliders.length; i++) {
            sliders[i] = new SliderPose(dx, this.y + 18 + i * 13, ANCHO_DER, 12, i);
            this.addDrawableChild(sliders[i]);
        }
        campoSkin = new net.minecraft.client.gui.widget.TextFieldWidget(this.textRenderer, dx, this.y + 152, ANCHO_DER - 32, 14,
                Text.translatable("modamod.maniqui.skin.campo"));
        campoSkin.setMaxLength(16);
        campoSkin.setPlaceholder(Text.translatable("modamod.maniqui.skin.campo"));
        this.addDrawableChild(campoSkin);
        btnSkin = new EstiloPergamino.BotonPergamino(dx + ANCHO_DER - 30, this.y + 152, 30, 14, Text.translatable("modamod.maniqui.skin.ir"), b -> {
            String nombre = campoSkin.getText().trim();
            if (!nombre.isEmpty()) {
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                        new com.modamod.maniqui.ElegirSkinManiquiPayload(handler.be.getPos(), nombre));
            }
        });
        this.addDrawableChild(btnSkin);
        if (EmotecraftCompat.disponible()) {
            btnEmote = new EstiloPergamino.BotonPergamino(dx, this.y + 168, mitad, 14,
                    Text.translatable("modamod.maniqui.emote.buscar"), b -> mostrarEmotes(!buscandoEmote));
            this.addDrawableChild(btnEmote);
            iniciarBuscador();
        }
        btnDetenerEmote = new EstiloPergamino.BotonPergamino(dx + mitad + 4, this.y + 168, mitad, 14,
                Text.translatable("modamod.maniqui.emote.pose"), b -> elegirEmote(null));
        this.addDrawableChild(btnDetenerEmote);
        int by = this.y + 190;
        btnGirar = par(dx, by, mitad, ManiquiBlockEntity.BTN_GIRAR);
        btnIntercambiar = new EstiloPergamino.BotonPergamino(dx + mitad + 4, by, mitad, 16, Text.translatable("modamod.maniqui.intercambiar"), b -> clickBoton(ManiquiBlockEntity.BTN_INTERCAMBIAR));
        this.addDrawableChild(btnIntercambiar);
        btnPose = par(dx, by + 18, ANCHO_DER, ManiquiBlockEntity.BTN_POSE);
        btnFigura = par(dx, by + 36, ANCHO_DER, ManiquiBlockEntity.BTN_FIGURA);
        btnBusto = par(dx, by + 54, mitad, ManiquiBlockEntity.BTN_BUSTO);
        btnCandado = par(dx + mitad + 4, by + 54, mitad, ManiquiBlockEntity.BTN_CANDADO);
        // Ropa (2026-10-19): abrir la chaqueta, subir la capucha y el twirl en loop.
        btnFrente = par(dx, by + 72, mitad, ManiquiBlockEntity.BTN_FRENTE);
        btnCapucha = par(dx + mitad + 4, by + 72, mitad, ManiquiBlockEntity.BTN_CAPUCHA);
        btnTwirl = par(dx, by + 90, ANCHO_DER, ManiquiBlockEntity.BTN_TWIRL);
        btnTono = new EstiloPergamino.BotonPergamino(dx, by + 108, mitad, 16, Text.empty(),
                b -> eligiendoTono = !eligiendoTono);
        addDrawableChild(btnTono);
        btnTonoAuto = new EstiloPergamino.BotonPergamino(dx + mitad + 4, by + 108, mitad, 16,
                Text.translatable("modamod.maniqui.tono.auto"), b -> enviarTono(-1));
        addDrawableChild(btnTonoAuto);
        if (buscandoEmote) actualizarEmotes();
    }

    private ButtonWidget par(int bx, int by, int ancho, int id) {
        ButtonWidget b = new EstiloPergamino.BotonPergamino(bx, by, ancho, 16, Text.literal(""), t -> clickBoton(id));
        this.addDrawableChild(b);
        return b;
    }

    private ButtonWidget btnEmote, btnDetenerEmote, btnTono, btnTonoAuto;
    private ButtonWidget btnFrente, btnCapucha, btnTwirl;
    private record Emote(UUID id, String nombre) {}
    private final ButtonWidget[] filasEmote = new ButtonWidget[FILAS_EMOTES];
    private final ButtonWidget[] paginasEmote = new ButtonWidget[2];
    private TextFieldWidget campoEmote;
    private List<Emote> emotes = List.of(), resultadosEmote = List.of();
    private int desdeEmote;
    private boolean buscandoEmote, eligiendoTono;

    private void iniciarBuscador() {
        int bx = this.x + X_EMOTES, by = this.y + Y_EMOTES;
        campoEmote = new TextFieldWidget(textRenderer, bx + 4, by + 4, ANCHO_EMOTES - 8, 16,
                Text.translatable("modamod.maniqui.emote.campo"));
        campoEmote.setPlaceholder(Text.translatable("modamod.maniqui.emote.campo"));
        campoEmote.setMaxLength(100);
        campoEmote.setChangedListener(s -> filtrarEmotes());
        addDrawableChild(campoEmote);
        for (int i = 0; i < FILAS_EMOTES; i++) {
            int fila = i;
            filasEmote[i] = addDrawableChild(new EstiloPergamino.BotonPergamino(bx + 4, by + 23 + i * 16,
                    ANCHO_EMOTES - 8, 15, Text.empty(), b -> elegirEmote(resultadosEmote.get(desdeEmote + fila).id())));
        }
        for (int i = 0; i < 2; i++) {
            int delta = i == 0 ? -FILAS_EMOTES : FILAS_EMOTES;
            paginasEmote[i] = addDrawableChild(new EstiloPergamino.BotonPergamino(bx + 4 + i * (ANCHO_EMOTES - 25),
                    by + 136, 17, 14, Text.literal(i == 0 ? "‹" : "›"), b -> desplazarEmotes(delta)));
        }
        actualizarEmotes();
    }

    private void mostrarEmotes(boolean mostrar) {
        buscandoEmote = mostrar;
        if (mostrar) {
            emotes = EmotecraftCompat.lista().stream().map(id -> new Emote(id, EmotecraftCompat.nombre(id))).toList();
            campoEmote.setText("");
            filtrarEmotes();
            setFocused(campoEmote);
        } else if (getFocused() == campoEmote) {
            setFocused(null);
        }
        if (campoEmote != null) actualizarEmotes();
    }

    private void filtrarEmotes() {
        String consulta = campoEmote.getText().strip().toLowerCase(Locale.ROOT);
        resultadosEmote = emotes.stream().filter(e -> e.nombre().toLowerCase(Locale.ROOT).contains(consulta)).toList();
        desdeEmote = 0;
        actualizarEmotes();
    }

    private void desplazarEmotes(int delta) {
        desdeEmote = net.minecraft.util.math.MathHelper.clamp(desdeEmote + delta, 0, Math.max(0, resultadosEmote.size() - FILAS_EMOTES));
        actualizarEmotes();
    }

    private void actualizarEmotes() {
        campoEmote.visible = buscandoEmote;
        for (int i = 0; i < FILAS_EMOTES; i++) {
            int pos = desdeEmote + i;
            ButtonWidget b = filasEmote[i];
            b.active = b.visible = buscandoEmote && pos < resultadosEmote.size();
            if (b.visible) {
                String nombre = resultadosEmote.get(pos).nombre();
                b.setMessage(Text.literal(textRenderer.trimToWidth(nombre, ANCHO_EMOTES - 18)));
                b.setTooltip(Tooltip.of(Text.literal(nombre)));
            }
        }
        paginasEmote[0].visible = paginasEmote[1].visible = buscandoEmote;
        paginasEmote[0].active = desdeEmote > 0;
        paginasEmote[1].active = desdeEmote + FILAS_EMOTES < resultadosEmote.size();
    }

    private void elegirEmote(UUID id) {
        if (!handler.puedeTocar() || !ClientPlayNetworking.canSend(ElegirEmoteManiquiPayload.ID)) return;
        ClientPlayNetworking.send(new ElegirEmoteManiquiPayload(handler.be.getPos(), id == null ? "" : id.toString()));
        mostrarEmotes(false);
    }

    private net.minecraft.client.gui.widget.TextFieldWidget campoSkin;

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && (eligiendoTono || buscandoEmote)) {
            eligiendoTono = false;
            mostrarEmotes(false);
            return true;
        }
        if (getFocused() instanceof TextFieldWidget campo && campo.isFocused()
                && keyCode != org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && keyCode != org.lwjgl.glfw.GLFW.GLFW_KEY_TAB) {
            campo.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
    private ButtonWidget btnSkin;
    private ButtonWidget btnCandado;

    private ButtonWidget btnIntercambiar;
    private ButtonWidget btnPose;
    private ButtonWidget btnBusto;
    private ButtonWidget btnFigura;
    private final SliderPose[] sliders = new SliderPose[com.modamod.maniqui.PoseManiqui.ANGULOS];
    /** Mientras se arrastra un slider no se pisa con lo que llega del servidor. */
    private boolean arrastrando = false;

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && eligiendoTono) {
            int px = pixelRostro(mouseX, mouseY);
            if (px >= 0) {
                var rostro = SkinTextureAccess.tryGetImage(ManiquiRenderer.skinDeFigura(handler.be));
                if (rostro != null) {
                    int color = colorRostro(rostro, px % 8, px / 8);
                    if ((color >>> 24) >= 128) {
                        int rgb = ((color & 255) << 16) | (color & 0xFF00) | ((color >>> 16) & 255);
                        enviarTono(rgb);
                    }
                }
                return true;
            }
        }
        if (button == 0) arrastrando = true;
        boolean buscaba = buscandoEmote;
        boolean clic = super.mouseClicked(mouseX, mouseY, button);
        if (!buscaba && buscandoEmote) setFocused(campoEmote);
        return clic;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (buscandoEmote && mx >= x + X_EMOTES && mx < x + X_EMOTES + ANCHO_EMOTES
                && my >= y + Y_EMOTES && my < y + Y_EMOTES + ALTO_EMOTES && vertical != 0) {
            desplazarEmotes(vertical > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    private void enviarTono(int tono) {
        if (!handler.puedeTocar() || !handler.be.figuraSkin() || !ClientPlayNetworking.canSend(TonoManiquiPayload.ID)) return;
        ClientPlayNetworking.send(new TonoManiquiPayload(handler.be.getPos(), handler.be.figura(), tono));
        eligiendoTono = false;
    }

    private int rostroX() { return x + (PREVIEW_X1_LOCAL + PREVIEW_X2_LOCAL) / 2 - 4 * TAMANO_PIXEL_ROSTRO; }
    private int rostroY() { return y + 82; }

    private int pixelRostro(double mx, double my) {
        double dx = mx - rostroX(), dy = my - rostroY();
        int lado = 8 * TAMANO_PIXEL_ROSTRO;
        if (dx < 0 || dx >= lado || dy < 0 || dy >= lado) return -1;
        return (int) dy / TAMANO_PIXEL_ROSTRO * 8 + (int) dx / TAMANO_PIXEL_ROSTRO;
    }

    private static int colorRostro(net.minecraft.client.texture.NativeImage imagen, int x, int y) {
        int capa = imagen.getColor(40 + x, 8 + y);
        return capa >>> 24 >= 128 ? capa : imagen.getColor(8 + x, 8 + y);
    }

    private void dibujarRostro(DrawContext c, int mx, int my) {
        var rostro = SkinTextureAccess.tryGetImage(ManiquiRenderer.skinDeFigura(handler.be));
        int cx = rostroX() + 4 * TAMANO_PIXEL_ROSTRO;
        if (rostro == null) {
            c.drawCenteredTextWithShadow(textRenderer, Text.translatable("modamod.maniqui.tono.cargando"), cx, rostroY(), -1);
            return;
        }
        c.drawCenteredTextWithShadow(textRenderer, Text.translatable("modamod.maniqui.tono.instruccion"), cx, rostroY() - 17, -1);
        for (int py = 0; py < 8; py++) {
            for (int px = 0; px < 8; px++) {
                int color = colorRostro(rostro, px, py);
                int argb = (color & 0xFF00FF00) | ((color & 255) << 16) | ((color >>> 16) & 255);
                int bx = rostroX() + px * TAMANO_PIXEL_ROSTRO, by = rostroY() + py * TAMANO_PIXEL_ROSTRO;
                c.fill(bx, by, bx + TAMANO_PIXEL_ROSTRO, by + TAMANO_PIXEL_ROSTRO, argb);
            }
        }
        int pixel = pixelRostro(mx, my);
        if (pixel >= 0) {
            c.drawBorder(rostroX() + pixel % 8 * TAMANO_PIXEL_ROSTRO, rostroY() + pixel / 8 * TAMANO_PIXEL_ROSTRO,
                    TAMANO_PIXEL_ROSTRO, TAMANO_PIXEL_ROSTRO, -1);
        }
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) arrastrando = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /**
     * Un ángulo de la pose libre (2026-09-30, "pose libre por partes"): manda
     * el valor en grados por {@code PoseManiquiPayload}; el maniquí pasa a
     * pose Libre. Rango por eje en {@code PoseManiqui.RANGO}.
     */
    private final class SliderPose extends net.minecraft.client.gui.widget.SliderWidget {
        private final int indice;

        SliderPose(int x, int y, int ancho, int alto, int indice) {
            super(x, y, ancho, alto, Text.empty(), 0.5);
            this.indice = indice;
            this.value = aValor(handler.be.angulo(indice));
            updateMessage();
        }

        private float[] rango() { return com.modamod.maniqui.PoseManiqui.RANGO[indice]; }

        private double aValor(float grados) {
            float[] r = rango();
            return (grados - r[0]) / (r[1] - r[0]);
        }

        private float grados() {
            float[] r = rango();
            return Math.round(r[0] + (float) value * (r[1] - r[0]));
        }

        void refrescar() {
            double v = aValor(handler.be.angulo(indice));
            if (Math.abs(v - value) > 0.001) {
                value = v;
                updateMessage();
            }
        }

        @Override
        protected void updateMessage() {
            setMessage(Text.translatable("modamod.maniqui.eje." + indice, (int) grados()));
        }

        /** Riel de madera oscura con filo del metal del tema y mango de madera (estilo del mod, 2026-09-30). */
        @Override
        public void renderWidget(DrawContext c, int mouseX, int mouseY, float delta) {
            int x0 = getX(), y0 = getY(), w = getWidth(), h = getHeight();
            c.fill(x0 - 1, y0 - 1, x0 + w + 1, y0 + h + 1, 0xFF2A180C);
            c.fill(x0, y0, x0 + w, y0 + h, 0xFF5A4028);
            c.fill(x0, y0 + h - 1, x0 + w, y0 + h, EstiloPergamino.tema().claro);
            int mango = x0 + (int) (value * (w - 8));
            EstiloPergamino.fondoBoton(c, mango, y0, 8, h, isHovered(), active);
            var fuente = MinecraftClient.getInstance().textRenderer;
            Text m = getMessage();
            int tx = x0 + (w - fuente.getWidth(m)) / 2, ty = y0 + (h - 8) / 2;
            c.drawText(fuente, m, tx + 1, ty + 1, 0xFF2A180C, false);
            c.drawText(fuente, m, tx, ty, EstiloPergamino.TEXTO_CLARO, false);
        }

        @Override
        protected void applyValue() {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                    new com.modamod.maniqui.PoseManiquiPayload(handler.be.getPos(), indice, grados()));
        }
    }

    private Text nombreFigura() {
        var be = handler.be;
        String pre = be.predefinida();
        if (pre != null) return Text.translatable("modamod.maniqui.figura.pre", Text.translatable("modamod.maniqui.skin." + pre));
        return switch (be.figura()) {
            case ManiquiBlockEntity.FIGURA_TU_SKIN -> Text.translatable("modamod.maniqui.figura.skin");
            case ManiquiBlockEntity.FIGURA_JUGADOR -> Text.translatable("modamod.maniqui.figura.jugador",
                    be.dueno() != null && be.dueno().name().isPresent() ? be.dueno().name().get() : "?");
            default -> Text.translatable("modamod.maniqui.figura.maniqui");
        };
    }

    private void clickBoton(int id) {
        this.client.interactionManager.clickButton(this.handler.syncId, id);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        btnVista.setMessage(Text.translatable("modamod.preview.vista",
                Text.translatable(PreviewJugador.nombreVista(anguloVista))));
        btnGirar.setMessage(Text.translatable(handler.be.girando()
                ? "modamod.maniqui.detener" : "modamod.maniqui.girar"));
        btnPose.setMessage(Text.translatable("modamod.maniqui.pose",
                Text.translatable(handler.be.pose().traduccion())));
        btnFigura.setMessage(nombreFigura());
        // Sin permiso (candado cerrado de otro) todo queda de solo lectura (2026-10-04).
        boolean toca = handler.puedeTocar();
        btnFrente.setMessage(Text.translatable(handler.be.frenteAbierto() ? "modamod.maniqui.frente.cerrar" : "modamod.maniqui.frente.abrir"));
        btnCapucha.setMessage(Text.translatable(handler.be.capuchaArriba() ? "modamod.maniqui.capucha.bajar" : "modamod.maniqui.capucha.subir"));
        btnCapucha.active = handler.puedeTocar() && handler.be.hayCapucha();
        btnTwirl.setMessage(Text.translatable(handler.be.twirl() ? "modamod.maniqui.twirl.si" : "modamod.maniqui.twirl.no"));
        for (ButtonWidget b : new ButtonWidget[] {btnGirar, btnPose, btnFigura, btnBusto, btnSkin, btnIntercambiar, btnFrente, btnTwirl}) {
            if (b != null) b.active = toca;
        }
        for (SliderPose sl : sliders) sl.active = toca;
        campoSkin.setEditable(toca);
        boolean cambiaTono = toca && handler.be.figuraSkin() && ClientPlayNetworking.canSend(TonoManiquiPayload.ID);
        btnTono.visible = btnTonoAuto.visible = handler.be.figuraSkin();
        btnTono.active = cambiaTono;
        btnTonoAuto.active = cambiaTono && handler.be.tonoPiel() >= 0;
        btnTono.setMessage(Text.translatable(eligiendoTono ? "modamod.maniqui.tono.cancelar" : "modamod.maniqui.tono.elegir"));
        if (!cambiaTono) eligiendoTono = false;
        boolean cambiaEmote = toca && ClientPlayNetworking.canSend(ElegirEmoteManiquiPayload.ID);
        UUID emote = handler.be.emote();
        btnDetenerEmote.visible = btnEmote != null || emote != null;
        btnDetenerEmote.active = cambiaEmote && emote != null;
        if (btnEmote != null) {
            btnEmote.active = cambiaEmote;
            btnEmote.setMessage(Text.translatable(buscandoEmote ? "modamod.maniqui.emote.cerrar" : "modamod.maniqui.emote.buscar"));
            btnEmote.setTooltip(emote == null ? null : Tooltip.of(Text.translatable("modamod.maniqui.emote", EmotecraftCompat.nombre(emote))));
        }
        if (!cambiaEmote && buscandoEmote) mostrarEmotes(false);
        btnCandado.active = com.modamod.util.Candado.puedeAlternar(handler.estado());
        btnCandado.setMessage(Text.translatable(com.modamod.util.Candado.cerrado(handler.estado())
                ? "modamod.candado.cerrado" : "modamod.candado.abierto"));
        btnBusto.setMessage(handler.be.busto() == 0 ? Text.translatable("modamod.maniqui.busto.sin")
                : Text.translatable("modamod.maniqui.busto", handler.be.busto(), com.modamod.body.PerfilCuerpo.BUSTO_MAXIMO));
        if (!arrastrando) for (SliderPose s : sliders) s.refrescar();
        panel.actualizar(this.x, this.y);
        super.render(context, mouseX, mouseY, delta);
        if (eligiendoTono) dibujarRostro(context, mouseX, mouseY);
        else dibujarPreview(context, mouseY);
        drawMouseoverTooltip(context, mouseX, mouseY);
    }

    /**
     * La vista previa es la figura del maniquí (2026-10-02, "la vista previa
     * q tiene q generar es la gui es del maniquí no del player"): la misma
     * que en el bloque — pose, figura (maniquí o skin), busto, armadura y
     * ropa — dibujada por {@code ManiquiRenderer#dibujarFigura}.
     */
    private void dibujarPreview(DrawContext context, int mouseY) {
        // Sin permiso (2026-10-04, "alguien que no es dueño... la preview de su personaje usando el outfit"): se ve
        // el propio personaje con la ropa y la armadura del maniquí puestas, sin tocar nada.
        if (!handler.puedeTocar() && MinecraftClient.getInstance().player != null) {
            ItemStack[] armadura = new ItemStack[com.modamod.ropa.Cosmeticos.ZONAS.length];
            for (int z = 0; z < armadura.length; z++) armadura[z] = handler.be.armadura(com.modamod.ropa.Cosmeticos.ZONAS[z]);
            GuardarropasScreen.dibujarConOutfit(context, MinecraftClient.getInstance().player, handler.be.lugares(),
                    armadura, this.x + PREVIEW_X1_LOCAL, this.y + PREVIEW_Y1_LOCAL,
                    this.x + PREVIEW_X2_LOCAL, this.y + PREVIEW_Y2_LOCAL, anguloVista, mouseY);
            return;
        }
        var dispatcher = MinecraftClient.getInstance().getBlockEntityRenderDispatcher();
        if (!(dispatcher.get(handler.be) instanceof com.modamod.maniqui.ManiquiRenderer renderer)) return;
        int x1 = this.x + PREVIEW_X1_LOCAL, y1 = this.y + PREVIEW_Y1_LOCAL;
        int x2 = this.x + PREVIEW_X2_LOCAL, y2 = this.y + PREVIEW_Y2_LOCAL;
        context.enableScissor(x1, y1, x2, y2);
        // La figura mide ~2 bloques: que entre con un poco de aire.
        float escala = (y2 - y1) * 0.86f / 2.05f;
        var matrices = context.getMatrices();
        matrices.push();
        matrices.translate((x1 + x2) / 2f, y2 - (y2 - y1) * 0.06f, 150f);
        matrices.scale(escala, -escala, escala);
        // Inclinación leve con el mouse, como la vista del jugador.
        float h = (y1 + y2) / 2f;
        float inclina = (float) Math.atan((h - mouseY) / 40f) * 10f;
        matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_X.rotationDegrees(-inclina));
        matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Y.rotationDegrees(180f + anguloVista));
        net.minecraft.client.render.DiffuseLighting.method_34742();
        renderer.dibujarFigura(handler.be, matrices, context.getVertexConsumers(),
                net.minecraft.client.render.LightmapTextureManager.MAX_LIGHT_COORDINATE);
        context.draw();
        net.minecraft.client.render.DiffuseLighting.enableGuiDepthLighting();
        matrices.pop();
        context.disableScissor();
    }


    @Override
    protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        EstiloPergamino.titulo(context, this.textRenderer, this.title, this.titleX, this.titleY);
        panel.rotulos(context, this.textRenderer);
        context.drawText(this.textRenderer, Text.translatable("modamod.maniqui.manos"), ManiquiScreenHandler.X_MANOS - 1,
                ManiquiScreenHandler.Y_GRILLA - 10, EstiloPergamino.TEXTO, false);
        context.drawText(this.textRenderer, this.playerInventoryTitle, this.playerInventoryTitleX,
                this.playerInventoryTitleY, EstiloPergamino.TEXTO, false);
    }

    @Override
    protected void drawBackground(DrawContext c, float delta, int mouseX, int mouseY) {
        int x0 = this.x, y0 = this.y, w = backgroundWidth, h = backgroundHeight;
        var tema = EstiloPergamino.tema();
        // Pergamino con borde oscuro, filete del acento y esquinas en el acento (como las máquinas hermanas).
        c.fill(x0 - 2, y0 - 2, x0 + w + 2, y0 + h + 2, 0xFF2A180C);
        c.fill(x0 - 1, y0 - 1, x0 + w + 1, y0 + h + 1, tema.claro);
        c.fill(x0, y0, x0 + w, y0 + h, 0xFFE9D8B4);
        for (int i = 0; i < 9; i++) {
            c.fill(x0, y0 + i, x0 + 9 - i, y0 + i + 1, tema.claro);
            c.fill(x0 + w - 9 + i, y0, x0 + w, y0 + i + 1, tema.claro);
            c.fill(x0, y0 + h - 1 - i, x0 + 9 - i, y0 + h - i, tema.claro);
            c.fill(x0 + w - 9 + i, y0 + h - 1 - i, x0 + w, y0 + h - i, tema.claro);
        }
        // Separadores de puntos: entre las tres columnas y sobre el inventario.
        for (int py = y0 + 18; py < y0 + 296; py += 4) {
            c.fill(x0 + 166, py, x0 + 167, py + 2, tema.oscuro);
            c.fill(x0 + 392, py, x0 + 393, py + 2, tema.oscuro);
        }
        for (int px = x0 + 8; px < x0 + w - 8; px += 4) c.fill(px, y0 + 304, px + 2, y0 + 305, tema.oscuro);
        // La figura sobre un fondo oscuro.
        c.fill(x0 + PREVIEW_X1_LOCAL - 1, y0 + PREVIEW_Y1_LOCAL - 1, x0 + PREVIEW_X2_LOCAL + 1, y0 + PREVIEW_Y2_LOCAL + 1, 0xFF2A180C);
        c.fill(x0 + PREVIEW_X1_LOCAL, y0 + PREVIEW_Y1_LOCAL, x0 + PREVIEW_X2_LOCAL, y0 + PREVIEW_Y2_LOCAL, 0xFF4A3828);
        // La grilla como la pantalla de Ropa y el Guardarropas: marcos, banda de la fila de la armadura y el ícono de ropa en los
        // lugares vacíos; lo que va en cada lugar lo dice el hover.
        panel.fondo(c, x0, y0);
        for (var slot : handler.slots) {
            if (slot.isEnabled() && slot instanceof com.modamod.ropa.SlotDeRopa && !slot.hasStack()) {
                c.drawTexture(ICONO_LUGAR, x0 + slot.x, y0 + slot.y, 0, 0, 16, 16, 16, 16);
            }
        }
        if (buscandoEmote) {
            int bx = x0 + X_EMOTES, by = y0 + Y_EMOTES;
            c.fill(bx, by, bx + ANCHO_EMOTES, by + ALTO_EMOTES, 0xFFD6B58B);
            c.drawBorder(bx, by, ANCHO_EMOTES, ALTO_EMOTES, tema.oscuro);
            if (resultadosEmote.isEmpty()) {
                c.drawCenteredTextWithShadow(textRenderer, Text.translatable("modamod.maniqui.emote.sin_resultados"),
                        bx + ANCHO_EMOTES / 2, by + 29, 0xFF4A3828);
            } else {
                Text rango = Text.literal((desdeEmote + 1) + "–" + Math.min(desdeEmote + FILAS_EMOTES, resultadosEmote.size())
                        + " / " + resultadosEmote.size());
                c.drawText(textRenderer, rango, bx + (ANCHO_EMOTES - textRenderer.getWidth(rango)) / 2,
                        by + 139, EstiloPergamino.TEXTO, false);
            }
        }
    }

    private static final Identifier ICONO_LUGAR = Identifier.of("modamod", "textures/gui/slot/remera.png");
}
