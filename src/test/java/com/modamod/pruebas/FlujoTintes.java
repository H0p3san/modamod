package com.modamod.pruebas;

import com.modamod.client.TinturasScreen;
import com.modamod.item.ModamodComponents;
import com.modamod.item.ModamodItems;
import com.modamod.item.ClothingPatternItem;
import com.modamod.item.TopCorte;
import com.modamod.prenda.Corte;
import com.modamod.prenda.Ejes;
import com.modamod.region.RegionPintura;
import com.modamod.region.RegionResolver;
import com.modamod.render.ClothingTextureCache;
import com.modamod.render.PatronGenerador;
import com.modamod.sublimadora.ModItems;
import com.modamod.sublimadora.Variante;
import com.modamod.tinturas.ElegirPatronPayload;
import com.modamod.tinturas.GuardarDisenoTinturasPayload;
import com.modamod.tinturas.TinturasBlockEntity;
import com.modamod.tinturas.TinturasBlockEntity.Categoria;
import com.modamod.tinturas.TinturasMod;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.function.Function;
import java.util.List;

import static com.modamod.pruebas.Corrida.enServidor;
import static com.modamod.pruebas.Corrida.jugador;
import static com.modamod.pruebas.Informe.verificar;

/**
 * Pasos compartidos para tenir una prenda en la Estacion de Tintes creativa con un molde de patron elegido como lo hace
 * el jugador: payload de la pantalla, botones del handler (categoria, mezcla, colores, contorno, Tenir).
 */
public final class FlujoTintes {
    /** La prenda que salio de la ultima tenida, lista para equipar. */
    public static ItemStack resultado = ItemStack.EMPTY;
    private static BlockPos pos;

    private FlujoTintes() {}

    private static <T> T be(MinecraftClient c, Function<TinturasBlockEntity, T> f) {
        return enServidor(c, () -> f.apply((TinturasBlockEntity) jugador(c).getServerWorld().getBlockEntity(pos)));
    }

    private static void boton(MinecraftClient c, int id) { c.interactionManager.clickButton(c.player.currentScreenHandler.syncId, id); }

    private static void abrir(MinecraftClient c) {
        enServidor(c, () -> { jugador(c).openHandledScreen((TinturasBlockEntity) jugador(c).getServerWorld().getBlockEntity(pos)); return null; });
    }

    /** Pone la Estacion de Tintes creativa dos bloques al costado del jugador. */
    public static Corrida colocar(Corrida r) {
        return r.hacer("colocar Estacion de Tintes creativa", 10, c -> {
            pos = jugador(c).getBlockPos().add(0, 0, 3);
            enServidor(c, () -> {
                var mundo = jugador(c).getServerWorld();
                var estado = TinturasMod.TINTURAS_CREATIVA.getDefaultState();
                mundo.setBlockState(pos, estado);
                // Lo que hace colocarla con el item: la creativa se carga con todos los patrones.
                com.modamod.util.MaquinaCreativa.alColocar(mundo, pos, estado, ItemStack.EMPTY);
                return null;
            });
        });
    }

    /** Reabre la pantalla si hace falta (la maquina cierra la GUI al tenir). */
    public static Corrida asegurarPantalla(Corrida r, String nombre) {
        return r.hacer("abrir Tintes (" + nombre + ")", 0, c -> { if (!(c.currentScreen instanceof TinturasScreen)) abrir(c); })
                .paso("pantalla Tintes abierta (" + nombre + ")", c -> c.currentScreen instanceof TinturasScreen);
    }

