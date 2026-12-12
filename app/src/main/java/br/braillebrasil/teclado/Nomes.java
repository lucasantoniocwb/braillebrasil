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

/** Como falar cada caractere e trechos de texto. */
final class Nomes {
    private Nomes() {
    }

    static String de(char c) {
        switch (c) {
        case ' ': return "espaço";
        case '\n': return "nova linha";
        case '\t': return "tabulação";
        case '.': return "ponto";
        case ',': return "vírgula";
        case ';': return "ponto e vírgula";
        case ':': return "dois pontos";
        case '?': return "interrogação";
        case '!': return "exclamação";
        case '-': return "hífen";
        case '"': return "aspas";
        case '\'': return "apóstrofo";
        case '(': return "abre parênteses";
        case ')': return "fecha parênteses";
        case '[': return "abre colchetes";
        case ']': return "fecha colchetes";
        case '{': return "abre chaves";
        case '}': return "fecha chaves";
        case '/': return "barra";
        case '\\': return "barra invertida";
        case '|': return "barra vertical";
        case '*': return "asterisco";
        case '@': return "arroba";
        case '$': return "cifrão";
        case '%': return "por cento";
        case '=': return "igual";
        case '+': return "mais";
        case '×': return "vezes";
        case '÷': return "dividido";
        case '<': return "menor que";
        case '>': return "maior que";
        case '°': return "grau";
        case 'º': return "ordinal masculino";
        case 'ª': return "ordinal feminino";
        case '«': return "abre aspas angulares";
        case '»': return "fecha aspas angulares";
        case '¬': return "negação";
        case '_': return "sublinhado";
        case '#': return "cerquilha";
        case '&': return "e comercial";
        case '¢': return "centavo";
        case '£': return "libra";
        case '¥': return "iene";
        case 'µ': return "micro";
        case '¤': return "moeda";
        case '¶': return "parágrafo";
        case '§': return "parágrafo jurídico";
        case '~': return "til";
        case '^': return "circunflexo";
        case '`': return "acento grave";
        case '´': return "acento agudo";
        case '¨': return "trema";
        case '©': return "copyright";
        case '®': return "marca registrada";
        case '¿': return "interrogação invertida";
        case '¡': return "exclamação invertida";
        case ' ': return "espaço fixo";
        default:
        }
        // A letra maiúscula vai só como a letra: o leitor de tela indica a
        // maiúscula do jeito configurado nele, como mudando o tom.
        return String.valueOf(c);
    }

    /** Um trecho: um caractere pelo nome; mais de um, como texto. */
    static String trecho(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        if (s.length() == 1) {
            return de(s.charAt(0));
        }
        if (s.trim().isEmpty()) {
            return s.length() + " espaços";
        }
        return s.replace('\n', ' ');
    }
}
