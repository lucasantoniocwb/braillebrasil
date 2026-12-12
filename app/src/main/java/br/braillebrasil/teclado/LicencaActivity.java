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

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import android.app.Activity;
import android.os.Bundle;
import android.util.TypedValue;
import android.widget.ScrollView;
import android.widget.TextView;

/** Mostra o texto completo de uma das licenças, sem precisar de internet. */
public final class LicencaActivity extends Activity {
    static final String EXTRA_GPL = "gpl";

    @Override
    protected void onCreate(Bundle salvo) {
        super.onCreate(salvo);
        boolean gpl = getIntent().getBooleanExtra(EXTRA_GPL, true);
        setTitle(gpl ? "GNU General Public License" : "Licença Apache");
        String texto;
        try {
            InputStream in = getResources().openRawResource(gpl ? R.raw.gpl3 : R.raw.apache2);
            texto = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            in.close();
        } catch (Exception e) {
            texto = "Não consegui abrir o texto da licença.";
        }
        ScrollView s = new ScrollView(this);
        s.setFitsSystemWindows(true);
        TextView t = new TextView(this);
        t.setText(texto);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        int m = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 16,
                getResources().getDisplayMetrics());
        t.setPadding(m, m, m, m);
        s.addView(t);
        setContentView(s);
    }
}
