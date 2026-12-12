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

package br.braillebrasil.nucleo;

/**
 * O texto do campo na memória do teclado, com o cursor.
 *
 * O cursor fica entre caracteres. Depois de mover ou ler, o caractere logo
 * depois do cursor é o que foi ouvido ("focado"), e apagar um caractere apaga
 * esse, como no Soft Braille Keyboard. Depois de digitar, apagar remove o que
 * está antes do cursor.
 */
public final class Editor {

    /** Um trecho apagado: [inicio, fim) do texto antes de apagar. */
    public static final class Trecho {
        public final int inicio;
        public final int fim;
        public final String texto;

        Trecho(int inicio, int fim, String texto) {
            this.inicio = inicio;
            this.fim = fim;
            this.texto = texto;
        }
    }

    private final StringBuilder t = new StringBuilder();
    private int cursor;
    private boolean focado;
    // Muda a cada alteração do texto.
    private int versao;

    public String texto() {
        return t.toString();
    }

    /**
     * O texto sem copiar, só para ler, e só no fio que usa o editor. Muda
     * junto com o editor: não guardar.
     */
    public CharSequence sequencia() {
        return t;
    }

    /** O trecho [inicio, fim) do texto. */
    public String trecho(int inicio, int fim) {
        return t.substring(inicio, fim);
    }

    public int tamanho() {
        return t.length();
    }

    public int cursor() {
        return cursor;
    }

    public boolean focado() {
        return focado;
    }

    /** Muda a cada alteração do texto. */
    public int versao() {
        return versao;
    }

    /**
     * A palavra logo antes do cursor, pulando espaço e pontuação na mesma
     * linha (a que acabou de ser escrita), ou null.
     */
    public int[] palavraAntesDoCursor() {
        int i = cursor - 1;
        while (i >= 0 && !daPalavra(i) && t.charAt(i) != '\n') {
            i--;
        }
        if (i < 0 || !daPalavra(i)) {
            return null;
        }
        return new int[] { inicioDaPalavra(i), i + 1 };
    }

    /** O começo e o fim da palavra da referência, ou null. */
    public int[] palavraDaReferencia() {
        int r = referencia();
        if (r < 0 || !daPalavra(r)) {
            return null;
        }
        return new int[] { inicioDaPalavra(r), fimDaPalavra(r) };
    }

    public char charAt(int i) {
        return t.charAt(i);
    }

    public void definir(String texto, int cursor) {
        t.setLength(0);
        t.append(texto);
        versao++;
        this.cursor = Math.max(0, Math.min(cursor, t.length()));
        focado = false;
    }

    /** O caractere antes do cursor, ou '\0'. */
    public char anterior() {
        return cursor > 0 ? t.charAt(cursor - 1) : '\0';
    }

    public void inserir(String s) {
        t.insert(cursor, s);
        versao++;
        cursor += s.length();
        focado = false;
    }

    /** Troca o trecho [inicio, fim) por s e põe o cursor depois de s. */
    public void trocar(int inicio, int fim, String s) {
        t.replace(inicio, fim, s);
        versao++;
        cursor = inicio + s.length();
        focado = false;
    }

    public void moverPara(int pos, boolean foco) {
        cursor = Math.max(0, Math.min(pos, t.length()));
        focado = foco && cursor < t.length();
    }

    // ------------------------------------------------------------------
    //                     caracteres, palavras e linhas
    // ------------------------------------------------------------------

    /** A posição a que os comandos se referem: o caractere ouvido ou o último digitado. */
    public int referencia() {
        if (focado && cursor < t.length()) {
            return cursor;
        }
        return cursor > 0 ? cursor - 1 : (t.length() > 0 ? 0 : -1);
    }

    /** Letra, algarismo, ou hífen/apóstrofo entre eles: parte de palavra. */
    private boolean daPalavra(int i) {
        if (i < 0 || i >= t.length()) {
            return false;
        }
        char c = t.charAt(i);
        if (Py.isalnum(c)) {
            return true;
        }
        if (c == '-' || c == '\'') {
            return i > 0 && i + 1 < t.length() && Py.isalnum(t.charAt(i - 1))
                    && Py.isalnum(t.charAt(i + 1));
        }
        return false;
    }

    public int inicioDaPalavra(int i) {
        while (i > 0 && daPalavra(i - 1)) {
            i--;
        }
        return i;
    }

    public int fimDaPalavra(int i) {
        while (i < t.length() && daPalavra(i)) {
            i++;
        }
        return i;
    }

    public int inicioDaLinha(int i) {
        while (i > 0 && t.charAt(i - 1) != '\n') {
            i--;
        }
        return i;
    }

    public int fimDaLinha(int i) {
        while (i < t.length() && t.charAt(i) != '\n') {
            i++;
        }
        return i;
    }

    /** O caractere da referência, ou null se o texto está vazio. */
    public String caractereAtual() {
        int r = referencia();
        return r < 0 ? null : String.valueOf(t.charAt(r));
    }

    /** A palavra que contém a referência, ou null. */
    public String palavraAtual() {
        int r = referencia();
        if (r < 0 || !daPalavra(r)) {
            return null;
        }
        return t.substring(inicioDaPalavra(r), fimDaPalavra(r));
    }

    /** A palavra que termina logo antes da posição i, ou null. */
    public String palavraAntesDe(int i) {
        if (i <= 0 || i > t.length() || !daPalavra(i - 1)) {
            return null;
        }
        return t.substring(inicioDaPalavra(i - 1), i);
    }

    /** A linha do cursor. */
    public String linhaAtual() {
        return t.substring(inicioDaLinha(cursor), fimDaLinha(cursor));
    }

