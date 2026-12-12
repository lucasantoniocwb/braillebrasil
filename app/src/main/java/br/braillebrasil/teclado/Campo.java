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

import android.os.SystemClock;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;

/** Leitura e gravação do texto do campo, pelo teclado ou pela acessibilidade. */
final class Campo {
    private Campo() {
    }

    static final int FONTE_NENHUMA = 0;
    static final int FONTE_TECLADO = 1;
    static final int FONTE_ACESSIBILIDADE = 2;

    /** O que é preciso para gravar, copiado do fio dos toques. */
    static final class Instantaneo {
        InputConnection ic;
        int fonte;
        String original;
        String novo;
        int cursor;
        int cursorOriginal;
        boolean umAUm;
    }

    /**
     * Grava no campo o que está na memória. Roda no fio do campo. Com
     * conferir, relê o campo para ter certeza (pode esperar um pouco); sem,
     * só grava. Anota no log como foi.
     */
    static boolean gravar(Instantaneo i, boolean conferir, StringBuilder log) {
        long t0 = SystemClock.uptimeMillis();
        boolean ok;
        String como;
        ServicoTela s = ServicoTela.ativo();
        if (i.umAUm) {
            ok = true;
            como = "um-a-um";
        } else if (i.fonte == FONTE_NENHUMA) {
            como = "insercao";
            ok = i.novo.isEmpty() || (i.ic != null && i.ic.commitText(i.novo, 1));
        } else if (i.novo.equals(i.original)) {
            como = "sem-mudanca";
            if (i.ic != null && i.cursor != i.cursorOriginal) {
                i.ic.setSelection(i.cursor, i.cursor);
            }
            ok = true;
        } else if (i.fonte == FONTE_TECLADO) {
            como = "diferenca";
            ok = gravarDiferenca(i.ic, i.original, i.novo, i.cursor)
                    && (!conferir || conferir(i.ic, i.novo, FONTE_TECLADO));
            if (!ok && s != null) {
                como = "diferenca+acessibilidade";
                ok = s.definirTexto(i.novo, i.cursor)
                        && (!conferir || conferir(i.ic, i.novo, FONTE_ACESSIBILIDADE));
            }
        } else {
            como = "acessibilidade";
            ok = s != null && s.definirTexto(i.novo, i.cursor)
                    && (!conferir || conferir(i.ic, i.novo, FONTE_ACESSIBILIDADE));
            if (!ok) {
                como = "acessibilidade+diferenca";
                ok = gravarDiferenca(i.ic, i.original, i.novo, i.cursor)
                        && (!conferir || conferir(i.ic, i.novo, FONTE_ACESSIBILIDADE));
            }
        }
        log.append("gravar como=").append(como).append(" ok=").append(ok)
                .append(" original=").append(i.original.length())
                .append(" novo=").append(i.novo.length())
                .append(" ms=").append(SystemClock.uptimeMillis() - t0);
        return ok;
    }

    static final class Leitura {
        final String texto;
        final int inicio;
        final int fim;
        final int fonte;

        Leitura(String texto, int inicio, int fim, int fonte) {
            this.texto = texto;
            this.inicio = inicio;
            this.fim = fim;
            this.fonte = fonte;
        }
    }

