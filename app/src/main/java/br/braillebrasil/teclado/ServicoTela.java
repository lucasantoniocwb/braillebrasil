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
 * BrailleBrasil: a parte da região de passagem de toques vem do
 * TouchPassthroughService do Soft Braille Keyboard (versão de Prateek
 * Kumar). Foram acrescentadas a camada preta que cobre a tela inteira, a
 * leitura do campo em foco e a gravação do texto pela acessibilidade. Este
 * arquivo é distribuído como parte do BrailleBrasil, que como um todo está
 * sob a GNU General Public License, versão 3 ou posterior.
 *
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-or-later
 */

package br.braillebrasil.teclado;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Region;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Display;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * O serviço de acessibilidade do BrailleBrasil. Enquanto o teclado está
 * aberto, cobre a tela inteira, inclusive a barra de notificações e os três
 * botões, com uma camada preta que recebe todos os toques, e faz os toques
 * nela passarem direto, sem a exploração por toque do leitor de tela. Também
 * lê e grava o texto do campo quando o campo não conversa direito com o
 * teclado, e suspende o leitor de tela pelo atalho de acessibilidade quando
 * a configuração pede.
 */
public final class ServicoTela extends AccessibilityService {

    // Os pacotes do Jieshuo, como com.nirenr.talkman.
    private static final String JIESHUO = "com.nirenr.";
    private static final long REAFIRMAR_MS = 300;
    // O Jieshuo troca a região logo depois de cada toque, e às vezes de novo
    // segundos depois; por isso, com ele ligado, a região é posta de novo
    // nesses momentos depois de cada toque.
    private static final long[] DEPOIS_DO_TOQUE_MS = { 5, 10, 15, 20, 25, 30, 35, 40,
            45, 50, 60, 70, 80, 100, 150, 250, 400, 700, 1000, 1500, 2500, 4000 };

    private static final Handler principal = new Handler(Looper.getMainLooper());
    private static Handler regiaoHandler;
    private static volatile ServicoTela instancia;
    private static boolean jieshuo;

    // Suspensão do leitor de tela.
    private static final long CONFERIR_SUSPENSAO_MS = 2500;
    // Ao fechar, espera um pouco antes de religar: numa troca de campo o
    // teclado fecha e abre de novo logo em seguida.
    private static final long RETOMAR_DEPOIS_MS = 800;
    private static final long VIGIAR_MS = 2000;
    // O teclado sumiu sem avisar há este tempo: o leitor é religado.
    private static final long SEM_TECLADO_MS = 3000;
    // Entre dois toques no atalho para religar, e quantas vezes no máximo.
    private static final long INSISTIR_MS = 4000;
    private static final int TENTATIVAS = 3;
    // Por este tempo depois de um pedido de suspender, um diálogo de
    // confirmação do atalho ainda pode desligar o leitor; a marca fica.
    private static final long DIALOGO_MS = 60000;

    /** Para o teclado saber quando a suspensão não deu certo. */
    interface AvisoSuspensao {
        void naoSuspendeu(String motivo);
    }

    private Preferencias prefs;
    private boolean querSuspenso;
    // O leitor foi visto desligado depois do pedido: a suspensão funcionou.
    // Sem isso, um diálogo de confirmação do atalho ainda pode estar aberto.
    private boolean confirmada;
    // Uma suspensão falhou: não tentar de novo até a opção ser escolhida outra
    // vez na tela do aplicativo, para não ficar alternando outro serviço.
    private static volatile boolean falhouSuspender;
    private AvisoSuspensao aviso;
    private long ultimoAtalho = -INSISTIR_MS - 1;
    private int tentativas;

    private final Runnable vigiar = new Runnable() {
        @Override
        public void run() {
            vigiarLeitor();
        }
    };

    private final Runnable conferirSuspensao = new Runnable() {
        @Override
        public void run() {
            Set<String> marca = prefs.suspensos();
            if (marca.isEmpty()) {
                return;
            }
            if (!Leitores.ligadosNasConfiguracoes(ServicoTela.this, marca)) {
                confirmada = true;
                return;
            }
            if (querSuspenso) {
                falhouSuspender = true;
                if (aviso != null) {
                    aviso.naoSuspendeu("Não consegui suspender o leitor de tela. Ele precisa ser "
                            + "o único serviço no atalho dos botões de volume, e o atalho precisa "
                            + "já ter sido usado uma vez. Depois de acertar o atalho, escolha de "
                            + "novo a opção na tela do BrailleBrasil");
                }
            }
        }
    };

