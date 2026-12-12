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
 * Tradutor de braille integral (grau 1) de seis pontos para texto, segundo a
 * Grafia Braille para a Língua Portuguesa, célula a célula.
 *
 * Cada célula vira no máximo o texto definitivo que ela representa; nada já
 * escrito é reescrito. As poucas células que só ganham sentido com a
 * seguinte (prefixos como o ponto 6 ou o 4, e as que abrem parênteses e
 * colchetes no começo da palavra) ficam pendentes até a próxima célula ou até
 * concluir().
 *
 * Só produz caracteres do Latin-1 e nunca os sinais isolados ` ´ ~ ^ ¨.
 *
 * As células são números de 6 bits: o bit 0 é o ponto 1 e o bit 5 o ponto 6.
 */
public final class Grafia {

    /** O que uma célula produziu. */
    public static final class Resultado {
        /** O texto a escrever, possivelmente vazio. */
        public final String texto;
        /** Aviso de um sinal que não escreve nada, como "maiúscula". */
        public final String aviso;
        /** A célula (ou o prefixo pendente) não significa nada e foi descartada. */
        public final boolean invalida;
        /** Uma célula ficou pendente, à espera da próxima. */
        public final boolean pendente;
        /** O que a célula pendente deve escrever se nada vier depois. */
        public final String provisorio;

        Resultado(String texto, String aviso, boolean invalida, boolean pendente,
                String provisorio) {
            this.texto = texto;
            this.aviso = aviso;
            this.invalida = invalida;
            this.pendente = pendente;
            this.provisorio = provisorio;
        }
    }

    // Pontos de cada célula (bit 0 = ponto 1).
    static int c(String pontos) {
        int v = 0;
        for (int i = 0; i < pontos.length(); i++) {
            v |= 1 << (pontos.charAt(i) - '1');
        }
        return v;
    }

    private static final char[] LETRAS = new char[64];
    private static final char[] DIGITOS = new char[64];
    private static final char[] SINAIS = new char[64];

    static {
        String[][] letras = {
                {"1", "a"}, {"12", "b"}, {"14", "c"}, {"145", "d"}, {"15", "e"},
                {"124", "f"}, {"1245", "g"}, {"125", "h"}, {"24", "i"},
                {"245", "j"}, {"13", "k"}, {"123", "l"}, {"134", "m"},
                {"1345", "n"}, {"135", "o"}, {"1234", "p"}, {"12345", "q"},
                {"1235", "r"}, {"234", "s"}, {"2345", "t"}, {"136", "u"},
                {"1236", "v"}, {"2456", "w"}, {"1346", "x"}, {"13456", "y"},
                {"1356", "z"},
                {"12356", "á"}, {"1246", "à"}, {"16", "â"}, {"345", "ã"},
                {"123456", "é"}, {"126", "ê"}, {"34", "í"}, {"346", "ó"},
                {"1456", "ô"}, {"246", "õ"}, {"23456", "ú"}, {"1256", "ü"},
                {"12346", "ç"},
                // Letras estrangeiras que a tabela portuguesa do liblouis lê.
                {"146", "î"}, {"2346", "è"}, {"12456", "ñ"} };
        for (String[] l : letras) {
            LETRAS[c(l[0])] = l[1].charAt(0);
        }
        String[] digitos = { "245", "1", "12", "14", "145", "15", "124",
                "1245", "125", "24" };
        for (int i = 0; i < digitos.length; i++) {
            DIGITOS[c(digitos[i])] = (char) ('0' + i);
        }
        String[][] sinais = { {"2", ","}, {"3", "."}, {"23", ";"}, {"25", ":"},
                {"35", "*"}, {"235", "!"}, {"26", "?"}, {"36", "-"},
                {"236", "\""}, {"256", "/"}, {"356", "°"}, {"2356", "="},
                {"156", "@"} };
        for (String[] s : sinais) {
            SINAIS[c(s[0])] = s[1].charAt(0);
        }
    }

    private static final int[] CELULA_DA_LETRA = new int[0x100];

    static {
        for (int c = 1; c < 64; c++) {
            char l = LETRAS[c];
            if (l != 0 && l < 0x100) {
                CELULA_DA_LETRA[l] = c;
            }
        }
    }

    /** A célula de uma letra minúscula, ou 0. */
    public static int celulaDaLetra(char l) {
        return l < 0x100 ? CELULA_DA_LETRA[l] : 0;
    }

    /** A letra minúscula de uma célula, ou 0. */
    public static char letraDaCelula(int c) {
        return c > 0 && c < 64 ? LETRAS[c] : 0;
    }

    private static final int MAIUSCULA = c("46");
    private static final int NUMERO = c("3456");
    private static final int P4 = c("4");
    private static final int P5 = c("5");
    private static final int P45 = c("45");
    private static final int P456 = c("456");
    private static final int P56 = c("56");
    private static final int P6 = c("6");
    private static final int P3 = c("3");
    private static final int ABRE_PAR = c("126");
    private static final int ABRE_COL = c("12356");
    private static final int ACENTO = c("2346");

    /** Os sinais que nunca são digitados. */
    public static final String BLOQUEADOS = "`´~^¨";

    private boolean numero;
    // O sinal de número acabou de ser digitado, sem algarismo ainda.
    private boolean numeroVazio;
    private boolean maiuscula;
    private boolean caixaAlta;
    private int pendente = -1;
    // O caractere logo antes do ponto de escrita, '\0' no começo do texto.
    private char anterior = '\0';

    /** Esquece todos os estados, como no começo de um texto. */
    public void reiniciar(char anterior) {
        numero = false;
        numeroVazio = false;
        maiuscula = false;
        caixaAlta = false;
        pendente = -1;
        this.anterior = anterior;
    }

    public boolean temPendente() {
        return pendente != -1;
    }

    /** Há um estado que afeta a próxima célula (maiúscula, número, prefixo). */
    public boolean temEstado() {
        return pendente != -1 || numero || maiuscula || caixaAlta;
    }

    /**
     * Resolve a célula pendente, se houver, como se nada viesse depois, e
     * esquece os estados. Chamar antes de espaço, quebra de linha e de
     * qualquer gesto que não seja digitar.
     */
    public Resultado concluir() {
        Resultado r;
        if (pendente == -1) {
            r = new Resultado("", null, false, false, null);
        } else {
            int p = pendente;
            pendente = -1;
            r = sozinho(p);
        }
        numero = false;
        numeroVazio = false;
        maiuscula = false;
        caixaAlta = false;
        return r;
    }

    /** Informa o caractere antes do ponto de escrita depois de um espaço etc. */
    public void anterior(char c) {
        anterior = c;
    }

    /** Traduz uma célula. */
    public Resultado celula(int pontos) {
        pontos &= 0x3F;
        if (pontos == 0) {
            return invalida("");
        }
        if (pendente != -1) {
            int p = pendente;
            pendente = -1;
            return resolver(p, pontos);
        }
        return simples(pontos);
    }

    // ------------------------------------------------------------------

    private boolean noInicio() {
        return anterior == '\0' || Character.isWhitespace(anterior)
                || "([{«\"'".indexOf(anterior) >= 0;
    }

    private Resultado simples(int c) {
        if (numero) {
            // Dentro de um número: a até j são algarismos, os sinais de conta
            // e a pontuação não encerram o número, e as outras letras são
            // inválidas. Só espaço, nova linha e o sinal de maiúscula
            // encerram o número.
            char d = DIGITOS[c];
            if (d != 0) {
                numeroVazio = false;
                return escreveNumero(String.valueOf(d));
            }
            if (c == NUMERO) {
                if (numeroVazio) {
                    // O sinal de número duas vezes: cerquilha. Depois dela,
                    // voltam as letras.
                    numero = false;
                    numeroVazio = false;
                    return escreve("#");
                }
                return aviso("número");
            }
            numeroVazio = false;
            if (c == MAIUSCULA) {
                numero = false;
            } else {
                String mat = matematico(c);
                if (mat != null) {
                    return escreveNumero(mat);
                }
                if (LETRAS[c] != 0) {
                    return invalida("");
                }
            }
        }
        if (c == MAIUSCULA) {
            return pendura(c, null);
        }
        if (c == NUMERO) {
            numero = true;
            numeroVazio = true;
            maiuscula = false;
            caixaAlta = false;
            return aviso("número");
        }
        if (c == P5) {
            // O ponto 5 sozinho é espaço, tratado pelo teclado; aqui não vale.
            return invalida("");
        }
        if (c == P4 || c == P45) {
            return pendura(c, null);
        }
        if (c == P456) {
            return pendura(c, "|");
        }
        if (c == P56) {
            return pendura(c, "$");
        }
        if (c == P6) {
            return pendura(c, "'");
        }
        if ((c == ABRE_PAR || c == ABRE_COL) && noInicio()) {
            return pendura(c, String.valueOf(letra(LETRAS[c])));
        }
        char l = LETRAS[c];
        if (l != 0) {
            return escreveLetra(l);
        }
        char si = SINAIS[c];
        if (si != 0) {
            return numero ? escreveNumero(String.valueOf(si)) : escreve(String.valueOf(si));
        }
        return invalida("");
    }

    private static String matematico(int c) {
        if (c == c("235")) return "+";
        if (c == c("236")) return "×";
        if (c == c("256")) return "÷";
        if (c == c("2356")) return "=";
        if (c == c("345")) return ")";
        if (c == c("126")) return "(";
        if (c == c("12356")) return "[";
        if (c == c("23456")) return "]";
        if (c == c("246")) return "<";
        return null;
    }

    private Resultado resolver(int p, int c) {
        if (p == MAIUSCULA) {
            if (c == MAIUSCULA) {
                caixaAlta = true;
                maiuscula = false;
                return aviso("caixa alta");
            }
            if (c == c("36")) {
                return escreve("_");
            }
            maiuscula = true;
            return simples(c);
        }
        if (p == P4) {
            if (c == c("14")) return escreve("¢");
            if (c == c("123")) return escreve("£");
            if (c == c("13456")) return escreve("¥");
            if (c == c("134")) return escreve("µ");
            if (c == ACENTO) return invalida("");
            return invalidaEDepois(c);
        }
        if (p == P45) {
            if (c == c("15")) return escreve("¤");
            if (c == ACENTO) return invalida("");
            return invalidaEDepois(c);
        }
        if (p == P456) {
            if (c == c("356")) return escreve("%");
            if (c == c("2")) return escreve("}");
            if (c == ACENTO) return invalida("");
            anterior = '|';
            return junta("|", simples(c));
        }
        if (p == P56) {
            if (c == c("236")) return escreve("'");
            anterior = '$';
            return junta("$", simples(c));
        }
        if (p == P6) {
            if (c == c("345")) return escreve(")");
            if (c == c("23456")) return escreve("]");
            if (c == c("2")) return escreve("/");
            if (c == c("135")) return escreve(">");
            if (c == c("236")) return escreve(noInicio() ? "«" : "»");
            if (c == c("3")) return escreve("¬");
            anterior = '\'';
            return junta("'", simples(c));
        }
        if (p == ABRE_PAR || p == ABRE_COL) {
            if (c == P3) {
                maiuscula = false;
                return escreve(p == ABRE_PAR ? "(" : "[");
            }
            if (c == NUMERO) {
                // Antes de um número, o parêntese e o colchete são de uma
                // célula só: (5), [7].
                maiuscula = false;
                caixaAlta = false;
                anterior = p == ABRE_PAR ? '(' : '[';
                return junta(String.valueOf(anterior), simples(c));
            }
            String l = String.valueOf(letra(LETRAS[p]));
            if (!caixaAlta) {
                maiuscula = false;
            }
            anterior = l.charAt(0);
            return junta(l, simples(c));
        }
        return simples(c);
    }

    // O que um prefixo pendente escreve sozinho.
    private Resultado sozinho(int p) {
        if (p == P456) return escreve("|");
        if (p == P56) return escreve("$");
        if (p == P6) return escreve("'");
        if (p == ABRE_PAR || p == ABRE_COL) {
            return escreveLetra(LETRAS[p]);
        }
        if (p == MAIUSCULA) {
            return new Resultado("", null, false, false, null);
        }
        return invalida("");
    }

    // ------------------------------------------------------------------

    private char letra(char l) {
        return maiuscula || caixaAlta ? Character.toUpperCase(l) : l;
    }

    private Resultado escreveLetra(char l) {
        String t = String.valueOf(letra(l));
        maiuscula = false;
        anterior = t.charAt(0);
        return new Resultado(t, null, false, false, null);
    }

    private Resultado escreve(String t) {
        maiuscula = false;
        caixaAlta = false;
        if (t.length() > 0) {
            anterior = t.charAt(t.length() - 1);
        }
        return new Resultado(t, null, false, false, null);
    }

    private Resultado escreveNumero(String t) {
        anterior = t.charAt(t.length() - 1);
        return new Resultado(t, null, false, false, null);
    }

    private Resultado aviso(String a) {
        return new Resultado("", a, false, false, null);
    }

    private Resultado pendura(int c, String provisorio) {
        pendente = c;
        return new Resultado("", c == MAIUSCULA ? "maiúscula" : null, false,
                true, provisorio);
    }

    private Resultado invalida(String texto) {
        maiuscula = false;
        return new Resultado(texto, null, true, false, null);
    }

    // O prefixo não combina com a célula: o prefixo é descartado e a célula
    // vale por si.
    private Resultado invalidaEDepois(int c) {
        Resultado r = simples(c);
        return new Resultado(r.texto, r.aviso, true, r.pendente, r.provisorio);
    }

    private static Resultado junta(String antes, Resultado depois) {
        return new Resultado(antes + depois.texto, depois.aviso,
                depois.invalida, depois.pendente, depois.provisorio);
    }
}
