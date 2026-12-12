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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * As operações de texto do Python que o porte do ortografia.py usa, com o
 * mesmo comportamento: strip(), split(), splitlines(), lower(), isalnum(),
 * islower() e isupper(), e a leitura em Windows-1252 com o tratamento
 * "c1_tolerante" do codificacao.py (byte que o CP1252 não define vira o
 * caractere de mesmo número, como faz o Windows).
 */
public final class Py {
    private Py() {
    }

    // Os bytes 0x80 a 0x9F do CP1252. Os indefinidos (0x81, 0x8D, 0x8F, 0x90,
    // 0x9D) ficam com o caractere de mesmo número, como no c1_tolerante.
    private static final char[] CP1252_80_9F = { '€', '\u0081', '‚',
            'ƒ', '„', '…', '†', '‡', 'ˆ',
            '‰', 'Š', '‹', 'Œ', '\u008D', 'Ž',
            '\u008F', '\u0090', '‘', '’', '“', '”',
            '•', '–', '—', '˜', '™', 'š',
            '›', 'œ', '\u009D', 'ž', 'Ÿ' };

    /** dados.decode("cp1252", "c1_tolerante") */
    public static String decodeCp1252(byte[] dados) {
        char[] s = new char[dados.length];
        for (int i = 0; i < dados.length; i++) {
            int b = dados[i] & 0xFF;
            s[i] = b >= 0x80 && b <= 0x9F ? CP1252_80_9F[b - 0x80] : (char) b;
        }
        return new String(s);
    }

    /** O str.isspace() do Python, caractere a caractere. */
    public static boolean isspace(char c) {
        switch (c) {
        case ' ': case '\t': case '\n': case '\u000B': case '\u000C':
        case '\r': case '\u001C': case '\u001D': case '\u001E':
        case '\u001F': case '\u0085': case ' ': case ' ':
        case ' ': case ' ': case ' ': case ' ':
        case '　':
            return true;
        default:
            return c >= ' ' && c <= ' ';
        }
    }

    /** s.strip() */
    public static String strip(String s) {
        int i = 0, j = s.length();
        while (i < j && isspace(s.charAt(i))) {
            i++;
        }
        while (j > i && isspace(s.charAt(j - 1))) {
            j--;
        }
        return s.substring(i, j);
    }

    /** s.split() sem argumentos. */
    public static List<String> split(String s) {
        List<String> r = new ArrayList<String>();
        int i = 0, n = s.length();
        while (i < n) {
            while (i < n && isspace(s.charAt(i))) {
                i++;
            }
            if (i >= n) {
                break;
            }
            int ini = i;
            while (i < n && !isspace(s.charAt(i))) {
                i++;
            }
            r.add(s.substring(ini, i));
        }
        return r;
    }

    /** s.splitlines() */
    public static List<String> splitlines(String s) {
        List<String> r = new ArrayList<String>();
        int i = 0, ini = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            boolean quebra = c == '\n' || c == '\r' || c == '\u000B'
                    || c == '\u000C' || c == '\u001C' || c == '\u001D'
                    || c == '\u001E' || c == '\u0085' || c == ' '
                    || c == ' ';
            if (quebra) {
                r.add(s.substring(ini, i));
                if (c == '\r' && i + 1 < n && s.charAt(i + 1) == '\n') {
                    i++;
                }
                ini = i + 1;
            }
            i++;
        }
        if (ini < n) {
            r.add(s.substring(ini));
        }
        return r;
    }

    /** s.lower() */
    public static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    /** c.islower() de um caractere. */
    public static boolean islower(char c) {
        return Character.isLowerCase(c);
    }

    /** c.isupper() de um caractere. */
    public static boolean isupper(char c) {
        return Character.isUpperCase(c);
    }

    /** c.isalpha() de um caractere. */
    public static boolean isalpha(char c) {
        switch (Character.getType(c)) {
        case Character.UPPERCASE_LETTER:
        case Character.LOWERCASE_LETTER:
        case Character.TITLECASE_LETTER:
        case Character.MODIFIER_LETTER:
        case Character.OTHER_LETTER:
            return true;
        default:
            return false;
        }
    }

    /** c.isalnum() de um caractere. */
    public static boolean isalnum(char c) {
        if (isalpha(c)) {
            return true;
        }
        switch (Character.getType(c)) {
        case Character.DECIMAL_DIGIT_NUMBER:
        case Character.LETTER_NUMBER:
        case Character.OTHER_NUMBER:
            return true;
        default:
            return false;
        }
    }
}
