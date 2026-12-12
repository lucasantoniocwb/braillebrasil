/*
 * BrailleBrasil - teclado braille para Android
 * Copyright (C) 2026 Lucas Antonio Ferreira de Oliveira
 *
 * Porte para Java do ortografia.py de Lucas Antonio Ferreira de Oliveira,
 * que por sua vez é o porte do DVDIC.PAS, o verificador ortográfico do
 * Dosvox (NCE/UFRJ, hoje Instituto Tércio Pacitti). Os dicionários são os do
 * Dosvox: um trabalho iniciado pelos saudosos Glauco Férius Constantino de
 * Oliveira e Paulo Felicíssimo Ferreira e continuado por Lucas Antonio,
 * Glenda Ulhôa e Neiva Kimera.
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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Verificação ortográfica com os dicionários do Dosvox, porte fiel do
 * ortografia.py: a mesma busca (procura), a mesma regra de maiúscula no meio
 * e a mesma separação de palavras de uma linha.
 */
public final class Ortografia {

    public static final String VOGAIS = "AEIOUaeiouÁÉÍÓÚáéíóúÂÊÔâêôÀàÃÕãõüÜèìòùîûÈÌÒÙÎÛ-'";
    public static final String CONSOANTES = "bcdfghjklmnpqrstvwxyzçñBCDFGHJKLMNPQRSTVWXYZÇÑ";
    public static final String ALFABETO = VOGAIS + CONSOANTES;

    private static final boolean[] NO_ALFABETO = new boolean[0x10000];

    static {
        for (int i = 0; i < ALFABETO.length(); i++) {
            NO_ALFABETO[ALFABETO.charAt(i)] = true;
        }
    }

    public static boolean noAlfabeto(char c) {
        return NO_ALFABETO[c];
    }

    /** Uma linha do diciona.dic: o prefixo como escrito e o resto. */
    public static final class Entrada {
        public final String prefixo;
        public final String resto;

        public Entrada(String prefixo, String resto) {
            this.prefixo = prefixo;
            this.resto = resto;
        }
    }

    /**
     * Onde a busca consulta o dicionário. Os arquivos de texto são lidos em
     * mapas; o dicionário binário do aplicativo é consultado direto nos
     * bytes (DicionarioCompacto), sem montar objetos para cada palavra.
     */
    public interface Dados {
        /** A palavra, como escrita, está no diciona.nom? */
        boolean nome(String palavra);

        /** A palavra em minúsculas está no diciona.exc? */
        boolean inexistente(String baixa);

        /** As entradas do prefixo em minúsculas, na ordem do arquivo, ou null. */
        List<Entrada> entradas(String prefixo);

        /** Os sufixos da chave em minúsculas, na ordem do arquivo, ou null. */
        List<String> sufixos(String chave);

        // Tudo, para gravar e conferir o dicionário (lento; não usar na busca).
        Map<String, List<String>> todosSufixos();

        Map<String, List<Entrada>> todoDic();

        Set<String> todasInexistentes();

        Set<String> todosNomes();
    }

    // Os dados lidos dos arquivos de texto, em mapas.
    private static final class Mapas implements Dados {
        // self.sufixos: chave em minúsculas -> sufixos, na ordem do arquivo.
        final Map<String, List<String>> sufixos;
        // self.dic: prefixo em minúsculas -> entradas, na ordem do arquivo.
        final Map<String, List<Entrada>> dic;
        final Set<String> inexistentes;
        final Set<String> nomes;

        Mapas(Map<String, List<String>> sufixos, Map<String, List<Entrada>> dic,
                Set<String> inexistentes, Set<String> nomes) {
            this.sufixos = sufixos;
            this.dic = dic;
            this.inexistentes = inexistentes;
            this.nomes = nomes;
        }

        @Override
        public boolean nome(String palavra) {
            return nomes.contains(palavra);
        }

        @Override
        public boolean inexistente(String baixa) {
            return inexistentes.contains(baixa);
        }

        @Override
        public List<Entrada> entradas(String prefixo) {
            return dic.get(prefixo);
        }

