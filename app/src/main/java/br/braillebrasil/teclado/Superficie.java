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
 * BrailleBrasil: deriva do BrailleView do Soft Braille Keyboard (Daniel
 * Dalton; versão de Prateek Kumar). Ficaram só a tela preta, a disposição da
 * tela virada para fora presa ao aparelho, a calibração e os gestos
 * clássicos; a calibração descobre sozinha se o aparelho está de cabeça para
 * baixo. Os deslizes são decididos quando o primeiro dedo sai da tela, como
 * na versão 1.5.0 do Soft Braille Keyboard, mas com a posição de todos os
 * dedos; o "segura e desliza" se repete sem soltar o ponto segurado. Este arquivo é distribuído como parte do BrailleBrasil, que como um
 * todo está sob a GNU General Public License, versão 3 ou posterior.
 *
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-or-later
 */

package br.braillebrasil.teclado;

import java.util.ArrayList;
import java.util.List;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Point;
import android.os.SystemClock;
import android.view.Display;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;

/**
 * A superfície preta onde se digita. Recebe os dedos, transforma em células
 * e gestos e entrega ao Ouvinte.
 */
final class Superficie extends View {

    interface Ouvinte {
        void celula(int pontos);

        void gesto(Gesto gesto);

        void gestoDesconhecido();

        void calibrandoSegundaMao();

        void calibrado(boolean invertido);

        void erroCalibracao();

        void toqueTomadoPeloSistema();

        /** Tempos do toque que acabou: dedos, maior atraso de entrega, duração, fim. */
        void medida(int dedos, long atrasoMaximo, long duracao, long fimDoToque);

        /** Chegaram toques de exploração: o leitor de tela pegou os dedos. */
        void exploracao(boolean entrou);

        /** Um toque terminou (para reafirmar a região de passagem). */
        void fimDoToque();
    }

    private static final long TEMPO_CALIBRACAO = 1200;
    private static final int DEDOS_SISTEMA = 3;
    private static final int MAX_DEDOS = 10;

    // O que fazer com o toque, decidido em classificar().
    private static final int NENHUM = 0;
    private static final int ESPERAR = 1;
    private static final int CELULA = 2;
    private static final int GESTO = 3;
    private static final int DESCONHECIDO = 4;

    private static final class Decisao {
        final int tipo;
        final Gesto gesto;
        final int celula;
        /** No "segura e desliza", o dedo (id do ponteiro) que ficou segurando; senão -1. */
        final int seguradoId;

        Decisao(int tipo, Gesto gesto, int celula, int seguradoId) {
            this.tipo = tipo;
            this.gesto = gesto;
            this.celula = celula;
            this.seguradoId = seguradoId;
        }
    }

    private final Ouvinte ouvinte;
    private final Preferencias prefs;
    private final List<Disposicao.Toque> primeiraMao = new ArrayList<Disposicao.Toque>();
    private final Point tamanhoReal = new Point();
    private final int[] p = new int[2];

    private Disposicao disposicao;
    // Todos os dedos do toque atual, inclusive os que já saíram (a célula é a
    // união deles). naTela diz quais ainda estão encostados.
    private Disposicao.Toque[] dedos = new Disposicao.Toque[MAX_DEDOS];
    private final boolean[] naTela = new boolean[MAX_DEDOS];
    private long tempoCalibracao;
    // O toque já virou gesto ou calibração: o resto dele é ignorado.
    private boolean tratado;
    private boolean calibrou;
    // Num "segura e desliza", o dedo que continua segurando: cada novo dedo
    // que desliza e sai repete um gesto com ele.
    private int seguradoId = -1;
    private boolean avisouSistema;
    private int largura;
    private int altura;
    // A rotação da tela e a inversão valem para o toque inteiro.
    private int rotacaoDoToque;
    private boolean invertidoDoToque;
    // Medição do toque atual.
    private long inicioDoToque;
    private long atrasoMaximo;
    private int dedosMaximo;

    Superficie(Context context, Ouvinte ouvinte) {
        super(context);
        this.ouvinte = ouvinte;
        this.prefs = new Preferencias(context);
        setBackgroundColor(Color.BLACK);
        // A tela do teclado não existe para o leitor de tela: nada a anunciar
        // nem a focar. O teclado fala por conta própria.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setFocusable(false);
    }

