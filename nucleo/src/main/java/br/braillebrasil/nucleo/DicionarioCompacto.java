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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * O dicionário consultado direto nos bytes do arquivo binário, sem montar um
 * objeto para cada palavra: a memória é a do próprio arquivo. Cada tabela tem
 * um índice com a posição dos registros em ordem de chave, para a busca
 * binária, seguido dos registros na ordem original dos arquivos diciona.
 *
 * Formato de cada tabela: a quantidade de registros (4 bytes), o índice (4
 * bytes por registro) e os registros. Um texto é o tamanho em 2 bytes e um
 * byte por caractere, em Latin-1. Os registros são de três tipos: um texto
 * (conjuntos), uma chave e uma lista de textos (sufixos), ou uma chave e uma
 * lista de pares prefixo e resto (as linhas do diciona.dic).
 *
 * Só lê; pode ser usado por vários fios ao mesmo tempo.
 */
final class DicionarioCompacto implements Ortografia.Dados {

    static final int CONJUNTO = 0;
    static final int LISTA = 1;
    static final int ENTRADAS = 2;

    /** Uma tabela dentro dos bytes. */
    static final class Tabela {
        final int tipo;
        final int n;
        final int indice;
        final int registros;
        final int fim;

        Tabela(int tipo, int n, int indice, int registros, int fim) {
            this.tipo = tipo;
            this.n = n;
            this.indice = indice;
            this.registros = registros;
            this.fim = fim;
        }
    }

    private final byte[] b;
    private final Tabela sufixos;
    private final Tabela nomes;
    private final Tabela inexistentes;
    private final Tabela dic;

    DicionarioCompacto(byte[] b, Tabela sufixos, Tabela nomes, Tabela inexistentes,
            Tabela dic) {
        this.b = b;
        this.sufixos = sufixos;
        this.nomes = nomes;
        this.inexistentes = inexistentes;
        this.dic = dic;
    }

    // ------------------------------------------------------------------
    //                              leitura

    static int u16(byte[] b, int p) {
        return ((b[p] & 0xFF) << 8) | (b[p + 1] & 0xFF);
    }

    static int i32(byte[] b, int p) {
        return ((b[p] & 0xFF) << 24) | ((b[p + 1] & 0xFF) << 16)
                | ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
    }

    private String texto(int p) {
        return new String(b, p + 2, u16(b, p), StandardCharsets.ISO_8859_1);
    }

    private int pulaTexto(int p) {
        return p + 2 + u16(b, p);
    }

    // Compara a chave com o texto em p, na mesma ordem de String.compareTo.
    private int compara(String chave, int p) {
        int n = u16(b, p);
        int lim = Math.min(n, chave.length());
        for (int i = 0; i < lim; i++) {
            int d = chave.charAt(i) - (b[p + 2 + i] & 0xFF);
            if (d != 0) {
                return d;
            }
        }
        return chave.length() - n;
    }

    // A posição do registro com esta chave, ou -1.
    private int busca(Tabela t, String chave) {
        int baixo = 0, alto = t.n - 1;
        while (baixo <= alto) {
            int meio = (baixo + alto) >>> 1;
            int p = i32(b, t.indice + 4 * meio);
            int c = compara(chave, p);
            if (c == 0) {
                return p;
            }
            if (c > 0) {
                baixo = meio + 1;
            } else {
                alto = meio - 1;
            }
        }
        return -1;
    }

    @Override
    public boolean nome(String palavra) {
        return busca(nomes, palavra) >= 0;
    }

    @Override
    public boolean inexistente(String baixa) {
        return busca(inexistentes, baixa) >= 0;
    }

    @Override
    public List<Ortografia.Entrada> entradas(String prefixo) {
        int p = busca(dic, prefixo);
        if (p < 0) {
            return null;
        }
        p = pulaTexto(p);
        int m = i32(b, p);
        p += 4;
        List<Ortografia.Entrada> l = new ArrayList<Ortografia.Entrada>(m);
        for (int i = 0; i < m; i++) {
            String pre = texto(p);
            p = pulaTexto(p);
            String resto = texto(p);
            p = pulaTexto(p);
            l.add(new Ortografia.Entrada(pre, resto));
        }
        return l;
    }

