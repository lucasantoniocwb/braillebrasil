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

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * O dicionário do Dosvox já separado em prefixos, chaves e sufixos, num
 * arquivo binário gerado na compilação a partir dos arquivos diciona
 * originais. Guarda exatamente o que a leitura dos textos produz, na mesma
 * ordem; a busca continua sendo a do porte fiel. No aplicativo, ele é
 * consultado direto nos bytes (DicionarioCompacto), sem montar mapas.
 *
 * Formato (versão 3): "BBDIC" e a versão; a tabela de sufixos; as sugestões
 * (a quantidade e os pares, cada texto com o tamanho em 2 bytes, com o bit
 * 15 ligado quando é um byte por caractere em Latin-1, senão dois bytes por
 * caractere); e as tabelas de nomes, de exceções e do diciona.dic. As
 * tabelas estão descritas em DicionarioCompacto e só guardam Latin-1.
 */
public final class DicionarioBinario {
    private DicionarioBinario() {
    }

    private static final byte[] ASSINATURA = { 'B', 'B', 'D', 'I', 'C', 3 };

    public static byte[] escrever(Ortografia o) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(5 << 20);
        bytes.write(ASSINATURA);
        // Sufixos: chave e lista.
        List<String> chaves = new ArrayList<String>(o.sufixos().keySet());
        List<byte[]> regs = new ArrayList<byte[]>();
        for (String k : chaves) {
            ByteArrayOutputStream r = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(r);
            latin1(out, k);
            List<String> l = o.sufixos().get(k);
            out.writeInt(l.size());
            for (String x : l) {
                latin1(out, x);
            }
            out.flush();
            regs.add(r.toByteArray());
        }
        tabela(bytes, chaves, regs);
        // Sugestões, inteiras na memória do aplicativo.
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(o.sugestoes().size());
        for (String[] par : o.sugestoes()) {
            texto(out, par[0]);
            texto(out, par[1]);
        }
        out.flush();
        conjunto(bytes, o.nomes());
        conjunto(bytes, o.inexistentes());
        // O diciona.dic: prefixo em minúsculas e as entradas.
        chaves = new ArrayList<String>(o.dic().keySet());
        regs = new ArrayList<byte[]>();
        for (String k : chaves) {
            ByteArrayOutputStream r = new ByteArrayOutputStream();
            DataOutputStream d = new DataOutputStream(r);
            latin1(d, k);
            List<Ortografia.Entrada> l = o.dic().get(k);
            d.writeInt(l.size());
            for (Ortografia.Entrada e : l) {
                latin1(d, e.prefixo);
                latin1(d, e.resto);
            }
            d.flush();
            regs.add(r.toByteArray());
        }
        tabela(bytes, chaves, regs);
        return bytes.toByteArray();
    }

    private static void conjunto(ByteArrayOutputStream bytes, Set<String> c)
            throws IOException {
        List<String> chaves = new ArrayList<String>(c);
        List<byte[]> regs = new ArrayList<byte[]>();
        for (String k : chaves) {
            ByteArrayOutputStream r = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(r);
            latin1(out, k);
            out.flush();
            regs.add(r.toByteArray());
        }
        tabela(bytes, chaves, regs);
    }

    // Uma tabela: a quantidade, o índice em ordem de chave e os registros
    // na ordem original.
    private static void tabela(ByteArrayOutputStream bytes, final List<String> chaves,
            List<byte[]> regs) throws IOException {
        int n = chaves.size();
        int inicio = bytes.size() + 4 + 4 * n;
        int[] pos = new int[n];
        int p = inicio;
        for (int i = 0; i < n; i++) {
            pos[i] = p;
            p += regs.get(i).length;
        }
        Integer[] ordem = new Integer[n];
        for (int i = 0; i < n; i++) {
            ordem[i] = i;
        }
        Arrays.sort(ordem, new Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                return chaves.get(a).compareTo(chaves.get(b));
            }
        });
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(n);
        for (int i = 0; i < n; i++) {
            out.writeInt(pos[ordem[i]]);
        }
        out.flush();
        for (byte[] r : regs) {
            bytes.write(r);
        }
    }

    // Texto das tabelas: tamanho e um byte por caractere, só Latin-1.
    private static void latin1(DataOutputStream out, String s) throws IOException {
        if (s.length() > 0xFFFF) {
            throw new IOException("Texto grande demais: " + s.length());
        }
        out.writeShort(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c > 0xFF) {
                throw new IOException("Caractere fora do Latin-1 no dicionário: " + s);
            }
            out.write(c);
        }
    }

    // Texto só com Latin-1: tamanho com o bit 15 ligado e um byte por
    // caractere. Os outros: tamanho e dois bytes por caractere.
    private static void texto(DataOutputStream out, String s) throws IOException {
        if (s.length() > 0x7FFF) {
            throw new IOException("Texto grande demais: " + s.length());
        }
        boolean latin1 = true;
        for (int i = 0; i < s.length() && latin1; i++) {
            latin1 = s.charAt(i) <= 0xFF;
        }
        if (latin1) {
            out.writeShort(s.length() | 0x8000);
            for (int i = 0; i < s.length(); i++) {
                out.write(s.charAt(i));
            }
        } else {
            out.writeShort(s.length());
            out.writeChars(s);
        }
    }

    /**
     * Abre o binário para consulta direta nos bytes, conferindo que ele está
     * inteiro; null se não for um dicionário válido.
     */
    public static Ortografia ler(byte[] b) {
        try {
            for (int i = 0; i < ASSINATURA.length; i++) {
                if (b[i] != ASSINATURA[i]) {
                    return null;
                }
            }
            int p = ASSINATURA.length;
            DicionarioCompacto.Tabela suf = DicionarioCompacto.conferir(b,
                    DicionarioCompacto.LISTA, p);
            Leitor l = new Leitor(b);
            l.p = suf.fim;
            int n = l.i32();
            List<String[]> sug = new ArrayList<String[]>(n);
            for (int i = 0; i < n; i++) {
                sug.add(new String[] { l.texto(), l.texto() });
            }
            DicionarioCompacto.Tabela nomes = DicionarioCompacto.conferir(b,
                    DicionarioCompacto.CONJUNTO, l.p);
            DicionarioCompacto.Tabela inex = DicionarioCompacto.conferir(b,
                    DicionarioCompacto.CONJUNTO, nomes.fim);
            DicionarioCompacto.Tabela dic = DicionarioCompacto.conferir(b,
                    DicionarioCompacto.ENTRADAS, inex.fim);
            if (dic.fim != b.length) {
                return null;
            }
            return new Ortografia(new DicionarioCompacto(b, suf, nomes, inex, dic), sug);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static final class Leitor {
        final byte[] b;
        int p;

        Leitor(byte[] b) {
            this.b = b;
        }

        int i32() {
            int v = DicionarioCompacto.i32(b, p);
            p += 4;
            return v;
        }

        String texto() {
            int n = DicionarioCompacto.u16(b, p);
            p += 2;
            if ((n & 0x8000) != 0) {
                n &= 0x7FFF;
                String s = new String(b, p, n, StandardCharsets.ISO_8859_1);
                p += n;
                return s;
            }
            char[] c = new char[n];
            for (int i = 0; i < n; i++) {
                c[i] = (char) (((b[p] & 0xFF) << 8) | (b[p + 1] & 0xFF));
                p += 2;
            }
            return new String(c);
        }
    }

    /**
     * Toda chave guardada em cada tabela do binário é achada pela busca
     * binária? Com a conferência dos dados (diferenca), garante que nenhuma
     * palavra do dicionário deixa de ser encontrada. Devolve a primeira chave
     * não achada, ou null; null também se o dicionário não é o compacto.
     */
    public static String chaveNaoAchada(Ortografia o) {
        Ortografia.Dados d = o.dados();
        return d instanceof DicionarioCompacto ? ((DicionarioCompacto) d).chaveNaoAchada() : null;
    }

    /** As duas leituras têm exatamente os mesmos dados, na mesma ordem? */
    public static String diferenca(Ortografia a, Ortografia b) {
        if (!a.sufixos().keySet().equals(b.sufixos().keySet())) {
            return "chaves de sufixos diferentes";
        }
        List<String> ka = new ArrayList<String>(a.sufixos().keySet());
        List<String> kb = new ArrayList<String>(b.sufixos().keySet());
        if (!ka.equals(kb)) {
            return "ordem das chaves de sufixos diferente";
        }
        for (String k : ka) {
            if (!a.sufixos().get(k).equals(b.sufixos().get(k))) {
                return "sufixos da chave " + k + " diferentes";
            }
        }
        if (!a.dic().keySet().equals(b.dic().keySet())) {
            return "prefixos diferentes";
        }
        for (String k : a.dic().keySet()) {
            List<Ortografia.Entrada> ea = a.dic().get(k);
            List<Ortografia.Entrada> eb = b.dic().get(k);
            if (ea.size() != eb.size()) {
                return "entradas do prefixo " + k + " diferentes";
            }
            for (int i = 0; i < ea.size(); i++) {
                if (!ea.get(i).prefixo.equals(eb.get(i).prefixo)
                        || !ea.get(i).resto.equals(eb.get(i).resto)) {
                    return "entrada " + i + " do prefixo " + k + " diferente";
                }
            }
        }
        if (!a.inexistentes().equals(b.inexistentes())) {
            return "exceções diferentes";
        }
        if (!a.nomes().equals(b.nomes())) {
            return "nomes diferentes";
        }
        if (a.sugestoes().size() != b.sugestoes().size()) {
            return "sugestões diferentes";
        }
        for (int i = 0; i < a.sugestoes().size(); i++) {
            if (!a.sugestoes().get(i)[0].equals(b.sugestoes().get(i)[0])
                    || !a.sugestoes().get(i)[1].equals(b.sugestoes().get(i)[1])) {
                return "sugestão " + i + " diferente";
            }
        }
        return null;
    }
}
