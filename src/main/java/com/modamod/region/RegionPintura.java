package com.modamod.region;

import com.modamod.prenda.Parte;
import com.modamod.render.CajaSkin;
import com.modamod.render.LayoutSkin;
import com.modamod.tinturas.TinturasBlockEntity.Categoria;
import net.minecraft.util.StringIdentifiable;

import java.util.List;

/**
 * A qué región anatómica se restringe una capa de color de Tinturas
 * (2026-09-27, "reusar los casilleros de la modeladora para pintar
 * mangas, borde de abajo, cuello etc"). {@link #TODO} es toda la prenda
 * — el comportamiento de siempre, sin recorte — el resto recorta la capa
 * a una banda de filas de una {@link Parte}, mismo cálculo de fila→pixel
 * que ya usa {@code ClothingTextureCache#perforarRed} para el refuerzo de
 * borde de la red.
 */
public enum RegionPintura implements StringIdentifiable {
    TODO("todo"),
    CUELLO("cuello"),
    MANGA_IZQ("manga_izq"), MANGA_DER("manga_der"),
    BORDE_INFERIOR("borde_inferior"),
    SUP_IZQ("sup_izq"), SUP_DER("sup_der"),
    INF_IZQ("inf_izq"), INF_DER("inf_der"),
    // 2026-09-27, capas por cuadradito: el cuadradito del medio de la
    // remera (MAT3) pinta el cuerpo entre cuello y borde, y el Tiro del
    // pantalón pinta la cintura (banda de torso + arranque de las piernas).
    PECHO("pecho"), CINTURA("cintura"),
    // La capa (2026-09-29, "forro aparte"): exterior, forro y detalles
    // (capucha + cuello alto), cada uno con su cuadradito en Tintes. Rects
    // propios, no salen de una Parte (ver render.CapaMalla).
    CAPA_EXTERIOR("capa_exterior"), CAPA_FORRO("capa_forro"), CAPA_DETALLES("capa_detalles"),
    // Las solapas del Top (2026-10-08, "se puedan tintar las solapas por su propio lado"): SOLAPAS es lo que elige el
    // jugador en Tintes; al resolver las capas de una prenda se vuelve la variante de ESE tipo de solapa y con o sin
    // frente abierto (RegionResolver#capasTinte), que son las que de verdad recortan (ver mascaraSolapa). Nuevos al final.
    SOLAPAS("solapas"),
    SOLAPA_PICO("solapa_pico"), SOLAPA_REDONDA("solapa_redonda"), SOLAPA_CHAL("solapa_chal"),
    SOLAPA_PICO_ABIERTA("solapa_pico_abierta"), SOLAPA_REDONDA_ABIERTA("solapa_redonda_abierta"),
    SOLAPA_CHAL_ABIERTA("solapa_chal_abierta"),
    // Las puntas y el aro del cuello de camisa (2026-10-11, "que se les pueda cambiar el color pero que vayan tambien con el
    // de la prenda" → "juntos"): se pintan con la zona Solapas de Tintes. Nuevo al final.
    SOLAPA_CAMISA("solapa_camisa"),
    // El delantal (2026-10-11): peto (las 8 primeras filas del paño) y falda (el resto), sobre la tira del torso de su tela.
    DELANTAL_PETO("delantal_peto"), DELANTAL_FALDA("delantal_falda"),
    // Las 3 zonas de un accesorio de cajas (2026-10-15, "aplicar patrones a sombrero calzado y cintos" en Tintes): sombrero
    // (ala, copa, cinta), banda (banda, borde, herraje) y calzado (zonas 1-3 el pie derecho, 4-6 el izquierdo). No son
    // rects de la skin: las lee render.ZonaTextura sobre la textura de cada zona. Nuevos al final.
    ZONA_1("zona_1"), ZONA_2("zona_2"), ZONA_3("zona_3"), ZONA_4("zona_4"), ZONA_5("zona_5"), ZONA_6("zona_6"),
    // Una pierna o un brazo entero (rediseño, "que se pueda aplicar a la media derecha o izquierda entera"): las dos
    // mitades de SUP/INF juntas. Nuevos al final.
    LADO_IZQ("lado_izq"), LADO_DER("lado_der"),
    // El ribete de piel del frente de la chaqueta (2026-11-04): solapa de tipo PIEL, cerrada y abierta. Nuevos al final.
    SOLAPA_PIEL("solapa_piel"), SOLAPA_PIEL_ABIERTA("solapa_piel_abierta"),
    // Los puños de la remera (2026-11-04, "pintar solo el ruedo ensanchado de la manga"): las últimas 3 filas de cada manga, sea
    // cual sea su largo. Nuevo al final.
    PUNOS("punos"),
    /** El ruedo de piel de la pollera: la última fila de la tira de tela (la franja aparte, 2026-11-04). */
    RUEDO("ruedo"),
    CAPUCHA("capucha"),
    // TODO y PECHO de las remeras viejas también pintaban su capucha.
    REMERA_SIN_CAPUCHA("remera_sin_capucha"), PECHO_SIN_CAPUCHA("pecho_sin_capucha");