    private WindowManager wm;
    private Superficie vista;
    private Superficie.Ouvinte ouvinteDaVista;
    private boolean mostrando;
    private Rect regiao;
    private int passo;
    private AccessibilityManager am;
    private final AccessibilityManager.AccessibilityServicesStateChangeListener servicos =
            new AccessibilityManager.AccessibilityServicesStateChangeListener() {
                @Override
                public void onAccessibilityServicesStateChanged(AccessibilityManager m) {
                    atualizarJieshuo();
                    reafirmarLogo();
                }
            };
    private final AccessibilityManager.TouchExplorationStateChangeListener exploracao =
            new AccessibilityManager.TouchExplorationStateChangeListener() {
                @Override
                public void onTouchExplorationStateChanged(boolean ligada) {
                    reafirmarLogo();
                }
            };

    private final Runnable reafirmar = new Runnable() {
        @Override
        public void run() {
            aplicarRegiao();
        }
    };

    private final Runnable depoisDoToque = new Runnable() {
        @Override
        public void run() {
            aplicarRegiao();
            if (++passo < DEPOIS_DO_TOQUE_MS.length) {
                principal.postDelayed(this, DEPOIS_DO_TOQUE_MS[passo] - DEPOIS_DO_TOQUE_MS[passo - 1]);
            }
        }
    };

    /** O serviço está ligado e conectado? */
    static ServicoTela ativo() {
        return instancia;
    }

    static boolean ligadoNasConfiguracoes(Context context) {
        String id = new ComponentName(context, ServicoTela.class).flattenToString();
        String s = Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(id);
    }

