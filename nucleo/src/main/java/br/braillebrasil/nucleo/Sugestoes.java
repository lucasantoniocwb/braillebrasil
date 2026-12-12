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

/**
 * Sugestões para uma palavra, calculadas na hora em que são pedidas:
 * primeiro as do braille (a palavra com um ponto a mais ou a menos numa
 * letra, o erro típico de quem digita na tela), depois as do Dosvox, sem
 * repetir e sem a própria palavra.
 */
public final class Sugestoes {
    private Sugestoes() {
    }

    /** As palavras do dicionário que diferem da palavra por um ponto numa letra. */
    public static List<String> porUmPonto(String w, Ortografia o) {
        List<String> saida = new ArrayList<String>();
        for (int i = 0; i < w.length(); i++) {
            char ch = w.charAt(i);
            boolean maiuscula = Character.isUpperCase(ch);
            int cel = Grafia.celulaDaLetra(Character.toLowerCase(ch));
            if (cel == 0) {
                continue;
            }
            for (int b = 0; b < 6; b++) {
                char l = Grafia.letraDaCelula(cel ^ (1 << b));
                if (l == 0) {
                    continue;
                }
                if (maiuscula) {
                    l = Character.toUpperCase(l);
                }
                String cand = w.substring(0, i) + l + w.substring(i + 1);
                if (!saida.contains(cand) && o.procura(cand)) {
                    saida.add(cand);
                }
            }
        }
        return saida;
    }

    /** Todas as sugestões: braille primeiro, depois Dosvox. */
    public static List<String> todas(String w, Ortografia o) {
        List<String> saida = new ArrayList<String>();
        for (String s : porUmPonto(w, o)) {
            if (!s.equals(w) && !saida.contains(s)) {
                saida.add(s);
            }
        }
        for (String s : o.alternativas(w)) {
            if (!s.equals(w) && !saida.contains(s)) {
                saida.add(s);
            }
        }
        return saida;
    }
}