    public final String clave;

    RegionPintura(String clave) {
        this.clave = clave;
    }

    @Override
    public String asString() {
        return clave;
    }

    public String traduccion() {
        return "modamod.region_pintura." + enAtlasRemera().clave;
    }

    public RegionPintura enAtlasRemera() {
        return switch (this) {
            case REMERA_SIN_CAPUCHA -> TODO;
            case PECHO_SIN_CAPUCHA -> PECHO;
            default -> this;
        };
    }

    /** Filas (de las 12 de la caja) que ocupa el cuello/borde inferior — aproximado, ajustable a ojo jugando. */
    private static final int FILAS_CUELLO = 2;
    private static final int FILAS_BORDE = 2;
    /** Filas del puño de la manga (el ruedo ensanchado de campana abre las últimas 3). */
    private static final int FILAS_PUNO = 3;

    /** Filas del frente donde puede caer una solapa (la más larga, el chal, baja 9). */
    private static final int FILAS_SOLAPA = 12;

    /** Filas de frente/espalda donde puede caer el recorte del escote (la V baja hasta acá). */
    private static final int FILAS_ESCOTE = 6;

    /** El Cuello además de sus rects necesita la máscara del borde del escote (depende del molde de cuello de la prenda). */
    public boolean requiereBordeCuello() {
        return this == CUELLO;
    }

    /** ¿Es una de las variantes de solapa con tipo (las que recortan con {@code mascaraSolapa})? */
    public boolean esSolapaConTipo() {
        return switch (this) {
            case SOLAPA_PICO, SOLAPA_REDONDA, SOLAPA_CHAL, SOLAPA_PICO_ABIERTA, SOLAPA_REDONDA_ABIERTA, SOLAPA_CHAL_ABIERTA,
                 SOLAPA_PIEL, SOLAPA_PIEL_ABIERTA, SOLAPA_CAMISA -> true;
            default -> false;
        };
    }

    /** El tipo de solapa de una variante con tipo, o null. */
    public com.modamod.item.ChaquetaSolapa solapa() {
        return switch (this) {
            case SOLAPA_PICO, SOLAPA_PICO_ABIERTA -> com.modamod.item.ChaquetaSolapa.PICO;
            case SOLAPA_REDONDA, SOLAPA_REDONDA_ABIERTA -> com.modamod.item.ChaquetaSolapa.REDONDA;
            case SOLAPA_CHAL, SOLAPA_CHAL_ABIERTA -> com.modamod.item.ChaquetaSolapa.CHAL;
            case SOLAPA_PIEL, SOLAPA_PIEL_ABIERTA -> com.modamod.item.ChaquetaSolapa.PIEL;
            default -> null;
        };
    }

    /** ¿Con el frente abierto? (la solapa se pega al borde de la apertura, 1 px del centro). */
    public boolean solapaAbierta() {
        return this == SOLAPA_PICO_ABIERTA || this == SOLAPA_REDONDA_ABIERTA || this == SOLAPA_CHAL_ABIERTA || this == SOLAPA_PIEL_ABIERTA;
    }

