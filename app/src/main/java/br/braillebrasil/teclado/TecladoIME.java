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

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserManager;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;

import br.braillebrasil.nucleo.DicionarioBinario;
import br.braillebrasil.nucleo.Editor;
import br.braillebrasil.nucleo.Grafia;
import br.braillebrasil.nucleo.Latin1;
import br.braillebrasil.nucleo.Ortografia;
import br.braillebrasil.nucleo.Py;
import br.braillebrasil.nucleo.Sugestoes;

/**
 * O teclado braille. O texto do campo é lido ao abrir, convertido para o
 * Latin-1 e editado na memória; ao fechar, a diferença é gravada no campo de
 * uma vez. No modo um a um (escolhido por aplicativo), cada caractere vai ao
 * campo na hora, como num teclado físico.
 *
 * Toda conversa com o campo acontece no FioDoCampo: o fio dos toques e da
 * fala nunca espera o aplicativo. O registro e as verificações de ortografia
 * de trechos longos ficam num fio de fundo.
 *
 * Enquanto o campo é lido, ao abrir, o que é digitado já é ecoado e fica na
 * memória; quando a leitura chega, entra no ponto do cursor.
 *
 * Só o gesto de enviar (dois dedos para cima, duas vezes) envia, pela classe
 * Envio. Nenhuma tecla envia; em campo de uma linha, a quebra vira espaço.
 */
public final class TecladoIME extends InputMethodService implements Superficie.Ouvinte {

    private static final long DUAS_VEZES_MS = 3000;
    // Dois espaços depressa viram ponto final só dentro desta janela.
    private static final long ESPACO_DUPLO_MS = 800;
    // Ao fechar pelo sistema, a camada preta espera isto: numa troca de campo
    // o teclado abre de novo logo em seguida.
    private static final long TROCA_DE_CAMPO_MS = 300;
    private static final long BLOQUEIO_AO_ACENDER_MS = 2500;
    private static final long ESPELHO_MS = 500;
    private static final long OPERACAO_LENTA_MS = 100;
    private static final int PONTO_5 = 1 << 4;

    private Preferencias prefs;
    private Fala fala;
    private Som som;
    private FioDoCampo fio;
    // Uma conversão para cada fio: a conversão guarda resultados e não é
    // feita para ser usada por dois fios ao mesmo tempo.
    private Latin1 latin1;
    private Latin1 latin1DoFio;
    private final Handler principal = new Handler(Looper.getMainLooper());
    private HandlerThread fioDeFundo;
    private Handler fundo;
    // Para o serviço de acessibilidade saber se há teclado aberto.
    private static volatile boolean sessaoAberta;
    private static volatile long sessaoFechadaEm;
    // Texto cuja ortografia é verificada depois da fala.
    private String verificarDepois;
    private volatile Ortografia orto;
    private String palavraAguardandoDicionario;

    private final Grafia grafia = new Grafia();
    private final Editor ed = new Editor();

    // A sessão do campo atual.
    private boolean sessao;
    private int sessaoId;
    private boolean carregando;
    private boolean fechando;
    private final List<Runnable> fila = new ArrayList<Runnable>();
    private String app;
    private boolean multiLinha;
    private int fonte;
    private String original = "";
    private int cursorOriginal;
    private boolean umAUm;
    private boolean falhou;
    private int capsPedidos;
    private int capsIniciais;
    private boolean avisouServico;
    private boolean avisouExploracao;

    private Gesto ultimoGesto;
    private long ultimoGestoEm;

    // Sugestões da palavra atual.
    private List<String> sugLista;
    private boolean sugDosvox;
    private String sugPalavra;
    private int sugInicio;
    private int sugFim;
    private int sugIndice;
    private int sugVersao;
    // As sugestões do Dosvox da palavra, calculadas no fio de fundo assim
    // que a lista é criada: { palavra, lista }.
    private volatile Object[] dosvox;

    // Depois que a tela apaga, o teclado não volta sozinho quando ela acende.
    private boolean aguardandoUsuario;
    private long bloqueioAte;

    private FrameLayout vistaIME;
    private Superficie superficieIME;
    private boolean viaServico;