    public static void capucha(Corrida r) {
        int capucha = TinturasBlockEntity.CASILLA_CAPUCHA;
        Identifier trama = Identifier.of("modamod", "leopardo");
        colocar(r);
        asegurarPantalla(r, "capucha");
        r.paso("sin zona de capucha con estación vacía", c -> tintesCliente(c).zonasVisibles() == 4);
        r.hacer("cargar remera sin capucha", 0, c -> be(c, b -> {
            b.setStack(TinturasBlockEntity.SLOT_PRENDA_ENTRADA, new ItemStack(ModItems.REMERA));
            return null;
        }));
        r.paso("la remera sin capucha mantiene las cuatro zonas", c ->
                !tintesCliente(c).getPrendaEntrada().isEmpty() && tintesCliente(c).zonasVisibles() == 4);
        r.hacer("enviar selección de capucha no disponible", 0, c -> boton(c, TinturasBlockEntity.BTN_SELECCIONAR_BASE + capucha));
        r.hacer("cargar remera con capucha y cuello caído", 5, c -> be(c, b -> {
            verificar(b.seleccionada() != capucha, "el servidor aceptó una zona de capucha sin prenda compatible");
            b.removeStack(TinturasBlockEntity.SLOT_PRENDA_ENTRADA);
            ItemStack remera = new ItemStack(ModItems.REMERA);
            Corte.set(remera, Ejes.REMERA_CUELLO, Variante.Cuello.HOMBRO_IZQ);
            TopCorte.setConCapucha(remera, true);
            TopCorte.setCapuchaArriba(remera, true);
            b.setStack(TinturasBlockEntity.SLOT_PRENDA_ENTRADA, remera);
            return null;
        }));
        r.paso("el cliente recibe la quinta zona", c -> tintesCliente(c).zonasVisibles() == 5);
        r.paso("seleccionar Capucha desde la pantalla", c -> {
            ButtonWidget boton = c.currentScreen.children().stream()
                    .filter(ButtonWidget.class::isInstance).map(ButtonWidget.class::cast)
                    .filter(b -> b.visible && b.getMessage().getString().equals("5"))
                    .findFirst().orElse(null);
            if (boton == null) return false;
            boton.onPress();
            return true;
        });
        r.paso("selección de Capucha sincronizada", c ->
                tintesCliente(c).seleccionada() == capucha && be(c, b -> b.seleccionada() == capucha));
        r.hacer("aplicar trama a Capucha y liso a Prenda entera", 0, c -> {
            var molde = ClothingPatternItem.porId(trama);
            ClientPlayNetworking.send(new ElegirPatronPayload(pos, capucha, Registries.ITEM.getId(molde), ElegirPatronPayload.ELEGIR));
            int niveles = TinturasBlockEntity.NIVELES_MEZCLA;
            boton(c, TinturasBlockEntity.BTN_MEZCLA_BASE + 4 * niveles - 1);
            boton(c, TinturasBlockEntity.BTN_CHINCHETA_BASE);
            boton(c, TinturasBlockEntity.BTN_MEZCLA_BASE + niveles / 2);
            boton(c, TinturasBlockEntity.BTN_SELECCIONAR_BASE + capucha);
        });
        r.paso("capas de capucha y cuerpo en el cliente", c -> capasCapuchaValidas(tintesCliente(c).prendaDeVistaPrevia(), trama));
        r.hacer("verificar máscaras de capucha y resaltado", 0, c -> {
            var b = tintesCliente(c);
            var capas = b.prendaDeVistaPrevia(capucha).get(ModamodComponents.CAPAS_TINTE);
            var velo = capas.getLast();
            var rects = RegionPintura.CAPUCHA.rects(Categoria.REMERA, 8);
            verificar(rects.isEmpty(), "la capucha no tiene píxeles en el atlas corporal");
            verificar(velo.region() == RegionPintura.CAPUCHA && velo.fueraDeRegion()
                    && ClothingTextureCache.CapaMascara.de(velo, null, rects).cobertura(160, 160) == 255,
                    "al resaltar la capucha se debe oscurecer el cuerpo");
            var veloCapucha = b.prendaDeVistaPrevia(0).get(ModamodComponents.CAPAS_TINTE).getLast();
            verificar(veloCapucha.region() == RegionPintura.CAPUCHA && !veloCapucha.fueraDeRegion()
                    && ClothingTextureCache.CapaMascara.de(veloCapucha, null, rects).cobertura(160, 160) == 0,
                    "al resaltar la prenda entera solo se debe oscurecer la capucha");
            var capa = capas.stream().filter(k -> trama.equals(k.patronId())).findFirst().orElseThrow();
            for (ClothingPatternItem patron : ClothingPatternItem.todos()) {
                var prueba = new RegionResolver.CapaPatron(patron.patternId, capa.color(), capa.tamano(), capa.angulo(),
                        capa.posicion(), patron.forma, false, RegionPintura.CAPUCHA);
                verificar(PatronGenerador.mascaraDeCapa("zona", prueba) != null, "falta máscara de " + patron.patternId);
            }
        });
        r.captura("tintes-capucha");
        r.hacer("teñir remera con capucha", 0, c -> boton(c, TinturasBlockEntity.BTN_TENIR));
        r.paso("la salida teñida se sincroniza", c -> capasCapuchaValidas(tintesCliente(c).getSalida(), trama));
        r.hacer("verificar persistencia de la salida", 0, c -> be(c, b -> {
            var registros = b.getWorld().getRegistryManager();
            var nbt = b.createNbt(registros);
            verificar(capasCapuchaValidas(ItemStack.fromNbtOrEmpty(registros, nbt.getCompound("Salida")), trama),
                    "se perdieron capas o corte al guardar la salida");
            return null;
        }));
        r.hacer("retirar salida con capucha", 0, c -> be(c, b -> {
            b.removeStack(TinturasBlockEntity.SLOT_SALIDA);
            return null;
        }));
        r.paso("la selección de capucha se oculta al retirar la prenda", c ->
                tintesCliente(c).zonasVisibles() == 4 && tintesCliente(c).seleccionada() != capucha);
    }