    /** La variante de esta región para una prenda con ese tipo de solapa y frente; null si no tiene solapas. */
    public RegionPintura paraSolapa(com.modamod.item.ChaquetaSolapa tipo, boolean abierta) {
        if (this != SOLAPAS) return this;
        return switch (tipo) {
            case PICO -> abierta ? SOLAPA_PICO_ABIERTA : SOLAPA_PICO;
            case REDONDA -> abierta ? SOLAPA_REDONDA_ABIERTA : SOLAPA_REDONDA;
            case CHAL -> abierta ? SOLAPA_CHAL_ABIERTA : SOLAPA_CHAL;
            case PIEL -> abierta ? SOLAPA_PIEL_ABIERTA : SOLAPA_PIEL;
            case NINGUNA -> null;
        };
    }

    /** Filas de TORSO que cubre la cintura del pantalón — alcanza para el tiro más alto. */
    private static final int FILAS_CINTURA = 6;
    /** Filas de arranque de pierna que suma la cintura, para que se vea aunque el tiro sea bajo. */
    private static final int FILAS_CINTURA_PIERNA = 2;

    /**
     * La {@link Parte} real a recortar — depende de la categoría porque
     * SUP_ / INF_ significan "pierna" en pantalón/medias pero "brazo" en
     * calientabrazos (mismo eje de anclaje, Parte distinta).
     */
    public Parte parte(Categoria cat) {
        return switch (this) {
            case TODO, CAPUCHA, REMERA_SIN_CAPUCHA, CAPA_EXTERIOR, CAPA_FORRO, CAPA_DETALLES, DELANTAL_PETO, DELANTAL_FALDA,
                 ZONA_1, ZONA_2, ZONA_3, ZONA_4, ZONA_5, ZONA_6 -> null;
            case CUELLO, BORDE_INFERIOR, PECHO, PECHO_SIN_CAPUCHA, CINTURA, RUEDO, SOLAPAS, SOLAPA_PICO, SOLAPA_REDONDA, SOLAPA_CHAL,
                 SOLAPA_PICO_ABIERTA, SOLAPA_REDONDA_ABIERTA, SOLAPA_CHAL_ABIERTA, SOLAPA_PIEL, SOLAPA_PIEL_ABIERTA, SOLAPA_CAMISA -> Parte.TORSO;
            case MANGA_IZQ, PUNOS -> Parte.BRAZO_IZQ;
            case MANGA_DER -> Parte.BRAZO_DER;
            case SUP_IZQ, INF_IZQ, LADO_IZQ -> cat == Categoria.CALIENTABRAZOS ? Parte.BRAZO_IZQ : Parte.PIERNA_IZQ;
            case SUP_DER, INF_DER, LADO_DER -> cat == Categoria.CALIENTABRAZOS ? Parte.BRAZO_DER : Parte.PIERNA_DER;
        };
    }

    /** El lado de las regiones de pierna/brazo con lado (SUP/INF/LADO _IZQ/_DER). */
    private Lado ladoPropio() {
        return name().endsWith("_IZQ") ? Lado.IZQUIERDA : Lado.DERECHA;
    }

    /**
     * Filas [desde,hasta) de las 12 de esa {@link Parte} que ocupa esta región, ajustadas al largo de la prenda
     * (2026-11-04, "el area se adapte al largo"): el borde de abajo es el borde de verdad de la prenda, no las filas 10-12, y
     * superior/inferior son las mitades de lo que queda con tela.
     *
     * @param torso     filas de torso con tela (12 si no se sabe)
     * @param visibles  filas [desde,hasta) con tela de una pierna/brazo según el lado, o null
     */
    private int[] filas(int torso, java.util.function.Function<Lado, int[]> visibles) {
        switch (this) {
            case BORDE_INFERIOR -> { return new int[]{Math.max(0, torso - FILAS_BORDE), torso}; }
            case PECHO -> { return new int[]{0, Math.max(0, torso - FILAS_BORDE)}; }
            case SUP_IZQ, SUP_DER, INF_IZQ, INF_DER -> {
                int[] v = visibles == null ? null : visibles.apply(ladoPropio());
                if (v != null && v[1] > v[0]) {
                    int medio = v[0] + (v[1] - v[0]) / 2;
                    return this == SUP_IZQ || this == SUP_DER ? new int[]{v[0], medio} : new int[]{medio, v[1]};
                }
            }
            default -> { }
        }
        return filas();
    }