    /** Abre as configurações de acessibilidade destacando este serviço. */
    static void abrirConfiguracoes(Context context) {
        String chave = new ComponentName(context, ServicoTela.class).flattenToString();
        Bundle args = new Bundle();
        args.putString(":settings:fragment_args_key", chave);
        Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        i.putExtra(":settings:fragment_args_key", chave);
        i.putExtra(":settings:show_fragment_args", args);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(i);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instancia = this;
        prefs = new Preferencias(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        am = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        am.addAccessibilityServicesStateChangeListener(getMainExecutor(), servicos);
        am.addTouchExplorationStateChangeListener(exploracao);
        atualizarJieshuo();
        // Se o leitor ficou suspenso (o aparelho reiniciou, o processo morreu),
        // é religado agora.
        querSuspenso = false;
        principal.removeCallbacks(vigiar);
        principal.post(vigiar);
    }

    private void atualizarJieshuo() {
        boolean j = false;
        if (am != null) {
            List<AccessibilityServiceInfo> l = am.getEnabledAccessibilityServiceList(
                    AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
            for (AccessibilityServiceInfo i : l) {
                if (i.getId() != null && i.getId().startsWith(JIESHUO)) {
                    j = true;
                    break;
                }
            }
        }
        jieshuo = j;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(Intent intent) {
        liberar();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        liberar();
        super.onDestroy();
    }

    private void liberar() {
        esconder();
        principal.removeCallbacks(vigiar);
        principal.removeCallbacks(conferirSuspensao);
        if (prefs != null && !prefs.suspensos().isEmpty()
                && !Leitores.ligadosNasConfiguracoes(this, prefs.suspensos())) {
            // Última chance de religar o leitor antes de o serviço sair.
            tocarAtalho();
        }
        if (am != null) {
            am.removeAccessibilityServicesStateChangeListener(servicos);
            am.removeTouchExplorationStateChangeListener(exploracao);
            am = null;
        }
        if (instancia == this) {
            instancia = null;
        }
    }

    // ------------------------------------------------------------------
    //                       a camada preta da tela
    // ------------------------------------------------------------------

    /** Cobre a tela inteira com a superfície do teclado. */
    void mostrar(Superficie.Ouvinte ouvinte) {
        if (vista == null || ouvinteDaVista != ouvinte) {
            // O teclado pode ter sido recriado pelo Android: a superfície
            // passa a falar com o teclado atual.
            if (mostrando) {
                esconder();
            }
            vista = new Superficie(this, ouvinte);
            ouvinteDaVista = ouvinte;
        }
        if (!mostrando) {
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.OPAQUE);
            lp.setFitInsetsTypes(0);
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            lp.setTitle("Teclado braille");
            try {
                wm.addView(vista, lp);
                mostrando = true;
            } catch (RuntimeException e) {
                mostrando = false;
                return;
            }
        }
        vista.reiniciar();
        regiao = wm.getCurrentWindowMetrics().getBounds();
        aplicarRegiao();
        principal.removeCallbacks(reafirmar);
        principal.postDelayed(reafirmar, REAFIRMAR_MS);
    }

    boolean mostrando() {
        return mostrando;
    }

    /** Tira a camada preta e devolve os toques ao leitor de tela. */
    void esconder() {
        principal.removeCallbacks(reafirmar);
        principal.removeCallbacks(depoisDoToque);
        regiao = null;
        aplicarRegiao();
        if (mostrando && vista != null) {
            try {
                wm.removeView(vista);
            } catch (RuntimeException e) {
                // Já tinha saído.
            }
        }
        mostrando = false;
    }

    /** Põe a região de passagem de novo, agora e daqui a pouco. */
    void reafirmarLogo() {
        if (!mostrando) {
            return;
        }
        aplicarRegiao();
        principal.removeCallbacks(reafirmar);
        principal.postDelayed(reafirmar, REAFIRMAR_MS);
    }

    /** Chamar ao fim de cada toque: com o Jieshuo, reafirma a região várias vezes. */
    void depoisDoToque() {
        if (!jieshuo || !mostrando) {
            return;
        }
        principal.removeCallbacks(depoisDoToque);
        passo = 0;
        principal.postDelayed(depoisDoToque, DEPOIS_DO_TOQUE_MS[0]);
    }

    // Aplica a região num fio separado: pôr a região bloqueia por um
    // milissegundo ou mais, e com o Jieshuo isso acontece muitas vezes.
    private void aplicarRegiao() {
        final Region r = regiao != null ? new Region(regiao) : new Region();
        if (regiaoHandler == null) {
            HandlerThread t = new HandlerThread("BrailleBrasilRegiao");
            t.start();
            regiaoHandler = new Handler(t.getLooper());
        }
        regiaoHandler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    // Os toques na região pulam a exploração por toque...
                    setTouchExplorationPassthroughRegion(Display.DEFAULT_DISPLAY, r);
                    // ...e a detecção de gestos do leitor de tela.
                    setGestureDetectionPassthroughRegion(Display.DEFAULT_DISPLAY, r);
                } catch (RuntimeException e) {
                    // A conexão com o sistema pode sumir ao desligar o serviço.
                }
            }
        });
    }

    // ------------------------------------------------------------------
    //              suspensão do leitor de tela pelo atalho

    /**
     * Desliga o leitor de tela pelo atalho de acessibilidade (o mesmo de
     * segurar os dois botões de volume), enquanto o teclado está aberto. O
     * atalho alterna: só é usado se o leitor está ligado, e o que foi
     * desligado fica marcado no disco para ser religado em qualquer saída.
     */
    void suspenderLeitor(AvisoSuspensao a) {
        aviso = a;
        querSuspenso = true;
        principal.removeCallbacks(vigiar);
        principal.postDelayed(vigiar, VIGIAR_MS);
        Set<String> marca = prefs.suspensos();
        if (!marca.isEmpty()) {
            if (!confirmada || !Leitores.ligadosNasConfiguracoes(this, marca)) {
                // Ainda suspenso, ou um pedido sem confirmação que um diálogo
                // ainda pode completar: tocar de novo poderia desfazê-lo.
                return;
            }
            // Já foi religado e a marca só não foi limpa ainda.
            prefs.limparSuspensos();
        }
        if (falhouSuspender) {
            querSuspenso = false;
            return;
        }
        Set<String> ids = Leitores.ligados(this, am);
        if (ids.isEmpty()) {
            return;
        }
        if (!atalhoSoDoLeitor(ids)) {
            querSuspenso = false;
            if (a != null) {
                a.naoSuspendeu("Não suspendi o leitor de tela: o atalho dos botões de volume "
                        + "tem outro serviço além dele");
            }
            return;
        }
        prefs.marcarSuspensos(ids);
        tentativas = 0;
        confirmada = false;
        tocarAtalho();
        principal.removeCallbacks(conferirSuspensao);
        principal.postDelayed(conferirSuspensao, CONFERIR_SUSPENSAO_MS);
    }

    /** A opção de suspender foi escolhida de novo: vale tentar outra vez. */
    static void esquecerFalha() {
        falhouSuspender = false;
    }

    /** O teclado fechou ou não quer mais o leitor suspenso: religa, logo depois. */
    void retomarLeitor() {
        querSuspenso = false;
        tentativas = 0;
        principal.removeCallbacks(conferirSuspensao);
        principal.removeCallbacks(vigiar);
        principal.postDelayed(vigiar, RETOMAR_DEPOIS_MS);
    }

    // Confere o estado do leitor enquanto houver uma marca de suspensão.
    private void vigiarLeitor() {
        if (prefs == null) {
            return;
        }
        Set<String> marca = prefs.suspensos();
        if (marca.isEmpty()) {
            return;
        }
        if (querSuspenso && TecladoIME.semSessaoHa() > SEM_TECLADO_MS) {
            // O teclado sumiu sem avisar.
            querSuspenso = false;
        }
        boolean ligado = Leitores.ligadosNasConfiguracoes(this, marca);
        if (!ligado) {
            confirmada = true;
        }
        if (querSuspenso) {
            principal.postDelayed(vigiar, VIGIAR_MS);
            return;
        }
        if (ligado) {
            tentativas = 0;
            // Só limpa a marca com o leitor já de pé, ouvindo a tela: até lá o
            // teclado ainda deve se considerar com leitor.
            boolean dePe = !Leitores.ligados(this, am).isEmpty();
            if (dePe && (confirmada
                    || System.currentTimeMillis() - prefs.suspensosEm() > DIALOGO_MS)) {
                prefs.limparSuspensos();
                confirmada = false;
                return;
            }
            principal.postDelayed(vigiar, VIGIAR_MS);
            return;
        }
        // Desligado sem o teclado querer: religa.
        long agora = SystemClock.uptimeMillis();
        if (agora - ultimoAtalho > INSISTIR_MS) {
            if (tentativas >= TENTATIVAS) {
                // O atalho não religa o leitor: parar de tocar nele, para não
                // ficar ligando e desligando outra coisa.
                return;
            }
            tentativas++;
            tocarAtalho();
        }
        principal.postDelayed(vigiar, VIGIAR_MS);
    }

    private void tocarAtalho() {
        ultimoAtalho = SystemClock.uptimeMillis();
        try {
            performGlobalAction(GLOBAL_ACTION_ACCESSIBILITY_SHORTCUT);
        } catch (RuntimeException e) {
            // A conexão com o sistema pode ter sumido.
        }
    }

    // O atalho dos botões de volume tem só leitores de tela? Se o Android não
    // deixar ler a configuração, não dá para saber, e vale tentar.
    private boolean atalhoSoDoLeitor(Set<String> leitores) {
        String s;
        try {
            s = Settings.Secure.getString(getContentResolver(),
                    "accessibility_shortcut_target_service");
        } catch (RuntimeException e) {
            return true;
        }
        if (s == null || s.isEmpty()) {
            return true;
        }
        Set<ComponentName> deles = new HashSet<ComponentName>();
        for (String id : leitores) {
            ComponentName c = ComponentName.unflattenFromString(id);
            if (c != null) {
                deles.add(c);
            }
        }
        for (String parte : s.split(":")) {
            if (parte.isEmpty()) {
                continue;
            }
            // A ampliação e outros recursos do sistema aparecem como nomes
            // sem barra: também contam como outro serviço.
            ComponentName c = ComponentName.unflattenFromString(parte);
            if (c == null || !deles.contains(c)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    //                    leitura e gravação do campo
    // ------------------------------------------------------------------

    private AccessibilityNodeInfo campo() {
        try {
            AccessibilityNodeInfo n = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (n != null && n.isEditable()) {
                return n;
            }
        } catch (RuntimeException e) {
            // Janela sumiu no meio da consulta.
        }
        return null;
    }

    /** O texto do campo em foco, ou null se não der para ler. */
    Campo.Leitura lerCampo() {
        AccessibilityNodeInfo n = campo();
        if (n == null || n.isPassword()) {
            return null;
        }
        CharSequence t = n.isShowingHintText() ? "" : n.getText();
        String s = t == null ? "" : t.toString();
        int a = n.getTextSelectionStart();
        int b = n.getTextSelectionEnd();
        if (a < 0 || b < 0 || a > s.length() || b > s.length()) {
            a = b = s.length();
        }
        return new Campo.Leitura(s, Math.min(a, b), Math.max(a, b), Campo.FONTE_ACESSIBILIDADE);
    }

    /** Troca todo o texto do campo e põe o cursor; false se o campo recusou. */
    boolean definirTexto(String texto, int cursor) {
        AccessibilityNodeInfo n = campo();
        if (n == null) {
            return false;
        }
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texto);
        boolean ok = n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
        if (ok) {
            Bundle s = new Bundle();
            s.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor);
            s.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor);
            n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, s);
        }
        return ok;
    }
}
