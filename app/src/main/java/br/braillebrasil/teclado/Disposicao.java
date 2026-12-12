/*
 * Copyright (C) 2016 The Soft Braille Keyboard Authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modificado em 2026 por Lucas Antonio Ferreira de Oliveira para o
 * BrailleBrasil: une o Pad e o VerticalPad do Soft Braille Keyboard (Daniel
 * Dalton; versão de Prateek Kumar) e deixa só a disposição da tela virada
 * para fora, com seis pontos. Este arquivo é distribuído como parte do
 * BrailleBrasil, que como um todo está sob a GNU General Public License,
 * versão 3 ou posterior.
 *
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-or-later
 */

package br.braillebrasil.teclado;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;

import android.content.Context;
import android.util.TypedValue;

/**
 * Os seis pontos na tela virada para fora: duas colunas, a da mão esquerda
 * (pontos 1, 2 e 3, de cima para baixo) e a da direita (4, 5 e 6). As
 * coordenadas são as do teclado deitado, já fixo ao aparelho.
 */
final class Disposicao {
    static final int PONTOS = 6;
    private static final int PONTO_QUATRO = 3;
    private static final int LIMIAR_DESLIZE_DP = 50;
    // Abaixo disto o dedo está parado; entre isto e o limiar do deslize, o
    // dedo ainda pode estar começando a deslizar.
    private static final int LIMIAR_PARADO_DP = 20;
    private static final int LARGURA_COLUNA_DP = 120; // 2/3 de polegada
    private static final int DISTANCIA_HORIZONTAL_DP = 120;
    private static final int DISTANCIA_VERTICAL_DP = 80;

    enum Coluna {
        ESQUERDA, DIREITA
    }

    private final List<Toque> teclas = new ArrayList<Toque>(PONTOS);
    private final XY[] diferencas = new XY[PONTOS];
    private final int limiarDeslize;
    private final int limiarParado;

    private static final Comparator<Toque> POR_X = new Comparator<Toque>() {
        @Override
        public int compare(Toque a, Toque b) {
            return a.x - b.x;
        }
    };

    private static final Comparator<Toque> POR_Y = new Comparator<Toque>() {
        @Override
        public int compare(Toque a, Toque b) {
            return a.y - b.y;
        }
    };

    private Disposicao(Context context, List<Toque> ordenadas) {
        limiarDeslize = dp(context, LIMIAR_DESLIZE_DP);
        limiarParado = dp(context, LIMIAR_PARADO_DP);
        teclas.addAll(ordenadas);
    }