    /** Lê pelo canal do teclado; null se o campo não entregar o texto inteiro. */
    static Leitura lerPeloTeclado(InputConnection ic) {
        if (ic == null) {
            return null;
        }
        try {
            ExtractedTextRequest r = new ExtractedTextRequest();
            r.hintMaxChars = 0;
            r.hintMaxLines = 0;
            ExtractedText et = ic.getExtractedText(r, 0);
            if (et == null || et.text == null || et.startOffset != 0) {
                return null;
            }
            String s = et.text.toString();
            int a = et.selectionStart, b = et.selectionEnd;
            if (a < 0 || b < 0 || a > s.length() || b > s.length()) {
                a = b = s.length();
            }
            return new Leitura(s, Math.min(a, b), Math.max(a, b), FONTE_TECLADO);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Lê pelo teclado e, se não der, pela acessibilidade. */
    static Leitura ler(InputConnection ic) {
        Leitura l = lerPeloTeclado(ic);
        if (l == null) {
            ServicoTela s = ServicoTela.ativo();
            if (s != null) {
                l = s.lerCampo();
            }
        }
        return l;
    }

    /**
     * Prepara o texto para ir ao campo: em campo de uma linha, quebras de
     * linha viram espaço, para que nada possa ser enviado por uma quebra.
     */
    static String seguro(String s, boolean multiLinha) {
        if (multiLinha) {
            return s.replace("\r", "");
        }
        return s.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ');
    }

    /**
     * Grava a diferença entre o texto original e o novo numa operação só:
     * seleciona o trecho que mudou e troca pelo novo.
     */
    static boolean gravarDiferenca(InputConnection ic, String original, String novo, int cursor) {
        if (ic == null) {
            return false;
        }
        int p = 0;
        int lim = Math.min(original.length(), novo.length());
        while (p < lim && original.charAt(p) == novo.charAt(p)) {
            p++;
        }
        int s = 0;
        while (s < lim - p && original.charAt(original.length() - 1 - s)
                == novo.charAt(novo.length() - 1 - s)) {
            s++;
        }
        String trecho = novo.substring(p, novo.length() - s);
        try {
            ic.beginBatchEdit();
            ic.finishComposingText();
            ic.setSelection(p, original.length() - s);
            boolean ok = ic.commitText(trecho, 1);
            ic.setSelection(cursor, cursor);
            ic.endBatchEdit();
            return ok;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Grava a diferença caractere a caractere, como num teclado físico:
     * apaga com a tecla de apagar e digita cada caractere.
     */
    static boolean gravarUmAUm(InputConnection ic, String original, String novo, int cursor) {
        if (ic == null) {
            return false;
        }
        int p = 0;
        int lim = Math.min(original.length(), novo.length());
        while (p < lim && original.charAt(p) == novo.charAt(p)) {
            p++;
        }
        int s = 0;
        while (s < lim - p && original.charAt(original.length() - 1 - s)
                == novo.charAt(novo.length() - 1 - s)) {
            s++;
        }
        try {
            ic.finishComposingText();
            int fimTrecho = original.length() - s;
            ic.setSelection(fimTrecho, fimTrecho);
            int apagar = fimTrecho - p;
            if (apagar > 1) {
                ic.deleteSurroundingText(apagar, 0);
            } else if (apagar == 1) {
                Teclas.apagarParaTras(ic);
            }
            String trecho = novo.substring(p, novo.length() - s);
            for (int i = 0; i < trecho.length(); i++) {
                digitar(ic, trecho.charAt(i));
            }
            ic.setSelection(cursor, cursor);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Um caractere ao vivo: como tecla se der, senão como texto. */
    static void digitar(InputConnection ic, char c) {
        if (!Teclas.digitar(ic, c)) {
            ic.commitText(String.valueOf(c), 1);
        }
    }

    /**
     * Confere se o campo ficou com o texto esperado. Espera um pouco entre
     * tentativas, porque alguns campos aplicam a mudança mais tarde. Devolve
     * true também quando o campo não deixa ler (não há como conferir).
     */
    static boolean conferir(InputConnection ic, String esperado, int fonte) {
        for (int i = 0; i < 4; i++) {
            Leitura l = fonte == FONTE_ACESSIBILIDADE ? lerAcessibilidade() : lerPeloTeclado(ic);
            if (l == null && fonte == FONTE_TECLADO) {
                l = lerAcessibilidade();
            }
            if (l == null) {
                return true;
            }
            if (l.texto.equals(esperado)) {
                return true;
            }
            SystemClock.sleep(120);
        }
        return false;
    }

    private static Leitura lerAcessibilidade() {
        ServicoTela s = ServicoTela.ativo();
        return s != null ? s.lerCampo() : null;
    }
}
