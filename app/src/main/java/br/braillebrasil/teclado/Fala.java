/*
 * BrailleBrasil - teclado braille para Android
 * Copyright (C) 2026 Lucas Antonio Ferreira de Oliveira
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package br.braillebrasil.teclado;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;

/**
 * A fala própria do teclado, no volume de acessibilidade, com o motor de voz
 * escolhido nas configurações (ou o padrão do sistema). Cada fala nova corta
 * a anterior e pede ao leitor de tela que se cale, quando ele está ouvindo
 * a tela. As letras maiúsculas vão em tom agudo. Se o motor não iniciar, a
 * fala vai como aviso de acessibilidade, pelo leitor de tela.
 *
 * O motor roda em outro processo, que o sistema pode encerrar com o celular
 * em repouso (ou que uma atualização derruba), deixando a conexão morta. Por
 * isso o teclado refaz a conexão a cada abertura (reiniciar) e, se uma fala
 * for recusada por falta de motor, descarta a conexão velha, liga outra e
 * fala de novo quando ela ficar pronta. Enquanto reconecta, a voz continua
 * contando como pronta, para o leitor de tela não ser religado e suspenso a
 * cada abertura; só uma falha de verdade a dá como perdida.
 */
final class Fala {
    private static final Locale PT_BR = new Locale("pt", "BR");
    private static final float TOM_AGUDO = 1.5f;
    private static final long LEITOR_CONFERIDO_MS = 1000;
    // Quantas reconexões seguidas, sem nenhuma fala começar entre elas, antes
    // de dar o motor como perdido e passar a falar pelo leitor de tela.
    private static final int RECONEXOES_MAXIMAS = 2;

    /** Quem anota no registro quando cada fala começou. */
    interface Anotador {
        void anotar(String linha);
    }

    /** Quem quer saber quando o motor ficou pronto ou falhou. */
    interface Ouvinte {
        void motorMudou(boolean pronto);
    }

    private final Context context;
    private final AccessibilityManager am;
    private TextToSpeech tts;
    private String motor;
    private final AtomicInteger contador = new AtomicInteger();
    private final Map<String, Object[]> medidas = new ConcurrentHashMap<String, Object[]>();
    private volatile boolean pronto;
    private volatile boolean falhou;
    // Uma conexão nova está sendo ligada no lugar de outra que funcionava.
    private volatile boolean reconectando;
    // Reconexões feitas desde a última fala que de fato começou.
    private volatile int reconexoes;
    private final Handler principal = new Handler(Looper.getMainLooper());
    private Frase pendente;
    private Anotador anotador;
    private Ouvinte ouvinte;
    private boolean leitor;
    private long leitorConferidoEm = -LEITOR_CONFERIDO_MS - 1;

    Fala(Context context, String motor) {
        this.context = context.getApplicationContext();
        am = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        iniciar(motor);
    }

