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

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

/**
 * O único som do teclado: o de palavra errada (o textError.wav do NVDA, de
 * NV Access e colaboradores, GPL v2 ou posterior). Toca no volume de
 * acessibilidade, o mesmo do leitor de tela.
 */
final class Som {
    private final SoundPool pool;
    private final int errada;
    private volatile boolean pronto;

    Som(Context context) {
        pool = new SoundPool.Builder().setMaxStreams(2)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                .build();
        pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override
            public void onLoadComplete(SoundPool p, int id, int status) {
                pronto = status == 0;
            }
        });
        errada = pool.load(context, R.raw.erro, 1);
    }

    void errada() {
        if (pronto) {
            pool.play(errada, 1f, 1f, 1, 0, 1f);
        }
    }

    void liberar() {
        pool.release();
    }
}