    /** Filas [desde,hasta) de las 12 de esa {@link Parte} que ocupa esta región. */
    private int[] filas() {
        return switch (this) {
            case TODO, CAPUCHA, REMERA_SIN_CAPUCHA, MANGA_IZQ, MANGA_DER, CAPA_EXTERIOR, CAPA_FORRO, CAPA_DETALLES, DELANTAL_PETO, DELANTAL_FALDA,
                 ZONA_1, ZONA_2, ZONA_3, ZONA_4, ZONA_5, ZONA_6, LADO_IZQ, LADO_DER, PUNOS -> new int[]{0, 12};
            case CUELLO -> new int[]{0, FILAS_CUELLO};
            case BORDE_INFERIOR -> new int[]{12 - FILAS_BORDE, 12};
            case SUP_IZQ, SUP_DER -> new int[]{0, 6};
            case INF_IZQ, INF_DER -> new int[]{6, 12};
            // Desde la fila 0: el Cuello ya no es una banda de filas sino el
            // borde del escote (se pinta encima, ver requiereBordeCuello).
            case PECHO, PECHO_SIN_CAPUCHA -> new int[]{0, 12 - FILAS_BORDE};
            case SOLAPAS, SOLAPA_PICO, SOLAPA_REDONDA, SOLAPA_CHAL, SOLAPA_PICO_ABIERTA, SOLAPA_REDONDA_ABIERTA,
                 SOLAPA_CHAL_ABIERTA, SOLAPA_PIEL, SOLAPA_PIEL_ABIERTA, SOLAPA_CAMISA -> new int[]{0, FILAS_SOLAPA};
            case CINTURA -> new int[]{12 - FILAS_CINTURA, 12};
            case RUEDO -> new int[]{11, 12};
        };
    }

    /**
     * Rects reales de píxeles del atlas para esta región, a la escala
     * dada — {@code null} si es {@link #TODO} (sin recorte). Manga usa
     * el desdoblado COMPLETO del brazo (tapas incluidas, no hay más
     * subdivisión pedida); cuello/borde/sup/inf recortan solo la banda de
     * caras (der+frente+izq+atrás juntas) a las filas que les tocan.
     */
    public List<CajaSkin.Rect> rects(Categoria cat, int escala) {
        return rects(cat, escala, 12, null);
    }

