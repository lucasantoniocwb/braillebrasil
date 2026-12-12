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

import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

/**
 * O ÚNICO lugar do aplicativo que pode enviar. Só é chamado pelo gesto de
 * enviar (dois dedos para cima, duas vezes depressa). A compilação recusa
 * qualquer outro arquivo que cite a ação de enviar (ver app/build.gradle).
 * Nenhuma tecla é usada para enviar: só a ação que o próprio campo declara.
 */
final class Envio {
    private Envio() {
    }

    /**
     * A ação de enviar que o campo declara (enviar, ir, pesquisar ou
     * concluir), ou 0 se ele não tem. Ações que só mudam de campo não contam.
     */
    static int acao(EditorInfo info) {
        if (info == null) {
            return 0;
        }
        int a = info.imeOptions & EditorInfo.IME_MASK_ACTION;
        switch (a) {
        case EditorInfo.IME_ACTION_SEND:
        case EditorInfo.IME_ACTION_GO:
        case EditorInfo.IME_ACTION_SEARCH:
        case EditorInfo.IME_ACTION_DONE:
            return a;
        default:
            return 0;
        }
    }

    /** Pede ao campo a ação de enviar. */
    static boolean enviar(InputConnection ic, int acao) {
        if (ic == null || acao == 0) {
            return false;
        }
        return ic.performEditorAction(acao);
    }
}
