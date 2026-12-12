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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/**
 * Usado na compilação: lê os arquivos diciona originais, grava o dicionário
 * binário e confere, lendo o binário de volta, que ele tem exatamente os
 * mesmos dados e que a busca acha cada chave guardada. Qualquer diferença
 * faz a compilação falhar.
 *
 * Uso: Conversor PASTA_DOS_DICIONA ARQUIVO_BINARIO
 */
public final class Conversor {
    private Conversor() {
    }

    public static void main(String[] args) throws Exception {
        File pasta = new File(args[0]);
        File saida = new File(args[1]);
        byte[][] arquivos = new byte[Ortografia.ARQUIVOS.length][];
        StringBuilder faltam = new StringBuilder();
        for (int i = 0; i < arquivos.length; i++) {
            File f = new File(pasta, Ortografia.ARQUIVOS[i]);
            if (!f.isFile()) {
                faltam.append(faltam.length() > 0 ? ", " : "").append(f.getName());
                continue;
            }
            arquivos[i] = Files.readAllBytes(f.toPath());
        }
        if (faltam.length() > 0) {
            falha("Faltam na pasta " + pasta + ": " + faltam);
        }
        Ortografia texto = Ortografia.ler(arquivos[0], arquivos[1],
                arquivos[2], arquivos[3], arquivos[4]);
        byte[] bin = DicionarioBinario.escrever(texto);
        Ortografia volta = DicionarioBinario.ler(bin);
        if (volta == null) {
            falha("O dicionário binário gerado não pôde ser lido de volta.");
        }
        String dif = DicionarioBinario.diferenca(texto, volta);
        if (dif != null) {
            falha("O dicionário binário difere dos arquivos originais: " + dif);
        }
        // A busca direta nos bytes acha cada chave guardada.
        String chave = DicionarioBinario.chaveNaoAchada(volta);
        if (chave != null) {
            falha("A busca no dicionário binário não acha: " + chave);
        }
        File dir = saida.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Não consegui criar " + dir);
        }
        Files.write(saida.toPath(), bin);
        System.out.println("Dicionário binário conferido: " + texto.dic().size()
                + " prefixos, " + texto.sufixos().size() + " chaves de sufixos, "
                + texto.inexistentes().size() + " exceções, "
                + texto.nomes().size() + " nomes, " + texto.sugestoes().size()
                + " sugestões, " + bin.length + " bytes.");
    }

    private static void falha(String msg) {
        System.err.println(msg);
        System.exit(1);
    }
}