    /** Como {@link #rects(Categoria, int)}, con las regiones adaptadas al largo de la prenda (ver {@link #filas(int, java.util.function.Function)}). */
    public List<CajaSkin.Rect> rects(Categoria cat, int escala, int torso, java.util.function.Function<Lado, int[]> visibles) {
        if (this == CAPUCHA) return List.of(); // Su textura es independiente del atlas corporal.
        RegionPintura regionAtlas = enAtlasRemera();
        if (regionAtlas != this) return regionAtlas.rects(cat, escala, torso, visibles);
        // Capa: en px de la textura de 64 (cuboide 10x16x1 en uv 0,0 y
        // detalles 12x8x2 en uv 24,0). Exterior = cara del frente + la tapa
        // de arriba y el canto derecho; forro = cara de atrás + tapa de abajo
        // y canto izquierdo.
        switch (this) {
            case CAPA_EXTERIOR -> {
                return List.of(new CajaSkin.Rect(0, escala, 11 * escala, 17 * escala),
                        new CajaSkin.Rect(escala, 0, 11 * escala, escala));
            }
            case CAPA_FORRO -> {
                return List.of(new CajaSkin.Rect(11 * escala, escala, 22 * escala, 17 * escala),
                        new CajaSkin.Rect(11 * escala, 0, 21 * escala, escala));
            }
            case CAPA_DETALLES -> {
                return List.of(new CajaSkin.Rect(24 * escala, 0, 52 * escala, 10 * escala));
            }
            // Delantal: la tira del torso (u 16..40) de v 20 a 28 (peto) y de 28 a 44 (falda).
            case DELANTAL_PETO -> {
                return List.of(new CajaSkin.Rect(16 * escala, 16 * escala, 40 * escala, 28 * escala));
            }
            case DELANTAL_FALDA -> {
                return List.of(new CajaSkin.Rect(16 * escala, 28 * escala, 40 * escala, 44 * escala));
            }
            default -> { }
        }
        Parte parte = parte(cat);
        if (parte == null) return null;
        CajaSkin caja = LayoutSkin.base(parte, false).escalada(escala);
        if (this == MANGA_IZQ || this == MANGA_DER || this == LADO_IZQ || this == LADO_DER) {
            return List.of(caja.todo());
        }
        List<CajaSkin.Rect> rects = new java.util.ArrayList<>(4);
        if (this == SOLAPAS || esSolapaConTipo()) {
            // Solo la cara de adelante: las solapas viven ahí (la máscara fina la arma mascaraSolapa).
            CajaSkin.Rect frente = caja.frente();
            rects.add(new CajaSkin.Rect(frente.x0(), frente.y0(), frente.x1(), frente.y0() + FILAS_SOLAPA * escala));
            return rects;
        }
        if (this == CUELLO) {
            // Zona CANDIDATA: la tapa de arriba y las primeras filas del
            // frente y la espalda (donde vive el recorte del escote, redondo
            // o en V). El borde de verdad lo recorta después la máscara de
            // ClothingTextureCache#mascaraBordeCuello, que sigue el alfa real
            // del molde de cuello (2026-09-28, "cuello es solo el borde del
            // cuello segun el patron").
            rects.add(caja.arriba());
            CajaSkin.Rect frente = caja.frente(), atras = caja.atras();
            rects.add(new CajaSkin.Rect(frente.x0(), frente.y0(), frente.x1(), frente.y0() + FILAS_ESCOTE * escala));
            rects.add(new CajaSkin.Rect(atras.x0(), atras.y0(), atras.x1(), atras.y0() + FILAS_ESCOTE * escala));
            return rects;
        }
        if (this == PUNOS) {
            // Las últimas 3 filas de cada manga con tela (y la tapa de abajo del puño si llega hasta el final).
            for (Lado lado : new Lado[]{Lado.IZQUIERDA, Lado.DERECHA}) {
                int[] v = visibles == null ? null : visibles.apply(lado);
                int hasta = v == null ? 12 : v[1];
                if (hasta <= 0) continue;
                CajaSkin cajaBrazo = LayoutSkin.base(lado == Lado.IZQUIERDA ? Parte.BRAZO_IZQ : Parte.BRAZO_DER, false).escalada(escala);
                rects.add(banda(cajaBrazo, new int[]{Math.max(0, hasta - FILAS_PUNO), hasta}, escala));
                if (hasta >= 12) rects.add(cajaBrazo.abajo());
            }
            return rects;
        }
        int[] filas = filas(torso, visibles);
        rects.add(banda(caja, filas, escala));
        // Tapas (2026-09-28, "la parte de arriba de la remera no se esta
        // pintando"): la de arriba del torso va con el Pecho (los hombros de
        // verdad son la tapa de cada brazo, que ya es de la Manga); la de
        // abajo con el Borde inferior. En pierna/brazo, la de abajo (planta,
        // puño) va con Inferior y la de arriba con Superior.
        switch (this) {
            case PECHO, SUP_IZQ, SUP_DER -> { if (filas[0] == 0) rects.add(caja.arriba()); }
            case BORDE_INFERIOR, INF_IZQ, INF_DER -> { if (filas[1] >= 12) rects.add(caja.abajo()); }
            default -> { }
        }
        if (this == CINTURA) {
            for (Parte pierna : new Parte[]{Parte.PIERNA_IZQ, Parte.PIERNA_DER}) {
                rects.add(banda(LayoutSkin.base(pierna, false).escalada(escala),
                        new int[]{0, FILAS_CINTURA_PIERNA}, escala));
            }
        }
        return rects;
    }

    /** La banda de caras (der+frente+izq+atrás) de {@code caja} recortada a las filas [desde,hasta). */
    private static CajaSkin.Rect banda(CajaSkin caja, int[] filas, int escala) {
        CajaSkin.Rect caras = caja.caras();
        return new CajaSkin.Rect(caras.x0(), caras.y0() + filas[0] * escala, caras.x1(), caras.y0() + filas[1] * escala);
    }
}
