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

import android.os.Handler;
import android.os.HandlerThread;

/**
 * O fio onde acontece toda conversa com o campo do aplicativo: ler, gravar,
 * conferir e mandar teclas. Assim o fio dos toques e da fala nunca espera
 * um aplicativo lento. As tarefas rodam uma de cada vez, na ordem.
 */
final class FioDoCampo {
    private final Handler h;

    FioDoCampo() {
        HandlerThread t = new HandlerThread("BrailleBrasilCampo");
        t.start();
        h = new Handler(t.getLooper());
    }

    void fazer(Runnable r) {
        h.post(r);
    }

    void encerrar() {
        h.getLooper().quitSafely();
    }
}
