/*
 * BrailleBrasil - teclado braille para Android
 * Copyright (C) 2026 Lucas Antonio Ferreira de Oliveira
 *
 * Porte para Java da conversão de textos para o Latin-1 do nomes.py de
 * Lucas Antonio Ferreira de Oliveira (texto_latin1), com duas diferenças
 * pedidas para o teclado: os emojis somem em vez de virar o nome, e a
 * transliteração é a do próprio Android em vez do unidecode.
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

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converte um texto para só ter caracteres do Latin-1. Para cada caractere
 * fora do Latin-1, nesta ordem: o que está na tabela de transcrição vira o
 * que a tabela diz; emoji ou bandeira some; depois vem a forma de
 * compatibilidade (o "fi" ligado vira fi), a letra sem o acento que o Latin-1
 * não tem e a transliteração (o russo Privet). O que não tem equivalente vira
 * espaço. Os espaços em volta do que foi transliterado ou perdido ficam um
 * só, e somem no começo e no fim da linha e ao lado de uma tabulação; os
 * outros espaços do texto ficam como estão. Também tira o hífen invisível
 * (U+00AD) e troca o espaço fixo (U+00A0) por espaço comum.
 */
public final class Latin1 {

    /** O que vem do sistema: classe de combinação e transliteração. */
    public interface Unicode {
        /** A classe canônica de combinação (unicodedata.combining). */
        int combinacao(int cp);

        /** Transliteração para letras latinas, ou null. */
        String transliterar(String s);
    }

    private final Unicode unicode;

    public Latin1(Unicode unicode) {
        this.unicode = unicode;
    }

    // Caracteres que têm um equivalente direto dentro do latim 1, nos textos.
    private static final Map<Integer, String> TABELA = new HashMap<Integer, String>();

    private static void t(int c, String s) {
        TABELA.put(c, s);
    }

    static {
        // aspas e apóstrofos
        t(0x2018, "'"); t(0x2019, "'"); t(0x201a, "'"); t(0x201b, "'"); t(0x2032, "'"); t(0x2035, "'");
        t(0x201c, "\""); t(0x201d, "\""); t(0x201e, "\""); t(0x201f, "\""); t(0x2033, "\""); t(0x2036, "''");
        t(0x2039, "<"); t(0x203a, ">");
        // traços, reticências e marcadores de lista
        t(0x2010, "-"); t(0x2011, "-"); t(0x2012, "-"); t(0x2013, "-"); t(0x2014, "-"); t(0x2015, "-");
        t(0x2212, "-"); t(0x2043, "-"); t(0x2026, "...");
        t(0x2022, "-"); t(0x2023, "-"); t(0x2219, "-"); t(0x25cf, "-"); t(0x25aa, "-"); t(0x25e6, "-");
        // espaços
        t(0x2002, " "); t(0x2003, " "); t(0x2004, " "); t(0x2005, " "); t(0x2006, " "); t(0x2007, " ");
        t(0x2008, " "); t(0x2009, " "); t(0x200a, " "); t(0x202f, " "); t(0x205f, " "); t(0x3000, " ");
        // invisíveis
        t(0x200b, ""); t(0x200c, ""); t(0x200d, ""); t(0x200e, ""); t(0x200f, ""); t(0x2060, "");
        t(0xfeff, "");
        // símbolos
        t(0x20ac, "EUR"); t(0x2122, "(TM)"); t(0x2116, "No"); t(0x2030, " por mil ");
        t(0x2020, "+"); t(0x2021, "++"); t(0x203c, "!!"); t(0x2049, "!?");
        t(0x2190, "<-"); t(0x2192, "->"); t(0x2194, "<->"); t(0x21d0, "<="); t(0x21d2, "=>");
        t(0x2264, "<="); t(0x2265, ">="); t(0x2260, "<>"); t(0x2248, "~");
        t(0x221e, "infinito"); t(0x2713, "v"); t(0x2714, "v");
        // letras
        t(0x0152, "OE"); t(0x0153, "oe"); t(0x0160, "S"); t(0x0161, "s"); t(0x017d, "Z"); t(0x017e, "z");
        t(0x0178, "Y"); t(0x0192, "f"); t(0x02c6, "^"); t(0x02dc, "~");
    }

    // Marcas provisórias (da área de uso privado, que nunca sai da conversão)
    private static final char SUAVE = '';   // espaço que se junta aos vizinhos
    private static final char LETRA = '';   // o mesmo, entre letras transliteradas
    private static final char PERDIDO = ''; // caractere sem equivalente ou emoji
    private static final Pattern RE_SO_LETRA = Pattern
            .compile("(?<![ -])+(?![ -])");
    private static final Pattern RE_JUNTAR = Pattern
            .compile("[ -]*[-][ -]*");
    private static final String FIM_DE_LINHA = "\n\r\t";

