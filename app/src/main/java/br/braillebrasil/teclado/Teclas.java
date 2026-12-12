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

import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.inputmethod.InputConnection;

/**
 * O único lugar que manda teclas ao campo, como um teclado físico. Só passam
 * as teclas de uma lista fechada de letras, algarismos, pontuação, espaço,
 * apagar e modificadores. Qualquer outra tecla é recusada: não há nenhuma
 * tecla que envie, confirme ou mude de campo. A compilação também recusa o
 * código que cite as teclas e as ações de enviar (ver app/build.gradle).
 */
final class Teclas {
    private Teclas() {
    }

    private static final boolean[] PERMITIDA = new boolean[KeyEvent.getMaxKeyCode() + 1];

    static {
        for (int k = KeyEvent.KEYCODE_A; k <= KeyEvent.KEYCODE_Z; k++) {
            PERMITIDA[k] = true;
        }
        for (int k = KeyEvent.KEYCODE_0; k <= KeyEvent.KEYCODE_9; k++) {
            PERMITIDA[k] = true;
        }
        for (int k = KeyEvent.KEYCODE_NUMPAD_0; k <= KeyEvent.KEYCODE_NUMPAD_9; k++) {
            PERMITIDA[k] = true;
        }
        int[] outras = { KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_DEL,
                KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_SHIFT_LEFT,
                KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_ALT_LEFT,
                KeyEvent.KEYCODE_ALT_RIGHT, KeyEvent.KEYCODE_GRAVE,
                KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_EQUALS,
                KeyEvent.KEYCODE_LEFT_BRACKET, KeyEvent.KEYCODE_RIGHT_BRACKET,
                KeyEvent.KEYCODE_BACKSLASH, KeyEvent.KEYCODE_SEMICOLON,
                KeyEvent.KEYCODE_APOSTROPHE, KeyEvent.KEYCODE_COMMA,
                KeyEvent.KEYCODE_PERIOD, KeyEvent.KEYCODE_SLASH,
                KeyEvent.KEYCODE_AT, KeyEvent.KEYCODE_POUND, KeyEvent.KEYCODE_STAR,
                KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_DIVIDE,
                KeyEvent.KEYCODE_NUMPAD_MULTIPLY, KeyEvent.KEYCODE_NUMPAD_SUBTRACT,
                KeyEvent.KEYCODE_NUMPAD_ADD, KeyEvent.KEYCODE_NUMPAD_DOT,
                KeyEvent.KEYCODE_NUMPAD_COMMA, KeyEvent.KEYCODE_NUMPAD_EQUALS,
                KeyEvent.KEYCODE_NUMPAD_LEFT_PAREN, KeyEvent.KEYCODE_NUMPAD_RIGHT_PAREN };
        for (int k : outras) {
            PERMITIDA[k] = true;
        }
    }

    private static KeyCharacterMap mapa;

    private static KeyCharacterMap mapa() {
        if (mapa == null) {
            mapa = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
        }
        return mapa;
    }

    private static boolean permitida(KeyEvent e) {
        int k = e.getKeyCode();
        return k >= 0 && k < PERMITIDA.length && PERMITIDA[k];
    }

    /**
     * Digita o caractere como teclas, se o teclado virtual do Android tiver
     * teclas para ele e todas forem permitidas. Devolve false se não mandou
     * nada (o caractere tem de ir como texto). Quebras de linha nunca vão
     * como tecla.
     */
    static boolean digitar(InputConnection ic, char c) {
        if (c == '\n' || c == '\r' || c == '\t') {
            return false;
        }
        KeyEvent[] ev = mapa().getEvents(new char[] { c });
        if (ev == null || ev.length == 0) {
            return false;
        }
        for (KeyEvent e : ev) {
            if (!permitida(e)) {
                return false;
            }
        }
        for (KeyEvent e : ev) {
            ic.sendKeyEvent(e);
        }
        return true;
    }

    /** Aperta e solta a tecla de apagar para trás. */
    static void apagarParaTras(InputConnection ic) {
        apertar(ic, KeyEvent.KEYCODE_DEL);
    }

    private static void apertar(InputConnection ic, int codigo) {
        KeyEvent baixo = new KeyEvent(KeyEvent.ACTION_DOWN, codigo);
        KeyEvent cima = new KeyEvent(KeyEvent.ACTION_UP, codigo);
        if (permitida(baixo)) {
            ic.sendKeyEvent(baixo);
            ic.sendKeyEvent(cima);
        }
    }
}