    private static boolean capasCapuchaValidas(ItemStack stack, Identifier trama) {
        List<RegionResolver.CapaPatron> capas = stack.getOrDefault(ModamodComponents.CAPAS_TINTE, List.of());
        return TopCorte.tieneCapucha(stack) && Corte.get(stack, Ejes.REMERA_CUELLO) == Variante.Cuello.HOMBRO_IZQ
                && capas.size() == 2
                && capas.stream().anyMatch(k -> k.region() == RegionPintura.CAPUCHA && trama.equals(k.patronId()))
                && capas.stream().anyMatch(k -> k.region() == RegionPintura.REMERA_SIN_CAPUCHA && k.lisa());
    }

    private static TinturasBlockEntity tintesCliente(MinecraftClient c) {
        return (TinturasBlockEntity) c.world.getBlockEntity(pos);
    }

    /** Elige el molde {@code pattern_<animal>} en el cuadradito seleccionado de PANTALON y arma dos colores (negro y naranja). */
    public static Corrida configurar(Corrida r, String animal) {
        Item molde = Registries.ITEM.get(Identifier.of("modamod", "pattern_" + animal));
        Identifier patronId = Identifier.of("modamod", animal);
        r.paso("categoria PANTALON en Tintes (" + animal + ")", c -> {
            if (be(c, b -> b.categoria()) == Categoria.PANTALON) return true;
            boton(c, TinturasBlockEntity.BTN_CATEGORIA);
            return false;
        });
        // El primer cuadradito de PANTALON con region (no todos los lugares existen en cada categoria).
        r.hacer("elegir molde " + animal, 0, c -> {
            int casilla = -1;
            // Preferimos la prenda entera (TODO): con la cintura sola el print apenas se ve.
            for (int i = 0; i < TinturasBlockEntity.CASILLAS && casilla < 0; i++) if (TinturasBlockEntity.regionDe(Categoria.PANTALON, i) == com.modamod.region.RegionPintura.TODO) casilla = i;
            for (int i = 0; i < TinturasBlockEntity.CASILLAS && casilla < 0; i++) if (TinturasBlockEntity.regionDe(Categoria.PANTALON, i) != null) casilla = i;
            verificar(casilla >= 0, "PANTALON no tiene ningun cuadradito con region");
            ClientPlayNetworking.send(new ElegirPatronPayload(pos, casilla, Registries.ITEM.getId(molde), ElegirPatronPayload.ELEGIR));
        });
        r.paso("el cuadradito tiene el patron " + animal, c -> patronId.equals(be(c, b -> b.patronEnBorrador(b.categoria(), b.seleccionada()))));
        // Color 1 = negro (K al maximo), color 2 = naranja (M y Y altos); el contorno usa el color 2.
        int n = TinturasBlockEntity.NIVELES_MEZCLA;
        r.paso("dos colores", c -> {
            if (be(c, b -> b.casilla(b.seleccionada()).colores) >= 2) return true;
            boton(c, TinturasBlockEntity.BTN_COLORES);
            return false;
        });
        r.hacer("color 1 negro", 0, c -> {
            boton(c, TinturasBlockEntity.BTN_EDITAR_COLOR_BASE);
            for (int canal = 0; canal < 3; canal++) boton(c, TinturasBlockEntity.BTN_MEZCLA_BASE + canal * n);
            boton(c, TinturasBlockEntity.BTN_MEZCLA_BASE + 3 * n + (n - 1));
        });
        r.hacer("color 2 naranja", 0, c -> {
            boton(c, TinturasBlockEntity.BTN_EDITAR_COLOR_BASE + 1);
            boton(c, TinturasBlockEntity.BTN_MEZCLA_BASE + 1 * n + 14);
            boton(c, TinturasBlockEntity.BTN_MEZCLA_BASE + 2 * n + 18);
        });
        r.paso("contorno encendido", c -> {
            if (be(c, b -> b.casilla(b.seleccionada()).contorno)) return true;
            boton(c, TinturasBlockEntity.BTN_CONTORNO);
            return false;
        });
        return r.dejarPasar(15);
    }

