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

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.Toast;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

/** A tela do aplicativo. */
public final class MainActivity extends Activity {

    static final String CREDITOS =
            "Projeto e adaptação: Lucas Antonio Ferreira de Oliveira.\n\n"
            + "Baseado no Soft Braille Keyboard, criado por Daniel Dalton, na versão de "
            + "Prateek Kumar (Glowing-Radiant), com contribuição de Hrvoje Katić. "
            + "O Soft Braille Keyboard é distribuído sob a licença Apache, versão 2.0.\n\n"
            + "Verificador ortográfico e dicionários do Dosvox, do Núcleo de Computação "
            + "Eletrônica da UFRJ, hoje Instituto Tércio Pacitti. O Dosvox nasceu do trabalho "
            + "de Marcelo Pimentel, sob a coordenação do professor José Antonio Borges, e é "
            + "software livre, distribuído segundo a licença GPL.\n\n"
            + "Dicionário: um trabalho iniciado pelos saudosos Glauco Férius Constantino de "
            + "Oliveira e Paulo Felicíssimo Ferreira e continuado por Lucas Antonio, "
            + "Glenda Ulhôa e Neiva Kimera.\n\n"
            + "Porte do verificador e da conversão para o Latin-1: Lucas Antonio Ferreira "
            + "de Oliveira.\n\n"
            + "Som de palavra errada: do NVDA, de NV Access e colaboradores, sob a GNU "
            + "General Public License, versão 2 ou posterior.\n\n"
            + "Tabela braille: segundo a Grafia Braille para a Língua Portuguesa.";

    static final String LICENCA =
            "BrailleBrasil é software livre: você pode redistribuí-lo e modificá-lo sob os "
            + "termos da GNU General Public License, publicada pela Free Software Foundation, "
            + "versão 3 da licença ou, a seu critério, qualquer versão posterior. "
            + "Este programa é distribuído na esperança de que seja útil, mas SEM NENHUMA "
            + "GARANTIA, sem sequer a garantia implícita de COMERCIABILIDADE ou de ADEQUAÇÃO "
            + "A UM PROPÓSITO ESPECÍFICO. Veja a licença para mais detalhes.\n\n"
            + "Copyright (C) 2026 Lucas Antonio Ferreira de Oliveira. "
            + "Partes copyright (C) 2016 dos autores do Soft Braille Keyboard, sob a licença "
            + "Apache, versão 2.0.";

    static final String ANIMAIS =
            "Se este aplicativo é útil para você, peço que ajude os animais. Não maltrate. "
            + "Não seja indiferente à dor deles. Dê alimento aos animais abandonados, apoie "
            + "os abrigos, doe um saco de ração, adote com amor e pratique a guarda "
            + "responsável. Eles são nossos irmãos.";

    private LinearLayout raiz;
    private TextView estadoTeclado;
    private TextView estadoPadrao;
    private TextView estadoServico;
    private LinearLayout listaApps;
    private Preferencias prefs;