    private final BroadcastReceiver tela = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                if (sessao) {
                    fecharPeloSistema();
                    requestHideSelf(0);
                }
                aguardandoUsuario = true;
                bloqueioAte = Long.MAX_VALUE;
            } else if (aguardandoUsuario) {
                bloqueioAte = SystemClock.uptimeMillis() + BLOQUEIO_AO_ACENDER_MS;
            }
        }
    };

    private final AccessibilityManager.AccessibilityServicesStateChangeListener leitores =
            new AccessibilityManager.AccessibilityServicesStateChangeListener() {
                @Override
                public void onAccessibilityServicesStateChanged(AccessibilityManager m) {
                    fala.esquecerLeitor();
                    // Leitor desligado pelo próprio teclado não conta.
                    if (sessao && !fala.leitorAtivo() && prefs.suspensos().isEmpty()) {
                        fecharPeloSistema();
                        tecladoNormal();
                    }
                }
            };

    private final Runnable espelho = new Runnable() {
        @Override
        public void run() {
            conferirEspelho();
        }
    };

    private final Runnable esconderSemSessao = new Runnable() {
        @Override
        public void run() {
            if (!sessao) {
                esconderTrava();
            }
        }
    };

    private final ServicoTela.AvisoSuspensao avisoSuspensao = new ServicoTela.AvisoSuspensao() {
        @Override
        public void naoSuspendeu(String motivo) {
            if (sessao) {
                fala.falar(motivo);
            }
        }
    };

    /** Há quanto tempo não há teclado aberto; 0 se há. */
    static long semSessaoHa() {
        return sessaoAberta ? 0 : SystemClock.uptimeMillis() - sessaoFechadaEm;
    }

    private void marcarSessao(boolean aberta) {
        sessao = aberta;
        if (!aberta && sessaoAberta) {
            sessaoFechadaEm = SystemClock.uptimeMillis();
        }
        sessaoAberta = aberta;
    }

    // ------------------------------------------------------------------
    //                               ciclo
    // ------------------------------------------------------------------

    @Override
    public void onCreate() {
        super.onCreate();
        UserManager um = (UserManager) getSystemService(USER_SERVICE);
        if (um != null && um.isUserUnlocked()) {
            // Traz a calibração e as escolhas da versão anterior.
            Preferencias.migrar(this);
        }
        prefs = new Preferencias(this);
        fioDeFundo = new HandlerThread("BrailleBrasilFundo");
        fioDeFundo.start();
        fundo = new Handler(fioDeFundo.getLooper());
        fala = new Fala(this, prefs.motor());
        fala.ouvinte(new Fala.Ouvinte() {
            @Override
            public void motorMudou(boolean pronto) {
                // Só com a voz pronta o leitor pode ser suspenso; se ela
                // falhar, o leitor volta.
                atualizarSuspensao();
            }
        });
        fala.anotador(new Fala.Anotador() {
            @Override
            public void anotar(String linha) {
                TecladoIME.this.anotar(linha);
            }
        });
        som = new Som(this);
        fio = new FioDoCampo();
        latin1 = new Latin1(new UnicodeAndroid());
        latin1DoFio = new Latin1(new UnicodeAndroid());
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(tela, f, Context.RECEIVER_NOT_EXPORTED);
        if (fala.gerente() != null) {
            fala.gerente().addAccessibilityServicesStateChangeListener(getMainExecutor(), leitores);
        }
        carregarDicionario();
    }

    @Override
    public void onDestroy() {
        try {
            unregisterReceiver(tela);
        } catch (RuntimeException e) {
            // não estava registrado
        }
        if (fala.gerente() != null) {
            fala.gerente().removeAccessibilityServicesStateChangeListener(leitores);
        }
        marcarSessao(false);
        esconderTrava();
        som.liberar();
        fala.encerrar();
        fio.encerrar();
        fioDeFundo.quitSafely();
        super.onDestroy();
    }

    // O dicionário carrega uma vez, em segundo plano, quando o teclado inicia.
    private void carregarDicionario() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    InputStream in = getAssets().open("dicionario.bin");
                    byte[] b = in.readAllBytes();
                    in.close();
                    final Ortografia o = DicionarioBinario.ler(b);
                    principal.post(new Runnable() {
                        @Override
                        public void run() {
                            orto = o;
                            if (palavraAguardandoDicionario != null) {
                                if (errada(palavraAguardandoDicionario)) {
                                    som.errada();
                                }
                                palavraAguardandoDicionario = null;
                            }
                        }
                    });
                } catch (Exception e) {
                    // Sem dicionário, toda palavra é certa.
                }
            }
        }, "BrailleBrasilDicionario").start();
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public boolean onEvaluateInputViewShown() {
        super.onEvaluateInputViewShown();
        return true;
    }

    @Override
    public View onCreateInputView() {
        vistaIME = new FrameLayout(this);
        superficieIME = new Superficie(this, this);
        vistaIME.addView(superficieIME, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return vistaIME;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        principal.removeCallbacks(esconderSemSessao);
        if (!fala.leitorAtivo() && prefs.suspensos().isEmpty()) {
            // Sem leitor de tela, vai direto para o teclado normal.
            tecladoNormal();
            return;
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (aguardandoUsuario && !telaBloqueada() && (SystemClock.uptimeMillis() < bloqueioAte
                || (pm != null && !pm.isInteractive()))) {
            // O Android pediu o teclado de volta ao acender a tela.
            requestHideSelf(0);
            return;
        }
        aguardandoUsuario = false;
        if (restarting && sessao) {
            // O mesmo campo recomeçou com o teclado aberto: a conexão com a
            // voz fica; só troca de motor se a escolha mudou.
            fala.motor(prefs.motor());
        } else {
            // Teclado abrindo: descarta a conexão com o motor de voz e liga
            // outra. Depois de horas em repouso o sistema pode ter encerrado
            // o motor, e a conexão velha ficaria muda sem dar sinal.
            fala.reiniciar(prefs.motor());
        }
        if (restarting && sessao && sujo()) {
            // O app recomeçou o campo; a memória fica, só a base é relida.
            relerBase();
        } else {
            iniciarSessao(info);
        }
        mostrar();
        StringBuilder s = new StringBuilder("Teclado braille");
        if (umAUm) {
            s.append(", entrega um a um");
        }
        if (!viaServico && !avisouServico) {
            avisouServico = true;
            s.append(". Para a tela inteira e o leitor de tela, ative o serviço de acessibilidade do BrailleBrasil");
        }
        fala.falar(s.toString());
        atualizarSuspensao();
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        if (sessao) {
            fecharPeloSistema();
        } else if (!fechando) {
            esconderTrava();
        }
        super.onFinishInputView(finishingInput);
    }

    @Override
    public void onFinishInput() {
        if (sessao) {
            fecharPeloSistema();
        } else if (!fechando) {
            esconderTrava();
        }
        super.onFinishInput();
    }

    private boolean telaBloqueada() {
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        return km != null && km.isKeyguardLocked();
    }

    // ------------------------------------------------------------------
    //                              sessão
    // ------------------------------------------------------------------

    private void iniciarSessao(EditorInfo info) {
        app = info.packageName;
        final int tipo = info.inputType;
        final int opcoes = info.imeOptions;
        multiLinha = (tipo & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
                || (tipo & InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0;
        capsPedidos = capsDoCampo(tipo);
        capsIniciais = info.initialCapsMode;
        umAUm = prefs.umAUm(app);
        falhou = false;
        fechando = false;
        avisouExploracao = false;
        limparSugestoes();
        fila.clear();
        fonte = Campo.FONTE_NENHUMA;
        original = "";
        cursorOriginal = 0;
        ed.definir("", 0);
        grafia.reiniciar('\0');
        marcarSessao(true);
        carregando = true;
        final int id = ++sessaoId;
        final InputConnection ic = getCurrentInputConnection();
        final boolean um = umAUm;
        final boolean ml = multiLinha;
        final String pacote = app;
        fio.fazer(new Runnable() {
            @Override
            public void run() {
                long t0 = SystemClock.uptimeMillis();
                final Campo.Leitura l = Campo.ler(ic);
                long dt = SystemClock.uptimeMillis() - t0;
                String conv = null;
                int cur = 0;
                boolean convGravada = false;
                if (l != null) {
                    conv = Campo.seguro(latin1DoFio.converter(l.texto), ml || l.texto.indexOf('\n') >= 0);
                    cur = l.texto.equals(conv) ? l.fim
                            : latin1DoFio.converter(l.texto.substring(0, l.fim)).length();
                    cur = Math.min(cur, conv.length());
                    if (um && !conv.equals(l.texto)) {
                        // Ao vivo, a conversão para o Latin-1 vai ao campo logo.
                        convGravada = Campo.gravarDiferenca(ic, l.texto, conv, cur);
                    }
                }
                anotar("abrir app=" + pacote + " tipo=0x" + Integer.toHexString(tipo)
                        + " opcoes=0x" + Integer.toHexString(opcoes)
                        + " leitura=" + (l == null ? "nenhuma" : l.fonte == Campo.FONTE_TECLADO
                                ? "teclado" : "acessibilidade")
                        + " tamanho=" + (l == null ? 0 : l.texto.length()) + " ms=" + dt
                        + (um ? " um-a-um" : ""));
                final String fConv = conv;
                final int fCur = cur;
                final boolean fGravada = convGravada;
                principal.post(new Runnable() {
                    @Override
                    public void run() {
                        aplicarLeitura(id, l, fConv, fCur, fGravada);
                    }
                });
            }
        });
    }

    private void aplicarLeitura(int id, Campo.Leitura l, String conv, int cur, boolean gravada) {
        if (id != sessaoId || !sessao) {
            return;
        }
        // O que foi digitado enquanto o campo era lido, já ecoado.
        String pre = ed.texto();
        if (l == null) {
            fonte = Campo.FONTE_NENHUMA;
            original = "";
        } else {
            fonte = l.fonte;
            ed.definir(conv, cur);
            if (!pre.isEmpty()) {
                ed.inserir(pre);
            }
            cursorOriginal = cur;
            if (umAUm) {
                // O que foi digitado já foi ao campo, depois da leitura.
                String base = gravada ? conv : l.texto;
                int pos = Math.min(gravada ? cur : l.fim, base.length());
                original = base.substring(0, pos) + pre + base.substring(pos);
            } else {
                original = l.texto;
            }
        }
        if (pre.isEmpty() && !grafia.temEstado()) {
            grafia.reiniciar(ed.anterior());
        } else {
            grafia.anterior(ed.anterior());
        }
        carregando = false;
        if (fonte == Campo.FONTE_NENHUMA) {
            fala.falar("campo sem leitura: só inserção");
        }
        List<Runnable> pendentes = new ArrayList<Runnable>(fila);
        fila.clear();
        for (Runnable r : pendentes) {
            r.run();
        }
    }

    // O app recomeçou o campo com texto ainda não gravado: relê só a base.
    private void relerBase() {
        final int id = sessaoId;
        final InputConnection ic = getCurrentInputConnection();
        fio.fazer(new Runnable() {
            @Override
            public void run() {
                final Campo.Leitura l = Campo.ler(ic);
                principal.post(new Runnable() {
                    @Override
                    public void run() {
                        if (id == sessaoId && l != null) {
                            original = l.texto;
                            fonte = l.fonte;
                        }
                    }
                });
            }
        });
    }

    private boolean sujo() {
        return !original.contentEquals(ed.sequencia()) || grafia.temPendente();
    }

    private static int capsDoCampo(int tipo) {
        if ((tipo & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) {
            return 0;
        }
        int caps = tipo & (InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        int v = tipo & InputType.TYPE_MASK_VARIATION;
        if (v == InputType.TYPE_TEXT_VARIATION_NORMAL
                || v == InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE
                || v == InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE
                || v == InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT
                || v == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT) {
            caps |= InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        }
        return caps;
    }

    // ------------------------------------------------------------------
    //                     o fio do campo e o registro
    // ------------------------------------------------------------------

    /** Uma operação ao vivo no campo, feita no fio do campo. */
    private interface Operacao {
        void fazer(InputConnection ic);
    }

    private void aoVivo(final String nome, final Operacao op) {
        final InputConnection ic = getCurrentInputConnection();
        if (ic == null) {
            return;
        }
        fio.fazer(new Runnable() {
            @Override
            public void run() {
                long t0 = SystemClock.uptimeMillis();
                try {
                    op.fazer(ic);
                } catch (RuntimeException e) {
                    anotar("erro em " + nome + ": " + e.getClass().getSimpleName());
                }
                long dt = SystemClock.uptimeMillis() - t0;
                if (dt >= OPERACAO_LENTA_MS) {
                    anotar("lento app=" + app + " " + nome + " ms=" + dt);
                }
            }
        });
        if (fonte != Campo.FONTE_NENHUMA) {
            principal.removeCallbacks(espelho);
            principal.postDelayed(espelho, ESPELHO_MS);
        }
    }

    // No modo um a um, depois de escrever, confere em segundo plano se o
    // campo ficou igual à memória (o app pode mudar o texto, como numa
    // máscara de CPF). Se mudou, a memória passa a ser o que está no campo.
    private void conferirEspelho() {
        if (!sessao || !umAUm || fonte == Campo.FONTE_NENHUMA) {
            return;
        }
        final int id = sessaoId;
        final int versao = ed.versao();
        final InputConnection ic = getCurrentInputConnection();
        fio.fazer(new Runnable() {
            @Override
            public void run() {
                final Campo.Leitura l = Campo.ler(ic);
                principal.post(new Runnable() {
                    @Override
                    public void run() {
                        if (id != sessaoId || !umAUm || l == null || versao != ed.versao()
                                || l.texto.contentEquals(ed.sequencia())) {
                            return;
                        }
                        anotar("espelho app=" + app + " o campo mudou o texto");
                        ed.definir(l.texto, l.fim);
                        original = l.texto;
                        grafia.reiniciar(ed.anterior());
                    }
                });
            }
        });
    }

    /** Anota no registro, fora do fio dos toques. */
    private void anotar(final String linha) {
        if (!prefs.registro()) {
            return;
        }
        // Num fio próprio: escrever no arquivo não atrasa nem os toques nem
        // a conversa com o campo.
        fundo.post(new Runnable() {
            @Override
            public void run() {
                Registro.anotar(TecladoIME.this, prefs, linha);
            }
        });
    }

    // ------------------------------------------------------------------
    //                         tela e camada preta
    // ------------------------------------------------------------------

    private void mostrar() {
        ServicoTela s = ServicoTela.ativo();
        viaServico = s != null;
        if (viaServico) {
            s.mostrar(this);
            viaServico = s.mostrando();
        }
        if (vistaIME != null) {
            ViewGroup.LayoutParams lp = superficieIME.getLayoutParams();
            lp.height = viaServico ? 1 : ViewGroup.LayoutParams.MATCH_PARENT;
            superficieIME.setLayoutParams(lp);
            superficieIME.reiniciar();
        }
    }

    private void esconderTrava() {
        principal.removeCallbacks(esconderSemSessao);
        ServicoTela s = ServicoTela.ativo();
        if (s != null) {
            s.esconder();
            // Toda saída do teclado religa o leitor, se ele foi suspenso.
            s.retomarLeitor();
        }
        viaServico = false;
    }

    /**
     * Suspende o leitor de tela se a configuração pede para esta sessão e a
     * voz própria está pronta; senão, religa-o.
     */
    private void atualizarSuspensao() {
        ServicoTela s = ServicoTela.ativo();
        if (s == null) {
            return;
        }
        int quando = prefs.suspender();
        boolean quer = sessao && viaServico && fala.pronta()
                && (quando == Preferencias.SUSPENDER_SEMPRE
                        || (quando == Preferencias.SUSPENDER_UM_A_UM && umAUm));
        if (quer) {
            s.suspenderLeitor(avisoSuspensao);
        } else {
            s.retomarLeitor();
        }
    }

    private void fechar() {
        marcarSessao(false);
        fila.clear();
        esconderTrava();
        requestHideSelf(0);
    }

    private void tecladoNormal() {
        esconderTrava();
        if (!switchToPreviousInputMethod() && !switchToNextInputMethod(false)) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showInputMethodPicker();
            }
        }
    }

    // ------------------------------------------------------------------
    //                       gravar no campo
    // ------------------------------------------------------------------

    private Campo.Instantaneo foto() {
        Campo.Instantaneo i = new Campo.Instantaneo();
        i.ic = getCurrentInputConnection();
        i.fonte = fonte;
        i.original = original;
        i.novo = Campo.seguro(ed.texto(), multiLinha);
        i.cursor = ed.cursor();
        i.cursorOriginal = cursorOriginal;
        i.umAUm = umAUm;
        return i;
    }

    /**
     * O Android ou o app fecharam o teclado: grava depressa, sem conferir e
     * sem esperar. A gravação vai na fila do fio do campo, na ordem, antes de
     * qualquer leitura de um próximo campo. Se ainda lia o campo, grava como
     * inserção o que foi digitado enquanto isso.
     */
    private void fecharPeloSistema() {
        boolean estavaFechando = fechando;
        marcarSessao(false);
        principal.removeCallbacks(espelho);
        if (!estavaFechando) {
            concluirGrafia(new Frase());
            final Campo.Instantaneo i = foto();
            fio.fazer(new Runnable() {
                @Override
                public void run() {
                    StringBuilder log = new StringBuilder();
                    Campo.gravar(i, false, log);
                    anotar("fechado pelo sistema app=" + app + " " + log);
                }
            });
        }
        fila.clear();
        if (!estavaFechando) {
            fala.falar("teclado fechado");
            // A camada preta sai logo, sem esperar a fala; numa troca de campo
            // o teclado abre de novo antes disso e ela fica.
            principal.removeCallbacks(esconderSemSessao);
            principal.postDelayed(esconderSemSessao, TROCA_DE_CAMPO_MS);
        }
    }

    /** Fecha na hora e fala; a fala continua depois de a camada preta sair. */
    private void falarEFechar(String texto, boolean depoisTecladoNormal) {
        fala.falar(texto);
        fechar();
        if (depoisTecladoNormal) {
            tecladoNormal();
        }
    }

    /** O que fazer depois de gravar, de volta no fio dos toques. */
    private interface DepoisDeGravar {
        void ok();

        void falhou();
    }

    // Grava no fio do campo, conferindo. Enquanto isso, os toques são ignorados.
    private void gravarEDepois(final String motivo, final int acaoDeEnvio, final DepoisDeGravar depois) {
        fechando = true;
        principal.removeCallbacks(espelho);
        final Campo.Instantaneo i = foto();
        final int id = sessaoId;
        fio.fazer(new Runnable() {
            @Override
            public void run() {
                StringBuilder log = new StringBuilder();
                final boolean ok = Campo.gravar(i, true, log);
                boolean enviado = false;
                if (ok && acaoDeEnvio != 0) {
                    // Alguns apps conferem o texto logo antes de enviar.
                    SystemClock.sleep(100);
                    enviado = Envio.enviar(i.ic, acaoDeEnvio);
                    log.append(" enviar=").append(enviado);
                }
                anotar(motivo + " app=" + app + " " + log);
                final boolean fEnviado = enviado;
                principal.post(new Runnable() {
                    @Override
                    public void run() {
                        fechando = false;
                        boolean sucesso = ok && (acaoDeEnvio == 0 || fEnviado);
                        if (sucesso) {
                            original = i.novo;
                            depois.ok();
                        } else if (id == sessaoId) {
                            depois.falhou();
                        }
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------
    //                         digitar células
    // ------------------------------------------------------------------

    /**
     * Enquanto o campo é lido, digitar não precisa esperar: o texto fica na
     * memória, é ecoado na hora e entra no campo quando a leitura chega. Só
     * espera o que depende do texto do campo (navegar, ler, apagar além do
     * que foi digitado, gravar), e tudo o que vier depois de algo na fila.
     */
    private boolean jaDuranteLeitura(Gesto g) {
        if (!fila.isEmpty()) {
            return false;
        }
        if (g == null || g == Gesto.ESPACO || g == Gesto.NOVA_LINHA) {
            return true;
        }
        // Apagar o que acabou de ser digitado; no modo um a um, não, porque a
        // posição no campo só é conhecida depois da leitura.
        return g == Gesto.APAGAR_CARACTERE && !umAUm && ed.tamanho() > 0 && !ed.focado();
    }

    @Override
    public void celula(final int pontos) {
        if (!sessao || fechando) {
            return;
        }
        if (carregando && !jaDuranteLeitura(null)) {
            fila.add(new Runnable() {
                @Override
                public void run() {
                    celula(pontos);
                }
            });
            return;
        }
        if (pontos == PONTO_5) {
            // O ponto 5 sozinho é espaço (às vezes o Android não vê o deslize).
            gesto(Gesto.ESPACO);
            return;
        }
        ultimoGesto = null;
        Grafia.Resultado r = grafia.celula(pontos);
        Frase f = new Frase();
        if (r.invalida) {
            f.junta("inválida");
        }
        if (r.aviso != null) {
            f.junta(r.aviso);
        }
        if (!r.texto.isEmpty()) {
            inserirDigitado(r.texto, f);
        } else if (r.pendente && r.provisorio != null && ecoCaracteres()) {
            f.caractere(r.provisorio.charAt(0));
        }
        falarMedido(f, "celula");
    }

    private boolean ecoCaracteres() {
        int e = prefs.eco();
        return e == Preferencias.ECO_CARACTERES || e == Preferencias.ECO_AMBOS;
    }

    private boolean ecoPalavras() {
        int e = prefs.eco();
        return e == Preferencias.ECO_PALAVRAS || e == Preferencias.ECO_AMBOS;
    }

    // Maiúscula automática no começo de frase, como o campo pede.
    private String maiusculaAutomatica(String texto) {
        if (texto.isEmpty() || !Character.isLowerCase(texto.charAt(0))) {
            return texto;
        }
        boolean caps;
        if (fonte == Campo.FONTE_NENHUMA && ed.cursor() == 0) {
            caps = (capsIniciais & capsPedidos) != 0;
        } else {
            // Olha o texto sem copiá-lo: isto roda a cada caractere.
            caps = capsPedidos != 0
                    && TextUtils.getCapsMode(ed.sequencia(), ed.cursor(), capsPedidos) != 0;
        }
        if (!caps) {
            return texto;
        }
        return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }

    /** Insere texto digitado: eco, ortografia e, no modo um a um, o campo. */
    private void inserirDigitado(String texto, Frase f) {
        texto = maiusculaAutomatica(texto);
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            ed.inserir(String.valueOf(c));
            boolean terminou = !(Ortografia.noAlfabeto(c) || Py.isalnum(c));
            boolean falouPalavra = false;
            if (terminou && ecoPalavras()) {
                String w = ed.palavraAntesDe(ed.cursor() - 1);
                if (w != null) {
                    f.junta(w);
                    falouPalavra = true;
                }
            }
            // Depois da palavra ecoada, o espaço fica calado.
            if (ecoCaracteres() && !(falouPalavra && c == ' ')) {
                f.caractere(c);
            }
            if (terminou) {
                verificarDepoisDeDigitar(c);
            }
        }
        if (umAUm) {
            final String t = texto;
            final boolean ml = multiLinha;
            aoVivo("digitar", new Operacao() {
                @Override
                public void fazer(InputConnection ic) {
                    for (int i = 0; i < t.length(); i++) {
                        char c = t.charAt(i);
                        if (c == '\n') {
                            ic.commitText(Campo.seguro("\n", ml), 1);
                        } else {
                            Campo.digitar(ic, c);
                        }
                    }
                }
            });
        }
        grafia.anterior(ed.anterior());
    }

    // O mesmo que o errada_ao_digitar do editor: a palavra que o caractere
    // terminou está errada?
    private void verificarDepoisDeDigitar(char c) {
        int pos = ed.cursor();
        Ortografia.Palavra p;
        if (c == '\n') {
            String linha = ed.linhaDe(pos - 1);
            p = Ortografia.palavraAntes(linha, linha.length());
        } else {
            p = Ortografia.palavraTerminada(ed.linhaDe(pos), ed.colunaDe(pos));
        }
        if (p == null) {
            return;
        }
        if (orto == null) {
            palavraAguardandoDicionario = p.texto;
            return;
        }
        if (errada(p.texto)) {
            som.errada();
        }
    }

    private boolean errada(String palavra) {
        Ortografia o = orto;
        return o != null && !o.certa(palavra);
    }

    // Resolve a célula pendente antes de qualquer gesto.
    private void concluirGrafia(Frase f) {
        Grafia.Resultado r = grafia.concluir();
        if (r.invalida) {
            f.junta("inválida");
        }
        if (!r.texto.isEmpty()) {
            inserirDigitado(r.texto, new Frase());
        }
    }

    // ------------------------------------------------------------------
    //                              gestos
    // ------------------------------------------------------------------

    @Override
    public void gesto(final Gesto g) {
        if (!sessao || fechando) {
            return;
        }
        if (carregando && !jaDuranteLeitura(g)) {
            fila.add(new Runnable() {
                @Override
                public void run() {
                    gesto(g);
                }
            });
            return;
        }
        long agora = SystemClock.uptimeMillis();
        long janela = g == Gesto.ESPACO ? ESPACO_DUPLO_MS : DUAS_VEZES_MS;
        boolean duplo = g == ultimoGesto && agora - ultimoGestoEm < janela;
        ultimoGesto = duplo ? null : g;
        ultimoGestoEm = agora;
        if (g.exigeDuasVezes() && !duplo) {
            falarMedido(new Frase("de novo"), g.name() + " primeira vez");
            return;
        }
        Frase f = new Frase();
        if (g != Gesto.ESPACO || !duplo) {
            concluirGrafia(f);
        }
        switch (g) {
        case ESPACO:
            espaco(duplo, f);
            break;
        case NOVA_LINHA:
            novaLinha(f);
            break;
        case APAGAR_CARACTERE:
            apagar(ed.apagarCaractere(), f);
            break;
        case APAGAR_PALAVRA:
            apagar(ed.apagarPalavra(), f);
            break;
        case APAGAR_LINHA:
            apagar(ed.apagarLinha(), f);
            break;
        case APAGAR_TUDO:
            apagar(ed.apagarTudo(), f);
            break;
        case PROXIMO_CARACTERE:
        case CARACTERE_ANTERIOR:
            moverCaractere(g == Gesto.PROXIMO_CARACTERE ? 1 : -1, f);
            break;
        case PROXIMA_PALAVRA:
        case PALAVRA_ANTERIOR:
            moverPalavra(g == Gesto.PROXIMA_PALAVRA ? 1 : -1, f);
            break;
        case PROXIMA_LINHA:
        case LINHA_ANTERIOR:
            moverLinha(g == Gesto.PROXIMA_LINHA ? 1 : -1, f);
            break;
        case INICIO_DO_TEXTO:
            if (podeNavegar(f)) {
                ed.inicio();
                posicionar();
                f.junta("início do texto");
                String c = ed.caractereAtual();
                if (c != null) {
                    f.caractere(c.charAt(0));
                }
            }
            break;
        case FIM_DO_TEXTO:
            if (podeNavegar(f)) {
                ed.fim();
                posicionar();
                f.junta("fim do texto");
            }
            break;
        case LER_CARACTERE:
            if (podeNavegar(f)) {
                String c = ed.caractereAtual();
                if (c == null) {
                    f.junta("texto vazio");
                } else {
                    f.caractere(c.charAt(0));
                }
            }
            break;
        case LER_PALAVRA:
            if (podeNavegar(f)) {
                String w = ed.palavraAtual();
                f.junta(w == null ? "sem palavra" : w);
                if (erradaNaReferencia() != -1) {
                    som.errada();
                }
            }
            break;
        case LER_LINHA:
            if (podeNavegar(f)) {
                String l = ed.linhaAtual();
                f.junta(l.isEmpty() ? "linha vazia" : l);
                verificarDepois = l;
            }
            break;
        case LER_TUDO:
            if (podeNavegar(f)) {
                String t = ed.texto();
                f.junta(t.isEmpty() ? "texto vazio" : t);
                verificarDepois = t;
            }
            break;
        case ECO:
            int e = prefs.proximoEco();
            f.junta(e == Preferencias.ECO_NADA ? "eco desligado"
                    : e == Preferencias.ECO_CARACTERES ? "eco de caracteres"
                    : e == Preferencias.ECO_PALAVRAS ? "eco de palavras"
                    : "eco de caracteres e palavras");
            break;
        case PROXIMA_SUGESTAO:
        case SUGESTAO_ANTERIOR:
            sugerir(g == Gesto.PROXIMA_SUGESTAO ? 1 : -1, f);
            break;
        case COPIAR_TUDO:
            copiarTudo(f);
            break;
        case COLAR:
            colar(f);
            break;
        case CONTAR:
            f.junta(ed.linhas() + " linhas, " + ed.palavras() + " palavras, "
                    + ed.tamanho() + " caracteres");
            break;
        case MODO_ENTREGA:
            alternarModo(f);
            break;
        case TECLADO_NORMAL:
            gravarEDepois("teclado normal", 0, new DepoisDeGravar() {
                @Override
                public void ok() {
                    falarEFechar("teclado normal", true);
                }

                @Override
                public void falhou() {
                    fala.falar("Não consegui gravar o texto no campo");
                }
            });
            break;
        case ENVIAR:
            enviar(f);
            break;
        case FECHAR:
            fecharPorGesto(f);
            break;
        default:
        }
        grafia.reiniciar(ed.anterior());
        falarMedido(f, g.name());
        verificarDepoisDeFalar();
    }

    // Trechos longos (linha, texto todo) têm a ortografia verificada num fio
    // de fundo, depois de a fala começar: a leitura não espera a verificação.
    private void verificarDepoisDeFalar() {
        final String t = verificarDepois;
        verificarDepois = null;
        if (t == null || orto == null) {
            return;
        }
        final int id = sessaoId;
        fundo.post(new Runnable() {
            @Override
            public void run() {
                if (temErrada(t)) {
                    principal.post(new Runnable() {
                        @Override
                        public void run() {
                            if (id == sessaoId && sessao) {
                                som.errada();
                            }
                        }
                    });
                }
            }
        });
    }

    @Override
    public void gestoDesconhecido() {
        if (sessao && !fechando) {
            fala.falar("gesto desconhecido");
        }
    }

    private void espaco(boolean duplo, Frase f) {
        int c = ed.cursor();
        if (duplo && c >= 2 && ed.charAt(c - 1) == ' ' && Py.isalnum(ed.charAt(c - 2))) {
            // Dois espaços depressa: ponto final e espaço.
            ed.trocar(c - 1, c, ". ");
            if (umAUm) {
                aoVivo("ponto final", new Operacao() {
                    @Override
                    public void fazer(InputConnection ic) {
                        Teclas.apagarParaTras(ic);
                        Campo.digitar(ic, '.');
                        Campo.digitar(ic, ' ');
                    }
                });
            }
            f.junta("ponto final");
            return;
        }
        inserirDigitado(" ", f);
    }

    private void novaLinha(Frase f) {
        if (multiLinha) {
            inserirDigitado("\n", f);
        } else {
            f.junta("campo de uma linha");
            inserirDigitado(" ", f);
        }
    }

    private void apagar(final Editor.Trecho t, Frase f) {
        if (t == null) {
            if (umAUm && fonte == Campo.FONTE_NENHUMA) {
                // O campo tem texto que o teclado não conhece: apaga mesmo assim.
                aoVivo("apagar", new Operacao() {
                    @Override
                    public void fazer(InputConnection ic) {
                        Teclas.apagarParaTras(ic);
                    }
                });
                f.junta("apagado");
                return;
            }
            f.junta("nada para apagar");
            return;
        }
        if (umAUm) {
            aoVivo("apagar", new Operacao() {
                @Override
                public void fazer(InputConnection ic) {
                    ic.setSelection(t.fim, t.fim);
                    int n = t.fim - t.inicio;
                    if (n == 1) {
                        Teclas.apagarParaTras(ic);
                    } else {
                        ic.deleteSurroundingText(n, 0);
                    }
                }
            });
        }
        f.junta("apagado " + Nomes.trecho(t.texto));
    }

    // No modo um a um, a memória é o espelho do campo; só não dá para
    // navegar quando o campo não informa o texto.
    private boolean podeNavegar(Frase f) {
        if (umAUm && fonte == Campo.FONTE_NENHUMA) {
            f.junta("este campo não informa o texto");
            return false;
        }
        return true;
    }

    private void posicionar() {
        if (umAUm) {
            final int c = ed.cursor();
            aoVivo("posicionar", new Operacao() {
                @Override
                public void fazer(InputConnection ic) {
                    ic.setSelection(c, c);
                }
            });
        }
    }

    private void moverCaractere(int dir, Frase f) {
        if (!podeNavegar(f)) {
            return;
        }
        int antes = erradaNaReferencia();
        String c = ed.moverCaractere(dir);
        posicionar();
        if (c == null) {
            f.junta(dir > 0 ? "fim do texto" : "início do texto");
            return;
        }
        f.caractere(c.charAt(0));
        int depois = erradaNaReferencia();
        // Toca ao entrar numa palavra errada e ao sair dela.
        if (antes != depois && (antes != -1 || depois != -1)) {
            som.errada();
        }
    }

    private void moverPalavra(int dir, Frase f) {
        if (!podeNavegar(f)) {
            return;
        }
        String w = ed.moverPalavra(dir);
        posicionar();
        if (w == null) {
            f.junta(dir > 0 ? "fim do texto" : "início do texto");
            return;
        }
        f.junta(w);
        if (erradaNaReferencia() != -1) {
            som.errada();
        }
    }

    private void moverLinha(int dir, Frase f) {
        if (!podeNavegar(f)) {
            return;
        }
        String l = ed.moverLinha(dir);
        posicionar();
        if (l == null) {
            f.junta(dir > 0 ? "última linha" : "primeira linha");
            return;
        }
        f.junta(l.isEmpty() ? "linha vazia" : l);
        verificarDepois = l;
    }

    /** O início da palavra errada que contém a referência, ou -1. */
    private int erradaNaReferencia() {
        int r = ed.referencia();
        if (r < 0 || orto == null) {
            return -1;
        }
        String linha = ed.linhaDe(r);
        int col = ed.colunaDe(r);
        Ortografia.Palavra p = Ortografia.palavraEm(linha, col);
        if (p == null || !errada(p.texto)) {
            return -1;
        }
        return r - col + p.inicio;
    }

    private boolean temErrada(String texto) {
        if (orto == null) {
            return false;
        }
        for (String linha : texto.split("\n", -1)) {
            for (Ortografia.Palavra p : Ortografia.palavrasDaLinha(linha)) {
                if (errada(p.texto)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    //                            sugestões
    // ------------------------------------------------------------------

    private void limparSugestoes() {
        sugLista = null;
        sugDosvox = false;
        sugIndice = -1;
    }

    // Calcula no fio de fundo as sugestões do Dosvox da palavra, para estarem
    // prontas quando as do braille acabarem.
    private void calcularDosvox(final String palavra) {
        final Ortografia o = orto;
        if (o == null) {
            return;
        }
        fundo.post(new Runnable() {
            @Override
            public void run() {
                dosvox = new Object[] { palavra, o.alternativas(palavra) };
            }
        });
    }

    // Acrescenta as sugestões do Dosvox, só quando as do braille acabaram.
    private void acrescentarDosvox() {
        if (sugDosvox) {
            return;
        }
        sugDosvox = true;
        Object[] pronto = dosvox;
        @SuppressWarnings("unchecked")
        List<String> alternativas = pronto != null && sugPalavra.equals(pronto[0])
                ? (List<String>) pronto[1]
                : orto.alternativas(sugPalavra); // ainda não ficou pronto: calcula agora
        for (String s : alternativas) {
            if (!s.equals(sugPalavra) && !sugLista.contains(s)) {
                sugLista.add(s);
            }
        }
    }

    private void sugerir(int dir, Frase f) {
        if (!podeNavegar(f)) {
            return;
        }
        if (orto == null) {
            f.junta("dicionário ainda carregando");
            return;
        }
        if (sugLista == null || sugVersao != ed.versao()) {
            int[] r = ed.palavraDaReferencia();
            if (r == null && !ed.focado()) {
                // A palavra que acabou de ser escrita, antes do espaço.
                r = ed.palavraAntesDoCursor();
            }
            if (r == null) {
                f.junta("sem palavra");
                limparSugestoes();
                return;
            }
            sugInicio = r[0];
            sugFim = r[1];
            sugPalavra = ed.trecho(r[0], r[1]);
            sugLista = new ArrayList<String>();
            for (String s : Sugestoes.porUmPonto(sugPalavra, orto)) {
                if (!s.equals(sugPalavra) && !sugLista.contains(s)) {
                    sugLista.add(s);
                }
            }
            sugDosvox = false;
            sugIndice = -1;
            sugVersao = ed.versao();
            calcularDosvox(sugPalavra);
        }
        if (dir > 0) {
            if (sugIndice + 1 >= sugLista.size()) {
                acrescentarDosvox();
            }
            sugIndice++;
            if (sugIndice >= sugLista.size()) {
                sugIndice = -1;
            }
        } else {
            if (sugIndice == -1) {
                acrescentarDosvox();
            }
            sugIndice--;
            if (sugIndice < -1) {
                sugIndice = sugLista.size() - 1;
            }
        }
        if (sugLista.isEmpty()) {
            f.junta("sem sugestões");
            sugIndice = -1;
            return;
        }
        final String nova = sugIndice == -1 ? sugPalavra : sugLista.get(sugIndice);
        final int ini = sugInicio;
        final int fimAntigo = sugFim;
        int cursorAntes = ed.cursor();
        boolean focoAntes = ed.focado();
        ed.trocar(ini, fimAntigo, nova);
        sugFim = ini + nova.length();
        // O cursor fica onde estava (por exemplo, depois do espaço).
        final int cursorNovo = cursorAntes >= fimAntigo
                ? cursorAntes + nova.length() - (fimAntigo - ini) : sugFim;
        ed.moverPara(cursorNovo, focoAntes && cursorAntes >= fimAntigo);
        sugVersao = ed.versao();
        if (umAUm) {
            aoVivo("sugestao", new Operacao() {
                @Override
                public void fazer(InputConnection ic) {
                    ic.setSelection(fimAntigo, fimAntigo);
                    ic.deleteSurroundingText(fimAntigo - ini, 0);
                    ic.commitText(nova, 1);
                    ic.setSelection(cursorNovo, cursorNovo);
                }
            });
        }
        f.junta(sugIndice == -1 ? "original, " + nova : nova);
    }

    // ------------------------------------------------------------------
    //                    copiar, colar, modo, enviar, fechar
    // ------------------------------------------------------------------

    private void copiarTudo(Frase f) {
        if (telaBloqueada()) {
            f.junta("indisponível na tela de bloqueio");
            return;
        }
        String t = ed.texto();
        if (t.isEmpty()) {
            f.junta("texto vazio");
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText("BrailleBrasil", t);
        EditorInfo info = getCurrentInputEditorInfo();
        if (info != null && senha(info.inputType)) {
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }
        cm.setPrimaryClip(clip);
        f.junta("texto copiado");
    }

    private static boolean senha(int tipo) {
        int v = tipo & (InputType.TYPE_MASK_CLASS | InputType.TYPE_MASK_VARIATION);
        return v == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
                || v == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
                || v == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                || v == (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    }

    private void colar(Frase f) {
        if (telaBloqueada()) {
            f.junta("indisponível na tela de bloqueio");
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData clip = cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            f.junta("área de transferência vazia");
            return;
        }
        CharSequence cs = clip.getItemAt(0).coerceToText(this);
        final String t = cs == null ? "" : Campo.seguro(latin1.converter(cs.toString()), multiLinha);
        if (t.isEmpty()) {
            f.junta("área de transferência vazia");
            return;
        }
        ed.inserir(t);
        if (umAUm) {
            aoVivo("colar", new Operacao() {
                @Override
                public void fazer(InputConnection ic) {
                    ic.commitText(t, 1);
                }
            });
        }
        f.junta("colado");
    }

    private void alternarModo(Frase f) {
        if (app == null) {
            return;
        }
        boolean agora = prefs.alternarUmAUm(app);
        if (agora) {
            // Leva ao campo, caractere a caractere e em segundo plano, o que
            // ainda está só na memória.
            final String novo = Campo.seguro(ed.texto(), multiLinha);
            final String orig = original;
            final int cur = ed.cursor();
            if (fonte == Campo.FONTE_NENHUMA) {
                if (!novo.isEmpty()) {
                    final boolean ml = multiLinha;
                    aoVivo("entregar pendente", new Operacao() {
                        @Override
                        public void fazer(InputConnection ic) {
                            for (int i = 0; i < novo.length(); i++) {
                                char c = novo.charAt(i);
                                if (c == '\n') {
                                    ic.commitText(Campo.seguro("\n", ml), 1);
                                } else {
                                    Campo.digitar(ic, c);
                                }
                            }
                        }
                    });
                }
            } else if (!novo.equals(orig)) {
                aoVivo("entregar pendente", new Operacao() {
                    @Override
                    public void fazer(InputConnection ic) {
                        Campo.gravarUmAUm(ic, orig, novo, cur);
                    }
                });
                original = novo;
            }
            umAUm = true;
            falhou = false;
            f.junta("entrega um a um neste aplicativo");
            atualizarSuspensao();
        } else {
            // A memória já é o espelho do campo: não precisa reler nada.
            umAUm = false;
            principal.removeCallbacks(espelho);
            if (fonte == Campo.FONTE_NENHUMA) {
                // Tudo já foi entregue; a memória recomeça vazia para não
                // entregar de novo.
                ed.definir("", 0);
            }
            original = Campo.seguro(ed.texto(), multiLinha);
            cursorOriginal = ed.cursor();
            f.junta("entrega de uma vez neste aplicativo");
            atualizarSuspensao();
        }
    }

    private void enviar(Frase f) {
        final int acao = Envio.acao(getCurrentInputEditorInfo());
        if (acao == 0) {
            f.junta("este campo não tem ação de enviar");
            return;
        }
        gravarEDepois("enviar", acao, new DepoisDeGravar() {
            @Override
            public void ok() {
                falarEFechar("enviado, teclado fechado", false);
            }

            @Override
            public void falhou() {
                fala.falar("Não enviei: não consegui gravar o texto no campo, ou o campo recusou o envio");
            }
        });
    }

    private void fecharPorGesto(Frase f) {
        if (falhou) {
            // Segunda tentativa depois de uma falha: fecha sem gravar.
            falarEFechar("fechado sem gravar, teclado fechado", false);
            return;
        }
        gravarEDepois("fechar", 0, new DepoisDeGravar() {
            @Override
            public void ok() {
                falarEFechar("teclado fechado", false);
            }

            @Override
            public void falhou() {
                falhou = true;
                fala.falar("Não consegui gravar o texto no campo. Mude a entrega e feche de novo, ou feche de novo para descartar");
            }
        });
    }

    // ------------------------------------------------------------------
    //                          calibração e toques
    // ------------------------------------------------------------------

    // A medição do último toque, para o registro.
    private int medDedos;
    private long medAtraso;
    private long medDuracao;
    private long medFim;

    @Override
    public void medida(int dedos, long atrasoMaximo, long duracao, long fimDoToque) {
        medDedos = dedos;
        medAtraso = atrasoMaximo;
        medDuracao = duracao;
        medFim = fimDoToque;
    }

    // Fala e, com o registro ligado, anota os tempos do toque e da fala.
    private void falarMedido(Frase f, String rotulo) {
        if (!prefs.registro() || medFim == 0) {
            fala.falar(f);
            return;
        }
        anotar("toque " + rotulo + " dedos=" + medDedos + " duracao=" + medDuracao
                + "ms entrega_mais_lenta=" + medAtraso + "ms reconhecido="
                + (SystemClock.uptimeMillis() - medFim) + "ms depois do dedo sair"
                + (f.vazia() ? " sem fala" : ""));
        fala.falar(f, rotulo, medFim);
    }

    @Override
    public void calibrandoSegundaMao() {
        fala.falar("Agora os três dedos da mão direita");
    }

    @Override
    public void calibrado(boolean invertido) {
        fala.falar(invertido ? "Teclado calibrado, aparelho de cabeça para baixo" : "Teclado calibrado");
    }

    @Override
    public void erroCalibracao() {
        fala.falar("Não consegui calibrar. Tente de novo");
    }

    @Override
    public void toqueTomadoPeloSistema() {
        fala.falar("O celular tomou um toque de três dedos. Desligue os gestos de três dedos do sistema, como a captura de tela");
    }

    @Override
    public void exploracao(boolean entrou) {
        ServicoTela s = ServicoTela.ativo();
        if (viaServico && s != null) {
            s.reafirmarLogo();
        } else if (entrou && !avisouExploracao) {
            avisouExploracao = true;
            fala.falar("O leitor de tela está com os toques. Ative o serviço de acessibilidade do BrailleBrasil");
        }
    }

    @Override
    public void fimDoToque() {
        ServicoTela s = ServicoTela.ativo();
        if (viaServico && s != null) {
            s.depoisDoToque();
        }
    }

    /** Classe de combinação e transliteração vindas do Android. */
    private static final class UnicodeAndroid implements Latin1.Unicode {
        private android.icu.text.Transliterator tr;

        @Override
        public int combinacao(int cp) {
            return android.icu.lang.UCharacter.getCombiningClass(cp);
        }

        @Override
        public String transliterar(String s) {
            try {
                if (tr == null) {
                    tr = android.icu.text.Transliterator.getInstance("Any-Latin; Latin-ASCII");
                }
                return tr.transliterate(s);
            } catch (RuntimeException e) {
                return null;
            }
        }
    }
}