    // Liga o motor de voz; o resultado chega em onInit.
    private void iniciar(String motor) {
        this.motor = motor == null ? "" : motor;
        pronto = false;
        falhou = false;
        Iniciado ini = new Iniciado();
        // Se o motor falhar já dentro do construtor, o aviso chega antes de
        // tts ser atribuído; com tts nulo ele ainda vale.
        tts = null;
        tts = this.motor.isEmpty() ? new TextToSpeech(this.context, ini)
                : new TextToSpeech(this.context, ini, this.motor);
        ini.meu = tts;
        final TextToSpeech este = tts;
        tts.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build());
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) {
                if (este == tts) {
                    // O motor falou: a conexão está viva.
                    reconexoes = 0;
                }
                Object[] m = medidas.remove(id);
                if (m != null && anotador != null) {
                    anotador.anotar("fala de " + m[0] + " começou "
                            + (SystemClock.uptimeMillis() - (Long) m[1])
                            + " ms depois do dedo sair");
                }
            }

            @Override
            public void onDone(String id) {
                medidas.remove(id);
            }

            @Override
            public void onError(String id) {
                medidas.remove(id);
            }

            @Override
            public void onError(String id, int codigo) {
                medidas.remove(id);
                if (codigo != TextToSpeech.ERROR_SERVICE
                        && codigo != TextToSpeech.ERROR_NOT_INSTALLED_YET) {
                    return;
                }
                // O motor caiu no meio da fala. Este aviso chega por outra
                // thread; a reconexão é feita na principal, e só se este
                // ainda for o motor atual.
                principal.post(new Runnable() {
                    @Override
                    public void run() {
                        if (este == tts) {
                            perdido(null);
                        }
                    }
                });
            }

            @Override
            public void onStop(String id, boolean interrompida) {
                medidas.remove(id);
            }
        });
    }

    // Desliga a conexão atual. Uma conexão morta pode reclamar ao ser
    // desligada; isso não importa, ela vai ser descartada de qualquer jeito.
    private void desligar() {
        TextToSpeech velho = tts;
        if (velho == null) {
            return;
        }
        try {
            velho.stop();
        } catch (RuntimeException e) {
            // conexão já morta
        }
        try {
            velho.shutdown();
        } catch (RuntimeException e) {
            // conexão já morta
        }
    }

    /** Troca de motor se a escolha mudou desde que este foi ligado. */
    void motor(String novo) {
        if (novo == null) {
            novo = "";
        }
        if (novo.equals(motor)) {
            return;
        }
        desligar();
        iniciar(novo);
    }

    /**
     * Descarta a conexão com o motor e liga outra, com o motor escolhido. É
     * chamado a cada abertura do teclado, porque depois de horas em repouso a
     * conexão velha pode estar morta sem dar sinal. O que for pedido para
     * falar antes de a conexão nova ficar pronta é falado assim que ela ficar.
     */
    void reiniciar(String novo) {
        principal.removeCallbacksAndMessages(null);
        boolean funcionava = pronta();
        desligar();
        pendente = null;
        medidas.clear();
        reconexoes = 0;
        // Antes de iniciar: se o motor falhar já dentro do construtor, o
        // aviso de falha precisa encontrar o estado certo.
        reconectando = funcionava;
        iniciar(novo);
    }

    // Uma fala foi recusada, ou o motor caiu: liga uma conexão nova e guarda a
    // frase para quando ela ficar pronta. Se várias reconexões seguidas não
    // fizerem nenhuma fala começar, o motor é dado como perdido e a fala vai
    // pelo leitor de tela.
    private void perdido(Frase f) {
        if (f != null) {
            pendente = f;
        }
        if (!pronto && !falhou) {
            // Já está reconectando; a frase nova espera junto.
            return;
        }
        if (reconexoes >= RECONEXOES_MAXIMAS) {
            desligar();
            pronto = false;
            falhou = true;
            reconectando = false;
            if (pendente != null) {
                anunciar(pendente.corrido());
                pendente = null;
            }
            if (ouvinte != null) {
                ouvinte.motorMudou(false);
            }
            return;
        }
        reconexoes++;
        desligar();
        medidas.clear();
        // A frase guardada em pendente espera a conexão nova; iniciar não a
        // apaga, e onInit a fala.
        reconectando = true;
        iniciar(motor);
    }

    void anotador(Anotador a) {
        anotador = a;
    }

    void ouvinte(Ouvinte o) {
        ouvinte = o;
    }

    AccessibilityManager gerente() {
        return am;
    }

    /**
     * O motor de voz iniciou e está falando, ou está sendo religado no lugar
     * de uma conexão que funcionava (a fala pedida espera e sai logo depois).
     */
    boolean pronta() {
        return !falhou && (pronto || reconectando);
    }

    // O aviso de início de um motor: só vale o do motor atual, não o de um
    // motor que já foi trocado.
    private final class Iniciado implements TextToSpeech.OnInitListener {
        TextToSpeech meu;

        @Override
        public void onInit(int status) {
            if (meu == tts) {
                iniciou(status);
            }
        }
    }

    private void iniciou(int status) {
        reconectando = false;
        if (status != TextToSpeech.SUCCESS) {
            falhou = true;
            if (pendente != null) {
                anunciar(pendente.corrido());
                pendente = null;
            }
            if (ouvinte != null) {
                ouvinte.motorMudou(false);
            }
            return;
        }
        int r = tts.setLanguage(PT_BR);
        if (r < TextToSpeech.LANG_AVAILABLE) {
            tts.setLanguage(Locale.getDefault());
        }
        pronto = true;
        if (pendente != null) {
            Frase f = pendente;
            pendente = null;
            falar(f, null, 0);
        }
        if (ouvinte != null) {
            ouvinte.motorMudou(true);
        }
    }

    void encerrar() {
        principal.removeCallbacksAndMessages(null);
        desligar();
    }

    /**
     * Algum leitor de tela está ligado? Vale a exploração por toque ligada,
     * um serviço de acessibilidade com fala (fora o deste aplicativo) ou um
     * leitor de tela conhecido. A lista de serviços é consultada no máximo
     * uma vez por segundo, porque a consulta bloqueia.
     */
    boolean leitorAtivo() {
        if (am == null || !am.isEnabled()) {
            return false;
        }
        if (am.isTouchExplorationEnabled()) {
            return true;
        }
        long agora = SystemClock.uptimeMillis();
        if (agora - leitorConferidoEm > LEITOR_CONFERIDO_MS) {
            leitor = !Leitores.ligados(context, am).isEmpty();
            leitorConferidoEm = agora;
        }
        return leitor;
    }

    /** Os serviços mudaram: a próxima pergunta consulta a lista de novo. */
    void esquecerLeitor() {
        leitorConferidoEm = -LEITOR_CONFERIDO_MS - 1;
    }

    void falar(String texto) {
        falar(new Frase(texto), null, 0);
    }

    void falar(Frase f) {
        falar(f, null, 0);
    }

    /**
     * Fala a frase, cortando o que estiver sendo falado. Com rótulo, anota no
     * registro quanto tempo a fala levou para começar desde o fim do toque.
     */
    void falar(Frase f, String rotulo, long fimDoToque) {
        if (f == null || f.vazia()) {
            return;
        }
        if (!pronto) {
            if (falhou) {
                anunciar(f.corrido());
            } else {
                pendente = f;
            }
            return;
        }
        calarLeitor();
        List<Frase.Trecho> trechos = f.juntos();
        for (int i = 0; i < trechos.size(); i++) {
            Frase.Trecho t = trechos.get(i);
            String id = "f" + contador.incrementAndGet();
            if (i == 0 && rotulo != null) {
                medidas.put(id, new Object[] { rotulo, fimDoToque });
            }
            tts.setPitch(t.agudo ? TOM_AGUDO : 1.0f);
            int r = tts.speak(t.texto, i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD,
                    (Bundle) null, id);
            if (r != TextToSpeech.SUCCESS) {
                // A conexão com o motor morreu sem avisar: liga outra e fala
                // a frase inteira quando ela ficar pronta.
                medidas.remove(id);
                perdido(f);
                return;
            }
        }
        tts.setPitch(1.0f);
    }

    // Pede ao leitor de tela que pare de falar, quando ele está ouvindo a
    // tela. Com o leitor suspenso ou desligado não há nada a pedir.
    private void calarLeitor() {
        if (am == null || !am.isEnabled() || !am.isTouchExplorationEnabled()) {
            return;
        }
        try {
            am.interrupt();
        } catch (RuntimeException e) {
            // A acessibilidade foi desligada entre a verificação e o pedido.
        }
    }

    // Reserva: o aviso de acessibilidade, falado pelo leitor de tela.
    private void anunciar(String texto) {
        if (texto == null || texto.isEmpty() || am == null || !am.isEnabled()) {
            return;
        }
        try {
            am.interrupt();
            AccessibilityEvent e = new AccessibilityEvent(AccessibilityEvent.TYPE_ANNOUNCEMENT);
            e.setPackageName(context.getPackageName());
            e.setClassName(Fala.class.getName());
            e.getText().add(texto);
            am.sendAccessibilityEvent(e);
        } catch (IllegalStateException ex) {
            // A acessibilidade foi desligada entre a verificação e o envio.
        }
    }
}