    @Override
    protected void onCreate(Bundle salvo) {
        super.onCreate(salvo);
        Preferencias.migrar(this);
        prefs = new Preferencias(this);
        ScrollView rolagem = new ScrollView(this);
        raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        int m = dp(16);
        raiz.setPadding(m, m, m, m);
        rolagem.addView(raiz);
        // A janela respeita as barras do sistema.
        rolagem.setFitsSystemWindows(true);
        setContentView(rolagem);

        titulo("BrailleBrasil", 26);
        texto("Teclado braille integral em português, para usar com o leitor de tela.");

        titulo("Ativação", 20);
        estadoTeclado = texto("");
        botao("Ativar o teclado BrailleBrasil", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
            }
        });
        estadoPadrao = texto("");
        botao("Escolher o teclado em uso", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                imm.showInputMethodPicker();
            }
        });
        estadoServico = texto("");
        botao("Ativar o serviço de acessibilidade do BrailleBrasil", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ServicoTela.abrirConfiguracoes(MainActivity.this);
            }
        });
        texto("O serviço de acessibilidade faz o teclado ocupar a tela inteira, travada, "
                + "inclusive a barra de notificações e os três botões, e deixa os toques chegarem "
                + "ao teclado sem passar pelo leitor de tela. Também lê os campos que não entregam "
                + "o texto ao teclado. Se o botão de ativar estiver desabilitado, abra Configurações, "
                + "Apps, BrailleBrasil, o menu de mais opções, e escolha Permitir configurações "
                + "restritas.");

        titulo("Campo de treino", 20);
        EditText treino = new EditText(this);
        treino.setHint("Toque duas vezes aqui para digitar");
        treino.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        treino.setMinLines(3);
        raiz.addView(treino);

        titulo("Entrega um a um", 20);
        texto("Por padrão o texto vai para o campo de uma vez, quando o teclado fecha. "
                + "Nestes aplicativos ele vai um caractere por vez, como num teclado físico:");
        listaApps = new LinearLayout(this);
        listaApps.setOrientation(LinearLayout.VERTICAL);
        raiz.addView(listaApps);

        titulo("Voz e leitor de tela", 20);
        texto("Suspender o leitor de tela enquanto o teclado está aberto. Assim só a voz do "
                + "teclado fala, sem nada do leitor de tela por cima, e os toques chegam mais "
                + "depressa. O teclado desliga o leitor pelo atalho de acessibilidade, o mesmo "
                + "de segurar os dois botões de volume, e o religa ao fechar. Para funcionar, "
                + "o serviço de acessibilidade do BrailleBrasil precisa estar ligado, o leitor "
                + "de tela precisa ser o único serviço nesse atalho, e o atalho precisa já ter "
                + "sido usado uma vez, para o Android não pedir confirmação. Com o Jieshuo, "
                + "deixe em Nunca. Se algum dia o leitor não voltar, segure os dois botões de "
                + "volume por alguns segundos.");
        grupo(new String[] { "Nunca", "Só nos aplicativos com entrega um a um", "Sempre" },
                prefs.suspender(), new Escolha() {
                    @Override
                    public void escolheu(int i) {
                        prefs.suspender(i);
                        ServicoTela.esquecerFalha();
                    }
                });
        texto("Motor de voz do teclado. Um motor diferente do que o leitor de tela usa evita "
                + "que uma fala espere a outra. A voz, a velocidade e o tom se ajustam nas "
                + "configurações do próprio motor, ou em Configurações, Acessibilidade, Saída "
                + "de texto para voz.");
        final List<ResolveInfo> motores = getPackageManager().queryIntentServices(
                new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0);
        String[] nomes = new String[motores.size() + 1];
        nomes[0] = "Padrão do sistema";
        int atual = 0;
        for (int i = 0; i < motores.size(); i++) {
            ResolveInfo ri = motores.get(i);
            nomes[i + 1] = ri.loadLabel(getPackageManager()).toString();
            if (ri.serviceInfo.packageName.equals(prefs.motor())) {
                atual = i + 1;
            }
        }
        grupo(nomes, atual, new Escolha() {
            @Override
            public void escolheu(int i) {
                prefs.motor(i == 0 ? "" : motores.get(i - 1).serviceInfo.packageName);
            }
        });

        titulo("Registro de tempos", 20);
        texto("Para achar campos e aplicativos problemáticos. Anota o aplicativo, o tipo do "
                + "campo, cada leitura e gravação, quanto tempo levou e se deu certo. Nunca anota "
                + "o texto digitado. Fica só no aparelho até você compartilhar.");
        final CheckBox registro = new CheckBox(this);
        registro.setText("Registrar tempos");
        registro.setChecked(prefs.registro());
        registro.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean ligado) {
                prefs.registro(ligado);
            }
        });
        raiz.addView(registro);
        botao("Compartilhar o registro", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String r = Registro.ler(MainActivity.this);
                if (r.isEmpty()) {
                    Toast.makeText(MainActivity.this, "O registro está vazio", Toast.LENGTH_LONG).show();
                    return;
                }
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_SUBJECT, "Registro do BrailleBrasil");
                i.putExtra(Intent.EXTRA_TEXT, r);
                startActivity(Intent.createChooser(i, "Compartilhar o registro"));
            }
        });
        botao("Apagar o registro", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Registro.apagar(MainActivity.this);
                Toast.makeText(MainActivity.this, "Registro apagado", Toast.LENGTH_LONG).show();
            }
        });

        titulo("Gestos", 20);
        texto("Segure o celular deitado, com a tela virada para fora. Direita é em direção "
                + "à mão direita. Os deslizes valem quando o primeiro dedo sai da tela. Nos "
                + "gestos de segurar um ponto, dá para deslizar outro dedo várias vezes sem "
                + "soltar o ponto segurado.");
        for (Gesto g : Gesto.values()) {
            texto(g.acao + ": " + g.comoFazer);
        }
        titulo("Observações", 20);
        texto("O ponto 3 é sempre ponto; o apóstrofo é o ponto 6.");
        texto("Depois do sinal de número, de a até j são algarismos e as outras letras são "
                + "inválidas; os sinais de conta e a pontuação não encerram o número. O número só "
                + "acaba com espaço, nova linha ou o sinal de maiúscula. O sinal de número duas "
                + "vezes é a cerquilha.");
        texto("O teclado só escreve caracteres do Latin-1. O texto que já estava no campo é "
                + "convertido ao abrir o teclado: emojis somem e o que não é Latin-1 é trocado "
                + "pelo equivalente.");
        texto("Os sinais soltos de acento (til, circunflexo, grave, agudo e trema) não são "
                + "digitados: a célula é anunciada como inválida.");
        texto("O teclado só envia com o gesto de enviar, feito duas vezes. Nenhuma tecla "
                + "envia, e em campo de uma linha a nova linha vira espaço.");
        texto("Funciona também antes do primeiro desbloqueio, na tela de bloqueio, se o leitor "
                + "de tela estiver ativo nela. Ali, copiar e colar ficam desligados.");
        texto("Quando a palavra está errada, toca um som: ao terminar de digitá-la e ao "
                + "entrar, sair ou passar por ela.");
        texto("Se não houver leitor de tela ligado, o teclado passa para o teclado normal, a "
                + "não ser que tenha sido ele mesmo a suspender o leitor.");
        texto("O teclado fala com a própria voz, pelo motor de voz escolhido acima, no "
                + "volume de acessibilidade. Uma fala só é cortada por outra fala do teclado, "
                + "nunca por um toque; cada fala do teclado pede ao leitor de tela que se cale. "
                + "As letras maiúsculas são faladas em tom mais agudo.");

        titulo("Créditos", 20);
        texto(CREDITOS);

        titulo("Licença", 20);
        texto(LICENCA);
        botao("Ler a GNU General Public License, versão 3", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                abrirLicenca(true);
            }
        });
        botao("Ler a licença Apache, versão 2.0", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                abrirLicenca(false);
            }
        });

        titulo("Um pedido", 20);
        texto(ANIMAIS);
    }

    @Override
    protected void onResume() {
        super.onResume();
        atualizar();
    }

    private void atualizar() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        String meu = new ComponentName(this, TecladoIME.class).flattenToShortString();
        String meuLongo = new ComponentName(this, TecladoIME.class).flattenToString();
        boolean ativado = false;
        List<InputMethodInfo> l = imm.getEnabledInputMethodList();
        for (InputMethodInfo i : l) {
            if (i.getId().equals(meu) || i.getId().equals(meuLongo)) {
                ativado = true;
            }
        }
        estadoTeclado.setText(ativado ? "O teclado está ativado." : "O teclado não está ativado.");
        String padrao = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.DEFAULT_INPUT_METHOD);
        boolean emUso = meu.equals(padrao) || meuLongo.equals(padrao);
        estadoPadrao.setText(emUso ? "O BrailleBrasil é o teclado em uso."
                : "O BrailleBrasil não é o teclado em uso.");
        estadoServico.setText(ServicoTela.ligadoNasConfiguracoes(this)
                ? "O serviço de acessibilidade está ligado."
                : "O serviço de acessibilidade está desligado.");

        listaApps.removeAllViews();
        if (prefs.appsUmAUm().isEmpty()) {
            TextView t = new TextView(this);
            t.setText("Nenhum aplicativo.");
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            listaApps.addView(t);
        }
        for (final String app : prefs.appsUmAUm()) {
            Button b = new Button(this);
            b.setText("Voltar ao padrão: " + nomeDoApp(app));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.voltarAoPadrao(app);
                    atualizar();
                }
            });
            listaApps.addView(b);
        }
    }

    private String nomeDoApp(String pacote) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pacote, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pacote;
        }
    }

    private void abrirLicenca(boolean gpl) {
        Intent i = new Intent(this, LicencaActivity.class);
        i.putExtra(LicencaActivity.EXTRA_GPL, gpl);
        startActivity(i);
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private void titulo(String s, int tamanho) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, tamanho);
        t.setAccessibilityHeading(true);
        t.setPadding(0, dp(16), 0, dp(8));
        raiz.addView(t);
    }

    private TextView texto(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setPadding(0, dp(4), 0, dp(4));
        t.setTextIsSelectable(false);
        raiz.addView(t);
        return t;
    }

    private interface Escolha {
        void escolheu(int indice);
    }

    // Um grupo de botões de opção, um por linha.
    private void grupo(String[] opcoes, int marcada, final Escolha escolha) {
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(RadioGroup.VERTICAL);
        final int[] ids = new int[opcoes.length];
        for (int i = 0; i < opcoes.length; i++) {
            RadioButton b = new RadioButton(this);
            ids[i] = View.generateViewId();
            b.setId(ids[i]);
            b.setText(opcoes[i]);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            g.addView(b);
        }
        if (marcada >= 0 && marcada < ids.length) {
            g.check(ids[marcada]);
        }
        g.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup grupo, int id) {
                for (int i = 0; i < ids.length; i++) {
                    if (ids[i] == id) {
                        escolha.escolheu(i);
                    }
                }
            }
        });
        raiz.addView(g);
    }

    private void botao(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setOnClickListener(l);
        raiz.addView(b);
    }
}