    @Override
    public List<String> sufixos(String chave) {
        int p = busca(sufixos, chave);
        return p < 0 ? null : lista(p);
    }

    private List<String> lista(int p) {
        p = pulaTexto(p);
        int m = i32(b, p);
        p += 4;
        List<String> l = new ArrayList<String>(m);
        for (int i = 0; i < m; i++) {
            l.add(texto(p));
            p = pulaTexto(p);
        }
        return l;
    }

    // ------------------------------------------------------------------
    //          tudo, na ordem original (para gravar e conferir)

    @Override
    public Map<String, List<String>> todosSufixos() {
        Map<String, List<String>> m = new LinkedHashMap<String, List<String>>();
        int p = sufixos.registros;
        for (int i = 0; i < sufixos.n; i++) {
            m.put(texto(p), lista(p));
            p = depois(sufixos.tipo, p);
        }
        return m;
    }

    @Override
    public Map<String, List<Ortografia.Entrada>> todoDic() {
        Map<String, List<Ortografia.Entrada>> m =
                new LinkedHashMap<String, List<Ortografia.Entrada>>();
        int p = dic.registros;
        for (int i = 0; i < dic.n; i++) {
            String k = texto(p);
            m.put(k, entradas(k));
            p = depois(dic.tipo, p);
        }
        return m;
    }

    @Override
    public Set<String> todasInexistentes() {
        return conjunto(inexistentes);
    }

    @Override
    public Set<String> todosNomes() {
        return conjunto(nomes);
    }

    private Set<String> conjunto(Tabela t) {
        Set<String> s = new HashSet<String>(t.n * 2);
        int p = t.registros;
        for (int i = 0; i < t.n; i++) {
            s.add(texto(p));
            p = pulaTexto(p);
        }
        return s;
    }

    /** A primeira chave guardada que a busca binária não acha, ou null. */
    String chaveNaoAchada() {
        for (Tabela t : new Tabela[] { sufixos, nomes, inexistentes, dic }) {
            int p = t.registros;
            for (int i = 0; i < t.n; i++) {
                String k = texto(p);
                if (busca(t, k) != p) {
                    return k;
                }
                p = depois(t.tipo, p);
            }
        }
        return null;
    }

    private int depois(int tipo, int p) {
        return depois(b, tipo, p);
    }

    // ------------------------------------------------------------------
    //                    conferência dos bytes ao abrir

    /** A posição logo depois do registro em p. */
    static int depois(byte[] b, int tipo, int p) {
        p += 2 + u16(b, p);
        if (tipo == CONJUNTO) {
            return p;
        }
        int m = i32(b, p);
        if (m < 0) {
            throw new IndexOutOfBoundsException();
        }
        p += 4;
        int textos = tipo == LISTA ? m : 2 * m;
        for (int i = 0; i < textos; i++) {
            p += 2 + u16(b, p);
        }
        return p;
    }

    /**
     * Confere uma tabela que começa em p: os registros cabem nos bytes, cada
     * posição do índice é o começo de um registro e as chaves do índice estão
     * em ordem crescente, sem repetir. Devolve a tabela, ou lança
     * IndexOutOfBoundsException ou IllegalArgumentException.
     */
    static Tabela conferir(byte[] b, int tipo, int p) {
        int n = i32(b, p);
        if (n < 0) {
            throw new IllegalArgumentException();
        }
        int indice = p + 4;
        int registros = indice + 4 * n;
        int[] inicios = new int[n];
        int q = registros;
        for (int i = 0; i < n; i++) {
            inicios[i] = q;
            q = depois(b, tipo, q);
            if (q > b.length) {
                throw new IndexOutOfBoundsException();
            }
        }
        Arrays.sort(inicios);
        DicionarioCompacto d = new DicionarioCompacto(b, null, null, null, null);
        String anterior = null;
        for (int i = 0; i < n; i++) {
            int r = i32(b, indice + 4 * i);
            if (Arrays.binarySearch(inicios, r) < 0) {
                throw new IllegalArgumentException();
            }
            String k = d.texto(r);
            if (anterior != null && anterior.compareTo(k) >= 0) {
                throw new IllegalArgumentException();
            }
            anterior = k;
        }
        return new Tabela(tipo, n, indice, registros, q);
    }
}
