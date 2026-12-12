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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;

import org.junit.Test;

public class NucleoTest {

    // Digita células separadas por espaço; "0" é o gesto de espaço.
    private static String digita(String celulas) {
        Grafia g = new Grafia();
        g.reiniciar('\0');
        StringBuilder sb = new StringBuilder();
        for (String t : celulas.split(" ")) {
            if (t.equals("0")) {
                sb.append(g.concluir().texto).append(' ');
                g.anterior(' ');
                continue;
            }
            sb.append(g.celula(Grafia.c(t)).texto);
        }
        sb.append(g.concluir().texto);
        return sb.toString();
    }

    @Test
    public void grafia() {
        assertEquals("ss", digita("234 234"));
        assertEquals("ssa", digita("234 234 1"));
        assertEquals("assim", digita("1 234 234 24 134"));
        assertEquals("Brasil", digita("46 12 1235 1 234 24 123"));
        assertEquals("BRASIL", digita("46 46 12 1235 1 234 24 123"));
        assertEquals("123", digita("3456 1 12 14"));
        assertEquals("1,5", digita("3456 1 2 15"));
        assertEquals("1.000", digita("3456 1 3 245 245 245"));
        assertEquals("1+1", digita("3456 1 235 1"));
        assertEquals("2(3+4)", digita("3456 12 126 14 235 145 345"));
        assertEquals("12:30", digita("3456 1 12 25 14 245"));
        assertEquals("1A", digita("3456 1 46 1"));
        assertEquals("1 a", digita("3456 1 0 1"));
        // Depois do sinal de número, letras de k a z são inválidas.
        assertEquals("1", digita("3456 1 13"));
        assertEquals("1", digita("3456 1 135"));
        assertEquals("#", digita("3456 3456"));
        assertEquals("#tag", digita("3456 3456 2345 1 1245"));
        assertEquals("(x)", digita("126 3 1346 6 345"));
        assertEquals("[x]", digita("12356 3 1346 6 23456"));
        assertEquals("(5)", digita("126 3456 15 345"));
        assertEquals("d'água", digita("145 6 12356 1245 136 1"));
        assertEquals("R$", digita("46 1235 56"));
        assertEquals("x/y", digita("1346 6 2 13456"));
        assertEquals("50%", digita("3456 15 245 456 356"));
        assertEquals("a_b", digita("1 46 36 12"));
        assertEquals("ação", digita("1 12346 345 135"));
        assertEquals("vos-á.", digita("1236 135 234 36 12356 3"));
        assertEquals("«x»", digita("6 236 1346 6 236"));
        // Os acentos soltos nunca são digitados.
        assertEquals("", digita("4 2346"));
        assertEquals("", digita("456 2346"));
        assertEquals("", digita("45 2346"));
        Grafia g = new Grafia();
        g.reiniciar('\0');
        assertTrue(g.celula(Grafia.c("4")).pendente);
        assertTrue(g.celula(Grafia.c("2346")).invalida);
        g.reiniciar('\0');
        g.celula(Grafia.c("3456"));
        assertTrue(g.celula(Grafia.c("13")).invalida);
    }

    @Test
    public void grafiaSoLatin1() {
        // Todas as sequências de até duas células só produzem Latin-1 e nunca
        // os acentos soltos.
        for (int a = 1; a < 64; a++) {
            for (int b = 0; b < 64; b++) {
                Grafia g = new Grafia();
                g.reiniciar('\0');
                String s = g.celula(a).texto + (b > 0 ? g.celula(b).texto : "") + g.concluir().texto;
                for (int i = 0; i < s.length(); i++) {
                    assertTrue(s.charAt(i) <= 0xFF);
                    assertTrue(Grafia.BLOQUEADOS.indexOf(s.charAt(i)) < 0);
                }
            }
        }
    }

    @Test
    public void editor() {
        Editor e = new Editor();
        e.definir("", 0);
        e.inserir("ola mundo");
        assertEquals("mundo", e.moverPalavra(-1));
        assertEquals("ola", e.moverPalavra(-1));
        assertNull(e.moverPalavra(-1));
        assertEquals("mundo", e.moverPalavra(1));
        assertNull(e.moverPalavra(1));
        assertEquals("o", e.moverCaractere(-1));
        assertEquals("o", e.apagarCaractere().texto);
        assertEquals("ola mund", e.texto());
        assertEquals("d", e.apagarCaractere().texto);
        assertEquals("mun", e.apagarPalavra().texto);
        e.definir("ola kasa. ", 10);
        int[] w = e.palavraAntesDoCursor();
        assertEquals("kasa", e.texto().substring(w[0], w[1]));
        e.definir("linha um\nlinha dois\nfim", 22);
        assertEquals("linha dois", e.moverLinha(-1));
        e.apagarLinha();
        assertEquals("linha um\nfim", e.texto());
    }

    @Test
    public void latin1() {
        Latin1 l = new Latin1(new Latin1.Unicode() {
            @Override
            public int combinacao(int cp) {
                return com.ibm.icu.lang.UCharacter.getCombiningClass(cp);
            }

            @Override
            public String transliterar(String s) {
                return null;
            }
        });
        assertEquals("oi tudo", l.converter("oi 😀 tudo"));
        assertEquals("oi tudo", l.converter("oi😀tudo"));
        assertEquals("", l.converter("😀"));
        assertEquals("(TM)", l.converter("™"));
        assertEquals("\"aspas\"", l.converter("“aspas”"));
        assertEquals("a...b", l.converter("a…b"));
        assertEquals("fim", l.converter("ﬁm"));
        assertEquals("café", l.converter("café"));
        assertEquals("EUR 10", l.converter("€ 10"));
        assertEquals("ação", l.converter("ação"));
    }

    @Test
    public void ortografiaEBinario() throws Exception {
        File d = new File(System.getProperty("dicionario", "../dicionario"));
        byte[][] a = new byte[5][];
        for (int i = 0; i < 5; i++) {
            a[i] = Files.readAllBytes(new File(d, Ortografia.ARQUIVOS[i]).toPath());
        }
        Ortografia texto = Ortografia.ler(a[0], a[1], a[2], a[3], a[4]);
        Ortografia bin = DicionarioBinario.ler(DicionarioBinario.escrever(texto));
        assertNotNull(bin);
        assertNull(DicionarioBinario.diferenca(texto, bin));
        assertNull(DicionarioBinario.chaveNaoAchada(bin));
        // Algumas palavras de cada tipo respondem igual nas duas formas.
        for (String w : new String[] { "casa", "Casa", "CASA", "casas", "cantaríamos",
                "kasa", "CaSa", "Brasil", "brasil", "água", "guarda-chuva", "d'água",
                "inconstitucionalissimamente", "xyzw", "", "a", "é", "ção" }) {
            assertEquals(w, texto.procura(w), bin.procura(w));
        }
        assertTrue(bin.procura("casa"));
        assertTrue(bin.procura("Casa"));
        assertTrue(bin.procura("CASA"));
        assertTrue(bin.procura("cantaríamos"));
        assertFalse(bin.procura("kasa"));
        assertFalse(bin.procura("CaSa"));
        assertEquals(2, Ortografia.palavrasDaLinha("guarda-chuva d'água").size());
        assertTrue(Sugestoes.porUmPonto("abacaxj", bin).contains("abacaxi"));
        assertTrue(bin.alternativas("orrível").contains("horrível"));
        assertFalse(Sugestoes.todas("kasa", bin).contains("kasa"));
    }
}
