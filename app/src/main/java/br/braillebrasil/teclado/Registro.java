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

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import android.content.Context;

/**
 * Registro de tempos, para achar campos e aplicativos problemáticos. Anota
 * só o aplicativo, o tipo do campo, a operação, quanto tempo levou e se deu
 * certo, com tamanhos de texto. NUNCA anota o texto digitado. Fica só no
 * aparelho; sai dele só se o usuário compartilhar.
 */
final class Registro {
    private static final String ARQUIVO = "registro.txt";
    private static final long MAXIMO = 200 * 1024;
    private static final SimpleDateFormat HORA = new SimpleDateFormat("dd/MM HH:mm:ss.SSS", Locale.ROOT);

    private Registro() {
    }

    private static File arquivo(Context c) {
        return new File(c.createDeviceProtectedStorageContext().getFilesDir(), ARQUIVO);
    }

    /** Anota uma linha, se o registro estiver ligado. Chamar fora do fio dos toques. */
    static synchronized void anotar(Context c, Preferencias prefs, String linha) {
        if (!prefs.registro()) {
            return;
        }
        File f = arquivo(c);
        try {
            if (f.length() > MAXIMO) {
                cortar(f);
            }
            FileOutputStream out = new FileOutputStream(f, true);
            String s = HORA.format(new Date()) + " | " + linha + "\n";
            out.write(s.getBytes(StandardCharsets.UTF_8));
            out.close();
        } catch (Exception e) {
            // Registro é só ajuda; falhar nele não atrapalha o teclado.
        }
    }

    // Fica só com a metade mais nova.
    private static void cortar(File f) throws Exception {
        RandomAccessFile r = new RandomAccessFile(f, "r");
        long n = r.length();
        byte[] b = new byte[(int) (n / 2)];
        r.seek(n - b.length);
        r.readFully(b);
        r.close();
        Files.write(f.toPath(), b);
    }

    static synchronized String ler(Context c) {
        try {
            File f = arquivo(c);
            if (!f.isFile()) {
                return "";
            }
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    static synchronized void apagar(Context c) {
        File f = arquivo(c);
        if (f.isFile()) {
            f.delete();
        }
    }
}