    static int dp(Context context, int valor) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                valor, context.getResources().getDisplayMetrics());
    }

    /** A disposição padrão para um teclado deitado de largura x altura. */
    static Disposicao padrao(Context context, int largura, int altura) {
        int centro = largura / 2;
        int dx = Math.min(largura / 5, dp(context, DISTANCIA_HORIZONTAL_DP));
        int dy = Math.min(altura / 4, dp(context, DISTANCIA_VERTICAL_DP));
        Toque[] t = new Toque[PONTOS];
        for (int i = 0; i < PONTOS; i++) {
            int y = dy * (i % 3 + 1);
            // A tela está virada para fora: a mão esquerda fica do lado
            // direito da tela.
            int x = i < 3 ? centro + dx : centro - dx;
            t[i] = new Toque(-1, x, y);
        }
        List<Toque> l = new ArrayList<Toque>();
        Collections.addAll(l, t);
        return new Disposicao(context, l);
    }

    /**
     * A disposição a partir de seis dedos pousados: ordena-os em duas
     * colunas. Lança IllegalArgumentException se não formarem duas colunas.
     */
    static Disposicao dosDedos(Context context, Toque[] dedos) {
        List<Toque> lista = new ArrayList<Toque>();
        Collections.addAll(lista, dedos);
        int margem = dp(context, LARGURA_COLUNA_DP);
        int esquerda = Collections.max(lista, POR_X).x;
        int direita = Collections.min(lista, POR_X).x;
        List<Toque> colEsq = new ArrayList<Toque>();
        List<Toque> colDir = new ArrayList<Toque>();
        for (Toque t : lista) {
            if (Math.abs(esquerda - t.x) < margem) {
                colEsq.add(t);
            } else if (Math.abs(direita - t.x) < margem) {
                colDir.add(t);
            } else {
                throw new IllegalArgumentException("Os dedos não formam duas colunas");
            }
        }
        if (colEsq.size() != 3 || colDir.size() != 3) {
            throw new IllegalArgumentException("Os dedos não formam duas colunas");
        }
        Collections.sort(colEsq, POR_Y);
        Collections.sort(colDir, POR_Y);
        List<Toque> ordem = new ArrayList<Toque>(colEsq);
        ordem.addAll(colDir);
        return new Disposicao(context, ordem);
    }

    List<Toque> teclas() {
        return teclas;
    }

    private static Coluna coluna(int tecla) {
        return tecla < PONTO_QUATRO ? Coluna.ESQUERDA : Coluna.DIREITA;
    }

    /**
     * Associa cada toque ao ponto mais próximo da sua coluna. Devolve os
     * toques ordenados por ponto: o índice 0 é o ponto 1. Com aprender, guarda
     * onde os dedos pousaram para aproximar as teclas deles no fim do toque
     * (ajustarTeclas); deve ser feito uma vez só por toque.
     */
    Toque[] pontosDosToques(Toque[] toques, boolean aprender) {
        int[] media = mediaDasColunas();
        List<Toque> lista = new ArrayList<Toque>();
        for (Toque t : toques) {
            if (t != null) {
                lista.add(t);
            }
        }
        Toque[] saida = new Toque[toques.length];
        int guarda = 0;
        while (lista.size() > 0 && guarda++ < 64) {
            associa(media, lista, saida);
        }
        if (aprender) {
            for (int i = 0; i < PONTOS; i++) {
                diferencas[i] = saida[i] == null ? null
                        : teclas.get(i).atualizacao(saida[i].x, saida[i].y);
            }
        }
        return saida;
    }

    /** O dedo quase não saiu do lugar: conta como segurado, não como deslize indeciso. */
    boolean parado(Toque t) {
        return t.deslocamento() < limiarParado;
    }

    private void associa(int[] media, List<Toque> lista, Toque[] saida) {
        Toque t = lista.remove(0);
        int lado = Math.abs(t.x - media[0]) <= Math.abs(t.x - media[1]) ? 0 : 1;
        int melhor = -1;
        int melhorDistancia = Integer.MAX_VALUE;
        for (int i = 0; i < PONTOS; i++) {
            int j = coluna(i) == Coluna.ESQUERDA ? 0 : 1;
            if (j == lado) {
                int d = distancia(i, t);
                if (d < melhorDistancia) {
                    if (saida[i] != null) {
                        if (d < distancia(i, saida[i])) {
                            lista.add(saida[i]);
                            saida[i] = null;
                        } else {
                            continue;
                        }
                    }
                    melhorDistancia = d;
                    melhor = i;
                }
            }
        }
        if (melhor >= 0) {
            saida[melhor] = t;
        }
    }

    private int distancia(int tecla, Toque t) {
        double h = Math.pow(t.x - teclas.get(tecla).x, 2);
        double v = Math.pow(t.y - teclas.get(tecla).y, 2);
        return (int) Math.sqrt(h + v);
    }

    private int[] mediaDasColunas() {
        int[] total = { 0, 0 };
        for (int i = 0; i < teclas.size(); i++) {
            int j = coluna(i) == Coluna.ESQUERDA ? 0 : 1;
            total[j] += teclas.get(i).x;
        }
        total[0] /= (teclas.size() / 2);
        total[1] /= (teclas.size() / 2);
        return total;
    }

    /** Aproxima as teclas de onde os dedos andam tocando. */
    void ajustarTeclas() {
        XY[] nova = { new XY(0, 0), new XY(0, 0) };
        int[] conta = { 0, 0 };
        for (int i = 0; i < diferencas.length; i++) {
            int j = coluna(i) == Coluna.ESQUERDA ? 0 : 1;
            if (diferencas[i] != null) {
                conta[j]++;
                nova[j].x += diferencas[i].x;
                nova[j].y += diferencas[i].y;
                diferencas[i] = null;
            }
        }
        for (int j = 0; j < 2; j++) {
            if (conta[j] > 0) {
                nova[j].x /= conta[j];
                nova[j].y /= conta[j];
            }
        }
        for (int i = 0; i < teclas.size(); i++) {
            teclas.get(i).desloca(nova[coluna(i) == Coluna.ESQUERDA ? 0 : 1]);
        }
    }

    /** A direção de cada ponto num gesto (Toque.NADA, ESQUERDA...), 0 se não tocado. */
    byte[] direcoes(Toque[] pontos) {
        byte[] d = new byte[pontos.length];
        for (int i = 0; i < pontos.length; i++) {
            if (pontos[i] != null) {
                d[i] = pontos[i].direcao(limiarDeslize);
            }
        }
        return d;
    }

    // ------------------------------------------------------------------

    /** Um dedo: onde pousou e onde está agora. */
    static final class Toque {
        static final byte NADA = 7;
        static final byte ESQUERDA = 1;
        static final byte DIREITA = 2;
        static final byte BAIXO = 3;
        static final byte CIMA = 4;
        private static final int HISTORICO = 5;

        final int id;
        int x;
        int y;
        private int x2;
        private int y2;
        private final Queue<XY> historico = new LinkedList<XY>();

        Toque(int id, int x, int y) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.x2 = x;
            this.y2 = y;
            historico.add(new XY(x, y));
        }

        int x2() {
            return x2;
        }

        int y2() {
            return y2;
        }

        void moveu(int x, int y) {
            x2 = x;
            y2 = y;
        }

        /** Quanto o dedo andou desde que pousou. */
        int deslocamento() {
            return (int) Math.hypot(x2 - x, y2 - y);
        }

        /**
         * Do ponto de vista de quem segura o aparelho com a tela virada para
         * fora: deslizar para a direita é ir em direção à mão direita.
         */
        byte direcao(int limiar) {
            int dx = x - x2;
            int dy = y - y2;
            if (Math.abs(dx) > Math.abs(dy)) {
                if (dx > limiar) {
                    return DIREITA;
                } else if (dx < -limiar) {
                    return ESQUERDA;
                }
            } else {
                if (dy > limiar) {
                    return CIMA;
                } else if (dy < -limiar) {
                    return BAIXO;
                }
            }
            return NADA;
        }

        XY atualizacao(int nx, int ny) {
            if (historico.size() >= HISTORICO) {
                historico.poll();
            }
            historico.add(new XY(nx, ny));
            double total = 0, i = Math.pow(2d, historico.size()), sx = 0, sy = 0;
            for (XY item : historico) {
                i /= 2;
                sx += (1 / i) * item.x;
                sy += (1 / i) * item.y;
                total += 1 / i;
            }
            return new XY((int) (sx / total) - x, (int) (sy / total) - y);
        }

        void desloca(XY d) {
            x += d.x;
            y += d.y;
        }
    }

    static final class XY {
        int x;
        int y;

        XY(int x, int y) {
            this.x = x;
            this.y = y;
        }
    }
}