    /** Pone un pantalon nuevo, aprieta Tenir y espera la prenda en la salida; la deja en {@link #resultado}. */
    public static Corrida tenir(Corrida r, String animal) {
        r.hacer("cargar pantalon (" + animal + ")", 5, c -> be(c, b -> { b.setStack(TinturasBlockEntity.SLOT_PRENDA_ENTRADA, new ItemStack(ModamodItems.PANTALON)); return null; }));
        r.hacer("apretar Tenir (" + animal + ")", 0, c -> boton(c, TinturasBlockEntity.BTN_TENIR));
        r.paso("la prenda sale tenida (" + animal + ")", c -> be(c, b -> b.estado() == TinturasBlockEntity.Estado.REPOSO && !b.getSalida().isEmpty()));
        r.hacer("revisar capas de " + animal, 0, c -> {
            resultado = be(c, b -> b.getSalida().copy());
            var capas = resultado.get(ModamodComponents.CAPAS_TINTE);
            verificar(capas != null && !capas.isEmpty(), "la prenda no trae capas de tinte");
            Identifier esperado = Identifier.of("modamod", animal);
            verificar(capas.stream().anyMatch(k -> esperado.equals(k.patronId())), "ninguna capa usa el patron " + animal + ": " + capas);
            be(c, b -> { b.setStack(TinturasBlockEntity.SLOT_SALIDA, ItemStack.EMPTY); return null; });
        });
        return r.paso("Tintes en reposo (" + animal + ")", c -> be(c, b -> b.estado() == TinturasBlockEntity.Estado.REPOSO && b.getSalida().isEmpty()));
    }

    /** Guarda el diseno como item, borra los cuadraditos, lo suelta en la bolsa de disenos, lo carga y comprueba que volvio el patron. */
    public static Corrida guardarYRecargar(Corrida r, String animal) {
        Identifier patronId = Identifier.of("modamod", animal);
        ItemStack[] diseno = {ItemStack.EMPTY};
        r.hacer("guardar diseno (" + animal + ")", 0, c -> ClientPlayNetworking.send(new GuardarDisenoTinturasPayload(pos, "animal-" + animal)));
        r.paso("el diseno llega al inventario como item", c -> {
            diseno[0] = enServidor(c, () -> {
                var inv = jugador(c).getInventory();
                for (int i = 0; i < inv.size(); i++) if (inv.getStack(i).isOf(TinturasMod.DISENO_TINTA)) return inv.getStack(i).copy();
                return ItemStack.EMPTY;
            });
            return !diseno[0].isEmpty() && diseno[0].get(ModamodComponents.DISENO_TINTE) != null;
        });
        r.hacer("borrar los cuadraditos", 0, c -> boton(c, TinturasBlockEntity.BTN_BORRAR));
        r.paso("sin patron tras borrar", c -> be(c, b -> b.patronEnBorrador(b.categoria(), b.seleccionada()) == null));
        r.hacer("soltar el diseno en la bolsa", 5, c -> verificar(be(c, b -> b.absorberDiseno(diseno[0])), "la bolsa no acepto el diseno"));
        r.hacer("cargar el diseno de la bolsa", 0, c -> ClientPlayNetworking.send(new ElegirPatronPayload(pos, 0,
                Registries.ITEM.getId(TinturasMod.DISENO_TINTA), ElegirPatronPayload.CARGAR_DISENO)));
        return r.paso("el patron volvio con el diseno", c -> patronId.equals(be(c, b -> b.patronEnBorrador(b.categoria(), b.seleccionada()))));
    }
}