        @Override
        public List<String> sufixos(String chave) {
            return sufixos.get(chave);
        }

        @Override
        public Map<String, List<String>> todosSufixos() {
            return sufixos;
        }

        @Override
        public Map<String, List<Entrada>> todoDic() {
            return dic;
        }

        @Override
        public Set<String> todasInexistentes() {
            return inexistentes;
        }

        @Override
        public Set<String> todosNomes() {
            return nomes;
        }
    }

    private final Dados dados;
    // self.sugestoes: pares (original, troca) do diciona.sug, na ordem.
    private final List<String[]> sugestoes;
    // O conteúdo inteiro, montado só quando alguém pede (gravar, conferir).
    private Map<String, List<String>> sufixosTodos;
    private Map<String, List<Entrada>> dicTodo;
    private Set<String> inexistentesTodas;
    private Set<String> nomesTodos;
    private final Map<String, Boolean> cache = new LinkedHashMap<String, Boolean>(
            64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> e) {
            return size() > 4096;
        }
    };

    public Ortografia(Map<String, List<String>> sufixos,
            Map<String, List<Entrada>> dic, Set<String> inexistentes,
            Set<String> nomes, List<String[]> sugestoes) {
        this(new Mapas(sufixos, dic, inexistentes, nomes), sugestoes);
    }

    public Ortografia(Dados dados, List<String[]> sugestoes) {
        this.dados = dados;
        this.sugestoes = sugestoes;
    }

    public List<String[]> sugestoes() {
        return sugestoes;
    }

    /** Onde a busca consulta o dicionário. */
    public Dados dados() {
        return dados;
    }

    public synchronized Map<String, List<String>> sufixos() {
        if (sufixosTodos == null) {
            sufixosTodos = dados.todosSufixos();
        }
        return sufixosTodos;
    }

    public synchronized Map<String, List<Entrada>> dic() {
        if (dicTodo == null) {
            dicTodo = dados.todoDic();
        }
        return dicTodo;
    }

    public synchronized Set<String> inexistentes() {
        if (inexistentesTodas == null) {
            inexistentesTodas = dados.todasInexistentes();
        }
        return inexistentesTodas;
    }

    public synchronized Set<String> nomes() {
        if (nomesTodos == null) {
            nomesTodos = dados.todosNomes();
        }
        return nomesTodos;
    }

    // ------------------------------------------------------------------
    //                      leitura dos arquivos diciona
    // ------------------------------------------------------------------

    /** Os cinco arquivos, como no ARQUIVOS do ortografia.py. */
    public static final String[] ARQUIVOS = { "diciona.dic", "diciona.suf",
            "diciona.exc", "diciona.nom", "diciona.sug" };

    /** Dicionário sem algum arquivo ou com o diciona.sug mal formado. */
    public static final class SemDicionario extends Exception {
        public SemDicionario(String msg) {
            super(msg);
        }
    }

    /** Lê os arquivos já carregados em bytes, como o carregar() do Python. */
    public static Ortografia ler(byte[] dic, byte[] suf, byte[] exc,
            byte[] nom, byte[] sug) throws SemDicionario {
        Map<String, List<String>> sufixos = new LinkedHashMap<String, List<String>>();
        String chave = null;
        List<String> lista = null;
        for (String linha : linhas(suf)) {
            String s = Py.strip(linha);
            if (s.isEmpty() || s.charAt(0) == '*') {
                continue;
            }
            if (s.charAt(0) == '[') {
                if (chave != null) {
                    sufixos.put(chave, lista);
                }
                chave = s.substring(1);
                if (chave.endsWith("]")) {
                    chave = chave.substring(0, chave.length() - 1);
                }
                chave = Py.lower(Py.strip(chave));
                lista = new ArrayList<String>();
            } else if (lista != null) {
                lista.add(s);
            }
        }
        if (chave != null) {
            sufixos.put(chave, lista);
        }

        Map<String, List<Entrada>> d = new LinkedHashMap<String, List<Entrada>>();
        for (String linha : linhas(dic)) {
            String s = Py.strip(linha);
            if (s.isEmpty() || s.charAt(0) == '*') {
                continue;
            }
            int p = s.indexOf(' ');
            String prefixo, resto;
            if (p < 0) {
                prefixo = s;
                resto = "=";
            } else {
                prefixo = s.substring(0, p);
                resto = Py.strip(s.substring(p + 1));
            }
            String k = Py.lower(prefixo);
            List<Entrada> l = d.get(k);
            if (l == null) {
                l = new ArrayList<Entrada>(1);
                d.put(k, l);
            }
            l.add(new Entrada(prefixo, resto));
        }

        Set<String> inex = new HashSet<String>();
        for (String linha : linhas(exc)) {
            String s = Py.strip(linha);
            if (!s.isEmpty() && s.charAt(0) != '*') {
                inex.add(Py.lower(s));
            }
        }
        Set<String> nms = new HashSet<String>();
        for (String linha : linhas(nom)) {
            String s = Py.strip(linha);
            if (!s.isEmpty() && s.charAt(0) != '*') {
                nms.add(s);
            }
        }
        // Como no Python: uma linha sem "=" impede o dicionário de carregar.
        List<String[]> sg = new ArrayList<String[]>();
        for (String s : linhas(sug)) {
            if (s.isEmpty()) {
                continue;
            }
            int p = s.indexOf('=');
            if (p < 1) {
                throw new SemDicionario("Linha errada no arquivo diciona.sug: " + s);
            }
            sg.add(new String[] { Py.strip(s.substring(0, p)), Py.strip(s.substring(p + 1)) });
        }
        return new Ortografia(sufixos, d, inex, nms, sg);
    }

    private static List<String> linhas(byte[] dados) {
        return Py.splitlines(Py.decodeCp1252(dados));
    }

    // ------------------------------------------------------------------
    //                                busca
    // ------------------------------------------------------------------

    /** maiuscula_no_meio */
    public static boolean maiusculaNoMeio(String palavra) {
        boolean temMinuscula = false;
        for (int i = 0; i < palavra.length(); i++) {
            if (Py.islower(palavra.charAt(i))) {
                temMinuscula = true;
                break;
            }
        }
        if (!temMinuscula) {
            return false;
        }
        for (int i = 1; i < palavra.length(); i++) {
            if (Py.isupper(palavra.charAt(i))
                    && "-'".indexOf(palavra.charAt(i - 1)) < 0) {
                return true;
            }
        }
        return false;
    }

    /** procura: a palavra existe no dicionário? */
    public synchronized boolean procura(String palavra) {
        Boolean r = cache.get(palavra);
        if (r != null) {
            return r;
        }
        boolean v = procuraSemCache(palavra);
        cache.put(palavra, v);
        return v;
    }

    private boolean procuraSemCache(String palavra) {
        if (dados.nome(palavra)) {
            return true;
        }
        if (maiusculaNoMeio(palavra)) {
            return false; // só vale o diciona.nom, mesmo que exista no diciona.dic
        }
        String baixa = Py.lower(palavra);
        if (dados.inexistente(baixa)) {
            return false;
        }
        for (int n = palavra.length(); n > 0; n--) {
            List<Entrada> entradas = dados.entradas(baixa.substring(0,
                    Math.min(n, baixa.length())));
            if (entradas == null || entradas.isEmpty()) {
                continue;
            }
            for (Entrada e : entradas) {
                for (String suf : Py.split(e.resto)) {
                    if (suf.equals("=")) {
                        if (Py.lower(e.prefixo).equals(baixa)) {
                            return true;
                        }
                    } else {
                        List<String> l = dados.sufixos(Py.lower(suf));
                        if (l == null) {
                            continue;
                        }
                        for (String s : l) {
                            if (Py.lower(e.prefixo + s).equals(baixa)) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    /** maiusc_ansi: maiúsculas como o maiuscAnsi do Dosvox (a..z e os acentuados do latim 1). */
    public static String maiuscAnsi(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'a' && c <= 'z') {
                sb.append((char) (c - 0x20));
            } else if (c >= 'à' && c <= 'þ' && c != '÷') {
                sb.append((char) (c - 0x20));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** alternativas: as sugestões do Dosvox (geraAlternativasDic), sem repetir. */
    public List<String> alternativas(String s) {
        List<String> lista = new ArrayList<String>();
        if (!procura(s)) {
            String chute = maiuscAnsi(s);
            if (procura(chute)) {
                poe(lista, chute);
            }
        } else {
            poe(lista, s);
        }
        if (!s.isEmpty() && VOGAIS.indexOf(s.charAt(0)) >= 0) {
            String chute = maiuscAnsi(s).charAt(0) + s.substring(1);
            if (procura(chute)) {
                poe(lista, chute);
            }
            chute = "h" + s;
            if (procura(chute)) {
                poe(lista, chute);
            }
        }
        for (int i = 0; i < s.length(); i++) {
            String prefixo = s.substring(0, i);
            String pesquisa = s.substring(i);
            for (String[] ot : sugestoes) {
                String orig = ot[0];
                if (!orig.isEmpty() && pesquisa.startsWith(orig)) {
                    String chute = prefixo + ot[1] + pesquisa.substring(orig.length());
                    if (procura(chute)) {
                        poe(lista, chute);
                    }
                }
            }
        }
        return lista;
    }

    private static void poe(List<String> lista, String x) {
        if (!lista.contains(x)) {
            lista.add(x);
        }
    }

    // ------------------------------------------------------------------
    //                    palavras dentro de uma linha
    // ------------------------------------------------------------------

    /** Uma palavra da linha: [inicio, fim) e o texto. */
    public static final class Palavra {
        public final int inicio;
        public final int fim;
        public final String texto;

        Palavra(int inicio, int fim, String texto) {
            this.inicio = inicio;
            this.fim = fim;
            this.texto = texto;
        }
    }

    /**
     * palavras_da_linha: letras do alfabeto do dicionário, com hífen ou
     * apóstrofo no meio quando seguidos de letra, como o Edivox separa.
     */
    public static List<Palavra> palavrasDaLinha(String s) {
        List<Palavra> saida = new ArrayList<Palavra>();
        int i = 0, n = s.length();
        while (i < n) {
            while (i < n && !noAlfabeto(s.charAt(i))) {
                i++;
            }
            if (i >= n) {
                break;
            }
            int ini = i;
            while (true) {
                while (i < n && noAlfabeto(s.charAt(i))
                        && "-'".indexOf(s.charAt(i)) < 0) {
                    i++;
                }
                if (i < n - 1 && "-'".indexOf(s.charAt(i)) >= 0
                        && noAlfabeto(s.charAt(i + 1))
                        && "-'".indexOf(s.charAt(i + 1)) < 0) {
                    i++;
                    continue;
                }
                break;
            }
            if (i == ini) { // hífen ou apóstrofo solto
                i++;
                continue;
            }
            saida.add(new Palavra(ini, i, s.substring(ini, i)));
        }
        return saida;
    }

    /** palavra_em: a palavra que contém a coluna col, ou null. */
    public static Palavra palavraEm(String s, int col) {
        for (Palavra p : palavrasDaLinha(s)) {
            if (p.inicio <= col && col < p.fim) {
                return p;
            }
            if (p.inicio > col) {
                break;
            }
        }
        return null;
    }

    /** palavra_antes: a palavra que termina em col, ou null. */
    public static Palavra palavraAntes(String s, int col) {
        for (Palavra p : palavrasDaLinha(s.substring(0, col))) {
            if (p.fim == col) {
                return p;
            }
        }
        return null;
    }

    /**
     * palavra_terminada: depois de digitar em col um caractere que não é
     * letra, a palavra que ele terminou, ou null.
     */
    public static Palavra palavraTerminada(String s, int col) {
        return col > 0 ? palavraAntes(s, col - 1) : null;
    }

    /** A palavra está certa? (sem dicionário carregado, toda palavra é certa) */
    public boolean certa(String palavra) {
        return procura(palavra);
    }
}