    // ------------------------------------------------------------------
    //                               mover
    // ------------------------------------------------------------------

    /** Próximo (dir > 0) ou anterior caractere; devolve o caractere ou null no limite. */
    public String moverCaractere(int dir) {
        if (dir > 0) {
            int alvo = focado ? cursor + 1 : cursor;
            if (alvo >= t.length()) {
                cursor = t.length();
                focado = false;
                return null;
            }
            cursor = alvo;
        } else {
            if (cursor == 0) {
                focado = t.length() > 0;
                return null;
            }
            cursor--;
        }
        focado = true;
        return String.valueOf(t.charAt(cursor));
    }

    /** Próxima ou anterior palavra; devolve a palavra ou null no limite. */
    public String moverPalavra(int dir) {
        int i;
        if (dir > 0) {
            i = cursor;
            // Sai da palavra em que está (a ouvida, ou a que o cursor corta).
            if (i < t.length() && daPalavra(i) && (focado || (i > 0 && daPalavra(i - 1)))) {
                i = fimDaPalavra(i);
            }
            while (i < t.length() && !daPalavra(i)) {
                i++;
            }
            if (i >= t.length()) {
                cursor = t.length();
                focado = false;
                return null;
            }
        } else {
            i = cursor - 1;
            if (focado && cursor < t.length() && daPalavra(cursor)) {
                i = inicioDaPalavra(cursor) - 1;
            }
            while (i >= 0 && !daPalavra(i)) {
                i--;
            }
            if (i < 0) {
                return null;
            }
            i = inicioDaPalavra(i);
        }
        cursor = i;
        focado = true;
        return t.substring(i, fimDaPalavra(i));
    }

    /** Próxima ou anterior linha; devolve a linha ou null no limite. */
    public String moverLinha(int dir) {
        int ini = inicioDaLinha(cursor);
        if (dir > 0) {
            int fim = fimDaLinha(ini);
            if (fim >= t.length()) {
                return null;
            }
            ini = fim + 1;
        } else {
            if (ini == 0) {
                return null;
            }
            ini = inicioDaLinha(ini - 1);
        }
        cursor = ini;
        focado = ini < t.length() && t.charAt(ini) != '\n';
        return t.substring(ini, fimDaLinha(ini));
    }

    public void inicio() {
        cursor = 0;
        focado = t.length() > 0;
    }

    public void fim() {
        cursor = t.length();
        focado = false;
    }

    // ------------------------------------------------------------------
    //                               apagar
    // ------------------------------------------------------------------

    public Trecho apagarCaractere() {
        int a, b;
        if (focado && cursor < t.length()) {
            a = cursor;
            b = cursor + 1;
        } else if (cursor > 0) {
            a = cursor - 1;
            b = cursor;
        } else {
            return null;
        }
        return apagar(a, b);
    }

    public Trecho apagarPalavra() {
        int a, b;
        if (focado && cursor < t.length() && daPalavra(cursor)) {
            // O caractere ouvido e o resto da palavra antes dele.
            a = inicioDaPalavra(cursor);
            b = cursor + 1;
        } else {
            b = focado && cursor < t.length() ? cursor + 1 : cursor;
            a = b;
            while (a > 0 && !daPalavra(a - 1)) {
                a--;
            }
            a = inicioDaPalavra(a);
            if (a == b) {
                return null;
            }
        }
        return apagar(a, b);
    }

    public Trecho apagarLinha() {
        if (t.length() == 0) {
            return null;
        }
        int ref = focado ? cursor : (cursor > 0 && (cursor == t.length() || t.charAt(cursor) == '\n')
                ? cursor - 1 : cursor);
        if (ref >= 0 && ref < t.length() && t.charAt(ref) == '\n' && !focado) {
            // O cursor está logo depois de uma quebra: apaga a linha vazia.
            return apagar(ref, ref + 1);
        }
        int a = inicioDaLinha(Math.max(0, ref));
        int b = fimDaLinha(Math.max(0, ref));
        if (b < t.length()) {
            b++; // a quebra de linha vai junto
        } else if (a > 0) {
            a--; // última linha: leva a quebra de antes
        }
        return apagar(a, b);
    }

    public Trecho apagarTudo() {
        if (t.length() == 0) {
            return null;
        }
        return apagar(0, t.length());
    }

    private Trecho apagar(int a, int b) {
        String s = t.substring(a, b);
        t.delete(a, b);
        versao++;
        cursor = a;
        focado = false;
        return new Trecho(a, b, s);
    }

    // ------------------------------------------------------------------
    //                               contar
    // ------------------------------------------------------------------

    public int linhas() {
        if (t.length() == 0) {
            return 0;
        }
        int n = 1;
        for (int i = 0; i < t.length(); i++) {
            if (t.charAt(i) == '\n') {
                n++;
            }
        }
        return n;
    }

    public int palavras() {
        int n = 0;
        for (int i = 0; i < t.length(); i++) {
            if (daPalavra(i) && (i == 0 || !daPalavra(i - 1))) {
                n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------
    //                     linha e coluna (ortografia)
    // ------------------------------------------------------------------

    /** O texto da linha que contém a posição i. */
    public String linhaDe(int i) {
        i = Math.max(0, Math.min(i, t.length()));
        return t.substring(inicioDaLinha(i), fimDaLinha(i));
    }

    /** A coluna da posição i na sua linha. */
    public int colunaDe(int i) {
        i = Math.max(0, Math.min(i, t.length()));
        return i - inicioDaLinha(i);
    }
}