    /** O texto só tem caracteres do Latin-1? */
    public static boolean soLatin1(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) > 0xFF) {
                return false;
            }
        }
        return true;
    }

    /** Seletores de variação e marcas de etiqueta: somem sem deixar nada. */
    private static boolean ignorado(int o) {
        return (o >= 0xFE00 && o <= 0xFE0F) || (o >= 0xE0000 && o <= 0xE007F)
                || (o >= 0xE0100 && o <= 0xE01EF);
    }

    private static boolean temNaoEspaco(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) != ' ') {
                return true;
            }
        }
        return false;
    }

    private static String stripEspacos(String s) {
        int i = 0, j = s.length();
        while (i < j && s.charAt(i) == ' ') i++;
        while (j > i && s.charAt(j - 1) == ' ') j--;
        return s.substring(i, j);
    }

    /** Os espaços da ponta viram a marca de espaço que se junta aos vizinhos. */
    private static String suave(String texto, char marca) {
        String miolo = stripEspacos(texto);
        if (miolo.isEmpty()) {
            return String.valueOf(marca);
        }
        return (texto.charAt(0) == ' ' ? String.valueOf(marca) : "") + miolo
                + (texto.charAt(texto.length() - 1) == ' ' ? String.valueOf(marca) : "");
    }

    private static String pronto(String troca) {
        if (troca.isEmpty()) {
            return troca;
        }
        if (!temNaoEspaco(troca)) {
            return String.valueOf(PERDIDO);
        }
        if (!troca.equals(stripEspacos(troca))) {
            return suave(troca, SUAVE); // " por mil": o espaço se junta aos vizinhos
        }
        return troca;
    }

    private final Map<Integer, String> cacheCaractere = new HashMap<Integer, String>();

    /** A troca de um caractere fora do Latin-1. */
    private String caractere(int c) {
        String r = cacheCaractere.get(c);
        if (r == null) {
            r = caractereSemCache(c);
            if (cacheCaractere.size() < 8192) {
                cacheCaractere.put(c, r);
            }
        }
        return r;
    }

    private String caractereSemCache(int c) {
        String troca = TABELA.get(c);
        if (troca != null) {
            if (temNaoEspaco(troca) || troca.isEmpty()) {
                return pronto(troca);
            }
            return troca; // espaços de largura especial: um espaço comum
        }
        if (ignorado(c)) {
            return "";
        }
        String s = new String(Character.toChars(c));
        // forma de compatibilidade, com a tabela aplicada nela
        String nfkc = Normalizer.normalize(s, Normalizer.Form.NFKC);
        StringBuilder compat = new StringBuilder();
        for (int i = 0; i < nfkc.length();) {
            int x = nfkc.codePointAt(i);
            String tx = TABELA.get(x);
            compat.append(tx != null ? tx : new String(Character.toChars(x)));
            i += Character.charCount(x);
        }
        String cs = compat.toString();
        if (!cs.isEmpty() && !cs.equals(s) && soLatin1(cs)) {
            if (temNaoEspaco(cs)) {
                return pronto(cs);
            }
            return cs;
        }
        // a letra sem os acentos que o latim 1 não tem
        for (Normalizer.Form forma : new Normalizer.Form[] {
                Normalizer.Form.NFD, Normalizer.Form.NFKD }) {
            String d = Normalizer.normalize(s, forma);
            StringBuilder base = new StringBuilder();
            for (int i = 0; i < d.length();) {
                int x = d.codePointAt(i);
                if (unicode.combinacao(x) == 0) {
                    base.appendCodePoint(x);
                }
                i += Character.charCount(x);
            }
            String b = base.toString();
            if (!Py.strip(b).isEmpty() && soLatin1(b)) {
                return pronto(b);
            }
        }
        // acento solto, que sobrou de uma letra já escrita
        if (unicode.combinacao(c) != 0) {
            return "";
        }
        // transliteração (alfabetos, ideogramas)
        String tr = unicode.transliterar(s);
        if (tr != null && !tr.isEmpty() && !tr.contains("[?]") && soLatin1(tr)
                && temNaoEspaco(tr)) {
            return suave(tr, LETRA);
        }
        return String.valueOf(PERDIDO);
    }

    // ------------------------------------------------------------------
    //                              emojis
    // ------------------------------------------------------------------

    private static boolean indicadorRegional(int cp) {
        return cp >= 0x1F1E6 && cp <= 0x1F1FF;
    }

    private static boolean comecaEmoji(int cp) {
        return cp > 0xFF && (Character.isEmoji(cp)
                || Character.isExtendedPictographic(cp) || indicadorRegional(cp));
    }

    private static boolean seletor(int cp) {
        return cp == 0xFE0E || cp == 0xFE0F;
    }

    /**
     * O fim do maior emoji que começa em i, ou -1. Os seletores de variação
     * do meio e do fim ficam dentro do emoji. Um caractere sozinho que a
     * tabela de transcrição conhece fica com a tabela (o sinal de marca
     * registrada vira (TM), não some).
     */
    private static int emojiEm(String t, int i) {
        int n = t.length();
        int cp = t.codePointAt(i);
        int j = i + Character.charCount(cp);
        if (cp == '#' || cp == '*' || (cp >= '0' && cp <= '9')) {
            int k = j;
            if (k < n && t.charAt(k) == 0xFE0F) k++;
            if (k < n && t.charAt(k) == 0x20E3) {
                k++;
                while (k < n && seletor(t.charAt(k))) k++;
                return k;
            }
            return -1;
        }
        if (!comecaEmoji(cp)) {
            return -1;
        }
        int tamanho = 1;
        if (indicadorRegional(cp) && j < n && indicadorRegional(t.codePointAt(j))) {
            j += Character.charCount(t.codePointAt(j));
            tamanho++;
        }
        while (j < n) {
            int x = t.codePointAt(j);
            int k = j + Character.charCount(x);
            if (seletor(x)) {
                j = k;
            } else if (Character.isEmojiModifier(x) || x == 0x20E3
                    || (x >= 0xE0020 && x <= 0xE007F)) {
                j = k;
                tamanho++;
            } else if (x == 0x200D && k < n && comecaEmoji(t.codePointAt(k))) {
                j = k + Character.charCount(t.codePointAt(k));
                tamanho += 2;
            } else {
                break;
            }
        }
        if (tamanho == 1 && TABELA.containsKey(cp)) {
            return -1;
        }
        return j;
    }

    // ------------------------------------------------------------------
    //                    conversão do texto inteiro
    // ------------------------------------------------------------------

    private static boolean precisaConverter(String t) {
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c > 0xFF) {
                return true;
            }
            if ((c == '#' || c == '*' || (c >= '0' && c <= '9'))
                    && emojiEm(t, i) != -1) {
                return true;
            }
        }
        return false;
    }

    /** O texto só com caracteres do Latin-1. */
    public String converter(String texto) {
        texto = Normalizer.normalize(texto, Normalizer.Form.NFC);
        texto = texto.replace("­", "").replace(' ', ' ');
        if (!precisaConverter(texto)) {
            return texto;
        }
        StringBuilder saida = new StringBuilder(texto.length() + 16);
        int i = 0, n = texto.length();
        while (i < n) {
            char c = texto.charAt(i);
            boolean candidato = c > 0xFF
                    || ((c == '#' || c == '*' || (c >= '0' && c <= '9'))
                            && emojiEm(texto, i) != -1);
            if (!candidato) {
                saida.append(c);
                i++;
                continue;
            }
            int fim = emojiEm(texto, i);
            if (fim != -1) {
                saida.append(PERDIDO);
                i = fim;
                continue;
            }
            int cp = texto.codePointAt(i);
            saida.append(caractere(cp));
            i += Character.charCount(cp);
        }
        final String resultado = saida.toString();
        String r2 = substituir(RE_SO_LETRA, resultado, true);
        return substituir(RE_JUNTAR, r2, false);
    }

    private static String substituir(Pattern p, String s, boolean letras) {
        Matcher m = p.matcher(s);
        StringBuilder sb = new StringBuilder(s.length());
        int ultimo = 0;
        while (m.find()) {
            sb.append(s, ultimo, m.start());
            sb.append(letras ? juntaLetras(s, m) : junta(s, m));
            ultimo = m.end();
        }
        sb.append(s, ultimo, s.length());
        return sb.toString();
    }

    private static char antes(String t, Matcher m) {
        return m.start() > 0 ? t.charAt(m.start() - 1) : '\n';
    }

    private static char depois(String t, Matcher m) {
        return m.end() < t.length() ? t.charAt(m.end()) : '\n';
    }

    /** Entre letras transliteradas, um espaço; antes de pontuação, nada. */
    private static String juntaLetras(String t, Matcher m) {
        char a = antes(t, m), d = depois(t, m);
        if (FIM_DE_LINHA.indexOf(a) >= 0 || FIM_DE_LINHA.indexOf(d) >= 0) {
            return "";
        }
        int ta = Character.getType(a);
        if (ta == Character.START_PUNCTUATION
                || ta == Character.INITIAL_QUOTE_PUNCTUATION) {
            return "";
        }
        int td = Character.getType(d);
        boolean pontuacao = td == Character.CONNECTOR_PUNCTUATION
                || td == Character.DASH_PUNCTUATION
                || td == Character.START_PUNCTUATION
                || td == Character.END_PUNCTUATION
                || td == Character.INITIAL_QUOTE_PUNCTUATION
                || td == Character.FINAL_QUOTE_PUNCTUATION
                || td == Character.OTHER_PUNCTUATION;
        if (pontuacao && td != Character.START_PUNCTUATION
                && td != Character.INITIAL_QUOTE_PUNCTUATION
                && td != Character.DASH_PUNCTUATION) {
            return "";
        }
        return " ";
    }

    private static String junta(String t, Matcher m) {
        char a = antes(t, m), d = depois(t, m);
        return FIM_DE_LINHA.indexOf(a) >= 0 || FIM_DE_LINHA.indexOf(d) >= 0 ? "" : " ";
    }
}