    /** Começa de novo: esquece toques pela metade e relê a calibração. */
    void reiniciar() {
        avisouSistema = false;
        limpar();
        primeiraMao.clear();
        if (getWidth() > 0) {
            carregar(getWidth(), getHeight());
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        carregar(w, h);
    }

    private void carregar(int w, int h) {
        largura = Math.max(w, h);
        altura = Math.min(w, h);
        disposicao = prefs.disposicao(getContext(), largura, altura);
        if (disposicao == null) {
            disposicao = Disposicao.padrao(getContext(), largura, altura);
        }
    }

    @Override
    public boolean onHoverEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_HOVER_ENTER) {
            ouvinte.exploracao(true);
        }
        return super.onHoverEvent(e);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (disposicao == null) {
            carregar(getWidth(), getHeight());
        }
        int acao = e.getActionMasked();
        int indice = e.getActionIndex();
        if (acao == MotionEvent.ACTION_DOWN) {
            // Uma vez por toque, e não a cada movimento de cada dedo.
            rotacaoDoToque = rotacao();
            invertidoDoToque = prefs.invertido();
        }
        if (acao != MotionEvent.ACTION_MOVE) {
            // Quanto tempo o toque levou para chegar ao teclado.
            long atraso = SystemClock.uptimeMillis() - e.getEventTime();
            if (acao == MotionEvent.ACTION_DOWN) {
                inicioDoToque = e.getDownTime();
                atrasoMaximo = atraso;
                dedosMaximo = 1;
            } else {
                atrasoMaximo = Math.max(atrasoMaximo, atraso);
                dedosMaximo = Math.max(dedosMaximo, e.getPointerCount());
            }
        }
        int id = e.getPointerId(indice);
        p[0] = (int) e.getX(indice);
        p[1] = (int) e.getY(indice);
        paraTeclado(p);
        switch (acao) {
        case MotionEvent.ACTION_DOWN:
        case MotionEvent.ACTION_POINTER_DOWN:
            if (tempoCalibracao == 0) {
                tempoCalibracao = System.currentTimeMillis() + TEMPO_CALIBRACAO;
            }
            if (id < MAX_DEDOS) {
                dedos[id] = new Disposicao.Toque(id, p[0], p[1]);
                naTela[id] = true;
            }
            break;
        case MotionEvent.ACTION_MOVE:
            for (int i = 0; i < e.getPointerCount(); i++) {
                int pid = e.getPointerId(i);
                p[0] = (int) e.getX(i);
                p[1] = (int) e.getY(i);
                paraTeclado(p);
                if (pid < MAX_DEDOS && dedos[pid] != null) {
                    dedos[pid].moveu(p[0], p[1]);
                }
            }
            break;
        case MotionEvent.ACTION_POINTER_UP:
            if (id < MAX_DEDOS) {
                if (dedos[id] != null) {
                    dedos[id].moveu(p[0], p[1]);
                }
                naTela[id] = false;
            }
            if (!tratado && calibrar()) {
                tratado = true;
                calibrou = true;
            } else if (!calibrou && id < MAX_DEDOS) {
                dedoSaiu(id);
            }
            break;
        case MotionEvent.ACTION_UP:
            if (id < MAX_DEDOS && dedos[id] != null) {
                dedos[id].moveu(p[0], p[1]);
            }
            ouvinte.medida(dedosMaximo, atrasoMaximo, e.getEventTime() - inicioDoToque,
                    e.getEventTime());
            if (!calibrou && contar(dedos) > 0) {
                terminar();
            }
            if (disposicao != null) {
                disposicao.ajustarTeclas();
            }
            limpar();
            ouvinte.fimDoToque();
            break;
        case MotionEvent.ACTION_CANCEL:
            // O sistema tomou o toque, por exemplo num gesto de captura de
            // tela com três dedos.
            if (e.getPointerCount() >= DEDOS_SISTEMA && !avisouSistema) {
                avisouSistema = true;
                ouvinte.toqueTomadoPeloSistema();
            }
            limpar();
            primeiraMao.clear();
            ouvinte.fimDoToque();
            break;
        default:
        }
        return true;
    }

    // Um dedo saiu e outros continuam na tela. Se o deslize já está claro,
    // o gesto é feito agora, sem esperar o último dedo sair.
    private void dedoSaiu(int id) {
        if (seguradoId != -1) {
            repetir(id);
            return;
        }
        if (tratado) {
            return;
        }
        Decisao d = classificar(disposicao.pontosDosToques(dedos, false), false);
        if (d.tipo != GESTO) {
            return; // ainda não dá para saber: decide quando outro dedo sair
        }
        tratado = true;
        ouvinte.gesto(d.gesto);
        if (d.seguradoId != -1 && d.seguradoId != id && naTela[d.seguradoId]) {
            // Saiu o dedo que deslizou e o outro continua segurando: outros
            // deslizes com ele repetem o gesto.
            seguradoId = d.seguradoId;
            dedos[id] = null;
        }
    }

    // Com um ponto segurado depois de um "segura e desliza": o dedo que
    // acabou de sair faz um novo gesto com o ponto segurado.
    private void repetir(int id) {
        Disposicao.Toque segurado = dedos[seguradoId];
        Disposicao.Toque dedo = dedos[id];
        if (id == seguradoId || segurado == null || dedo == null) {
            // Soltou o ponto segurado: acabou a repetição.
            seguradoId = -1;
            return;
        }
        Disposicao.Toque[] par = new Disposicao.Toque[MAX_DEDOS];
        par[0] = segurado;
        par[1] = dedo;
        Decisao d = classificar(disposicao.pontosDosToques(par, false), true);
        dedos[id] = null;
        if (d.tipo == GESTO && d.seguradoId == seguradoId) {
            ouvinte.gesto(d.gesto);
        } else if (d.tipo == GESTO || d.tipo == DESCONHECIDO) {
            ouvinte.gestoDesconhecido();
        }
        // Um toque sem deslizar, com o ponto segurado, não faz nada.
    }

    // O último dedo saiu: se nada foi feito ainda, é célula, gesto ou nada.
    private void terminar() {
        // Uma vez por toque: guarda onde os dedos pousaram para ajustar as teclas.
        Disposicao.Toque[] pontos = disposicao.pontosDosToques(dedos, true);
        if (tratado) {
            return;
        }
        Decisao d = classificar(pontos, true);
        switch (d.tipo) {
        case CELULA:
            ouvinte.celula(d.celula);
            break;
        case GESTO:
            ouvinte.gesto(d.gesto);
            break;
        case DESCONHECIDO:
            ouvinte.gestoDesconhecido();
            break;
        default:
        }
    }

    /**
     * Decide o que os dedos fizeram. Com fim, todos os dedos já saíram: um
     * dedo que não chegou a deslizar conta como segurado. Sem fim, ainda há
     * dedos na tela: um dedo que andou um pouco, mas não o bastante, pode
     * estar começando a deslizar, e então é preciso esperar.
     */
    private Decisao classificar(Disposicao.Toque[] pontos, boolean fim) {
        byte[] d = disposicao.direcoes(pontos);
        int tocados = 0, deslizando = 0, segurados = 0, indecisos = 0;
        int ponto = -1, segurado = -1;
        byte direcao = 0;
        boolean todosBaixo = true, todosCima = true, todosEsquerda = true, todosDireita = true;
        boolean soMaoDireita = true;
        for (int i = 0; i < Disposicao.PONTOS; i++) {
            if (pontos[i] == null) {
                continue;
            }
            tocados++;
            if (i < 3) {
                soMaoDireita = false;
            }
            if (d[i] == Disposicao.Toque.NADA) {
                if (fim || disposicao.parado(pontos[i])) {
                    segurados++;
                    segurado = i;
                } else {
                    indecisos++;
                }
            } else {
                deslizando++;
                ponto = i + 1;
                direcao = d[i];
                todosBaixo &= d[i] == Disposicao.Toque.BAIXO;
                todosCima &= d[i] == Disposicao.Toque.CIMA;
                todosEsquerda &= d[i] == Disposicao.Toque.ESQUERDA;
                todosDireita &= d[i] == Disposicao.Toque.DIREITA;
            }
        }
        if (tocados == 0) {
            return new Decisao(NENHUM, null, 0, -1);
        }
        if (deslizando == 0) {
            if (!fim) {
                return new Decisao(ESPERAR, null, 0, -1);
            }
            int celula = 0;
            for (int i = 0; i < Disposicao.PONTOS; i++) {
                if (pontos[i] != null) {
                    celula |= 1 << i;
                }
            }
            return new Decisao(CELULA, null, celula, -1);
        }
        // Dois dedos da mão direita indo juntos para a esquerda apagam a
        // palavra; para a direita, abrem linha nova. Vale para quaisquer dois
        // pontos da mão direita, mesmo que um deles tenha andado pouco ou
        // nada. Com um parado e o outro deslizando, segurar o parado e
        // deslizar de novo repete o gesto.
        if (tocados == 2 && soMaoDireita && (todosEsquerda || todosDireita)) {
            Gesto g = todosEsquerda ? Gesto.APAGAR_PALAVRA : Gesto.NOVA_LINHA;
            int parado = deslizando == 1 && segurados == 1 ? pontos[segurado].id : -1;
            return new Decisao(GESTO, g, 0, parado);
        }
        if (indecisos > 0) {
            return new Decisao(ESPERAR, null, 0, -1);
        }
        Gesto g = null;
        int seguradoId = -1;
        if (deslizando == 3 && segurados == 0 && todosBaixo) {
            g = Gesto.FECHAR;
        } else if (deslizando == 2 && segurados == 0 && todosCima) {
            g = Gesto.ENVIAR;
        } else if (deslizando == 1 && segurados == 0) {
            g = Gesto.deUmPonto(ponto, direcao);
        } else if (deslizando == 1 && segurados == 1) {
            g = Gesto.segurando(segurado + 1, ponto, direcao);
            if (g != null) {
                seguradoId = pontos[segurado].id;
            }
        }
        if (g != null) {
            return new Decisao(GESTO, g, 0, seguradoId);
        }
        return new Decisao(fim ? DESCONHECIDO : ESPERAR, null, 0, -1);
    }

    // Calibração: três dedos da mão esquerda parados, depois os da direita.
    private boolean calibrar() {
        if (tempoCalibracao > System.currentTimeMillis() || contar(dedos) != 3) {
            return false;
        }
        if (primeiraMao.size() != 3 && primeiraMao.size() != 0) {
            primeiraMao.clear();
            return false;
        }
        // Os dedos têm de estar parados.
        for (Disposicao.Toque t : dedos) {
            if (t != null && t.direcao(Disposicao.dp(getContext(), 50)) != Disposicao.Toque.NADA) {
                return false;
            }
        }
        if (primeiraMao.isEmpty()) {
            for (Disposicao.Toque t : dedos) {
                if (t != null) {
                    primeiraMao.add(new Disposicao.Toque(-1, t.x2(), t.y2()));
                }
            }
            ouvinte.calibrandoSegundaMao();
            return true;
        }
        boolean invertidoAntes = prefs.invertido();
        Disposicao.Toque[] seis = new Disposicao.Toque[6];
        int k = 0;
        for (Disposicao.Toque t : primeiraMao) {
            seis[k++] = desvira(new Disposicao.Toque(-1, t.x, t.y), invertidoAntes);
        }
        for (Disposicao.Toque t : dedos) {
            if (t != null && k < 6) {
                seis[k++] = desvira(new Disposicao.Toque(-1, t.x2(), t.y2()), invertidoAntes);
            }
        }
        primeiraMao.clear();
        // Com a tela virada para fora, a mão esquerda fica do lado de x
        // maior. Se ficou do lado de x menor, o aparelho está de cabeça para
        // baixo.
        int esq = (seis[0].x + seis[1].x + seis[2].x) / 3;
        int dir = (seis[3].x + seis[4].x + seis[5].x) / 3;
        boolean invertido = esq < dir;
        for (int i = 0; i < 6; i++) {
            seis[i] = desvira(seis[i], invertido);
        }
        try {
            Disposicao nova = Disposicao.dosDedos(getContext(), seis);
            disposicao = nova;
            prefs.salvarCalibracao(nova, largura, altura, invertido);
            ouvinte.calibrado(invertido);
        } catch (IllegalArgumentException ex) {
            ouvinte.erroCalibracao();
        }
        limpar();
        return true;
    }

    private Disposicao.Toque desvira(Disposicao.Toque t, boolean virar) {
        if (!virar) {
            return t;
        }
        return new Disposicao.Toque(-1, largura - t.x, altura - t.y);
    }

    private void limpar() {
        tempoCalibracao = 0;
        tratado = false;
        calibrou = false;
        seguradoId = -1;
        for (int i = 0; i < dedos.length; i++) {
            dedos[i] = null;
            naTela[i] = false;
        }
    }

    private static int contar(Disposicao.Toque[] t) {
        int n = 0;
        for (Disposicao.Toque x : t) {
            if (x != null) {
                n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------
    // Coordenadas: o teclado fica preso ao aparelho, deitado com o topo do
    // aparelho à esquerda, não importa para onde a tela gire. Se a
    // calibração viu o aparelho de cabeça para baixo, tudo gira 180 graus.

    private void paraTeclado(int[] q) {
        int w = getWidth();
        int h = getHeight();
        int x = q[0];
        int y = q[1];
        switch (rotacaoDoToque) {
        case Surface.ROTATION_0:
            q[0] = y;
            q[1] = w - x;
            break;
        case Surface.ROTATION_180:
            q[0] = h - y;
            q[1] = x;
            break;
        case Surface.ROTATION_270:
            q[0] = w - x;
            q[1] = h - y;
            break;
        default: // ROTATION_90 é a própria disposição do teclado.
        }
        if (invertidoDoToque) {
            q[0] = largura - q[0];
            q[1] = altura - q[1];
        }
    }

    // A rotação da tela a partir do retrato natural do aparelho.
    private int rotacao() {
        Display d = getDisplay();
        if (d == null) {
            return getWidth() >= getHeight() ? Surface.ROTATION_90 : Surface.ROTATION_0;
        }
        int r = d.getRotation();
        d.getRealSize(tamanhoReal);
        boolean deitado = r == Surface.ROTATION_90 || r == Surface.ROTATION_270;
        boolean naturalDeitado = deitado ? tamanhoReal.y > tamanhoReal.x
                : tamanhoReal.x > tamanhoReal.y;
        return naturalDeitado ? (r + 1) % 4 : r;
    }
}
