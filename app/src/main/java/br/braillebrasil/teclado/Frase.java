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

import java.util.ArrayList;
import java.util.List;

/** O que o teclado vai falar, em trechos; as letras maiúsculas vão em tom agudo. */
final class Frase {

    static final class Trecho {
        final String texto;
        final boolean agudo;

        Trecho(String texto, boolean agudo) {
            this.texto = texto;
            this.agudo = agudo;
        }
    }

    private final List<Trecho> trechos = new ArrayList<Trecho>();

    Frase() {
    }

    Frase(String s) {
        junta(s);
    }

    /** Acrescenta um trecho no tom normal. */
    Frase junta(String s) {
        if (s != null && !s.isEmpty()) {
            trechos.add(new Trecho(s, false));
        }
        return this;
    }

    /** Acrescenta um trecho em tom agudo (letra maiúscula). */
    Frase agudo(String s) {
        if (s != null && !s.isEmpty()) {
            trechos.add(new Trecho(s, true));
        }
        return this;
    }

    /** Acrescenta um caractere pelo nome; a letra maiúscula vai em tom agudo. */
    Frase caractere(char c) {
        return Character.isUpperCase(c) ? agudo(Nomes.de(c)) : junta(Nomes.de(c));
    }

    boolean vazia() {
        return trechos.isEmpty();
    }

    /** Os trechos, juntando os vizinhos de mesmo tom numa fala só. */
    List<Trecho> juntos() {
        List<Trecho> saida = new ArrayList<Trecho>();
        StringBuilder sb = new StringBuilder();
        Boolean agudoAtual = null;
        for (Trecho t : trechos) {
            if (agudoAtual != null && agudoAtual != t.agudo) {
                saida.add(new Trecho(sb.toString(), agudoAtual));
                sb.setLength(0);
            }
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(t.texto);
            agudoAtual = t.agudo;
        }
        if (agudoAtual != null) {
            saida.add(new Trecho(sb.toString(), agudoAtual));
        }
        return saida;
    }

    /** Tudo num texto só, para o aviso de acessibilidade de reserva. */
    String corrido() {
        StringBuilder sb = new StringBuilder();
        for (Trecho t : trechos) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(t.texto);
        }
        return sb.toString();
    }
}
