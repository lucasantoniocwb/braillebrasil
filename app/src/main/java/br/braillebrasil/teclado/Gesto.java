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

/**
 * Todos os gestos do teclado. É daqui que sai a lista mostrada na tela do
 * aplicativo, então ela nunca fica diferente do que o teclado faz.
 *
 * Direções do ponto de vista de quem segura o aparelho com a tela virada para
 * fora: direita é em direção à mão direita.
 *
 * Os deslizes valem quando o primeiro dedo sai da tela. Nos gestos de segurar
 * um ponto, dá para deslizar outro dedo várias vezes sem soltar o ponto
 * segurado.
 */
enum Gesto {
    DIGITAR("Digitar uma célula",
            "Tocar ao mesmo tempo os pontos da célula e soltar."),
    CALIBRAR("Calibrar o teclado",
            "Segurar parados os três dedos da mão esquerda por cerca de um segundo e soltar; depois fazer o mesmo com a mão direita."),
    PROXIMO_CARACTERE("Próximo caractere", "Deslizar o ponto 1 para a direita."),
    CARACTERE_ANTERIOR("Caractere anterior", "Deslizar o ponto 1 para a esquerda."),
    LER_CARACTERE("Ler o caractere", "Deslizar o ponto 1 para cima."),
    PROXIMA_PALAVRA("Próxima palavra", "Deslizar o ponto 2 para a direita."),
    PALAVRA_ANTERIOR("Palavra anterior", "Deslizar o ponto 2 para a esquerda."),
    LER_PALAVRA("Ler a palavra", "Deslizar o ponto 2 para cima."),
    ECO("Mudar o eco: nada, caracteres, palavras ou os dois",
            "Deslizar o ponto 2 para baixo."),
    PROXIMA_LINHA("Próxima linha", "Deslizar o ponto 3 para a direita."),
    LINHA_ANTERIOR("Linha anterior", "Deslizar o ponto 3 para a esquerda."),
    LER_LINHA("Ler a linha", "Deslizar o ponto 3 para cima."),
    INICIO_DO_TEXTO("Início do texto",
            "Segurar o ponto 6 e deslizar um dedo da mão esquerda para a esquerda."),
    FIM_DO_TEXTO("Fim do texto",
            "Segurar o ponto 6 e deslizar um dedo da mão esquerda para a direita."),
    LER_TUDO("Ler todo o texto",
            "Segurar o ponto 6 e deslizar um dedo da mão esquerda para cima."),
    ESPACO("Espaço",
            "Tocar só o ponto 5, ou deslizar o ponto 4 ou o ponto 5 para a direita. Duas vezes depressa depois de uma palavra: ponto final e espaço."),
    NOVA_LINHA("Nova linha",
            "Deslizar o ponto 4 para baixo, ou dois dedos da mão direita juntos para a direita, como os pontos 4 e 5. Segurando um desses dedos e deslizando o outro para a direita, repete. Nunca envia: em campo de uma linha vira espaço."),
    APAGAR_CARACTERE("Apagar caractere", "Deslizar o ponto 4 para a esquerda."),
    APAGAR_PALAVRA("Apagar palavra",
            "Deslizar o ponto 5 para a esquerda, ou dois dedos da mão direita juntos para a esquerda, como os pontos 4 e 5. Segurando um desses dedos e deslizando o outro para a esquerda, repete."),
    APAGAR_LINHA("Apagar linha", "Deslizar o ponto 6 para a esquerda, duas vezes depressa."),
    APAGAR_TUDO("Apagar todo o texto",
            "Segurar o ponto 3 e deslizar um dedo da mão direita para a esquerda."),
    COPIAR_TUDO("Copiar todo o texto para a área de transferência",
            "Deslizar o ponto 6 para a direita."),
    COLAR("Colar a área de transferência", "Deslizar o ponto 6 para cima."),
    PROXIMA_SUGESTAO("Próxima sugestão de grafia, trocando a palavra",
            "Segurar o ponto 4 e deslizar um dedo da mão esquerda para baixo. Passando da última, volta a palavra original."),
    SUGESTAO_ANTERIOR("Sugestão anterior de grafia",
            "Segurar o ponto 4 e deslizar um dedo da mão esquerda para cima."),
    CONTAR("Contar linhas, palavras e caracteres",
            "Segurar o ponto 1 e deslizar um dedo da mão direita para baixo."),
    MODO_ENTREGA("Alternar a entrega neste aplicativo: de uma vez ou um a um",
            "Segurar o ponto 3 e deslizar um dedo da mão direita para a direita."),
    TECLADO_NORMAL("Gravar e passar para o teclado normal",
            "Deslizar o ponto 5 para baixo, duas vezes depressa."),
    ENVIAR("Gravar, enviar e fechar o teclado",
            "Deslizar dois dedos juntos para cima, duas vezes depressa. Só funciona em campos que têm ação de enviar."),
    FECHAR("Gravar e fechar o teclado",
            "Deslizar três dedos juntos para baixo.");

    final String acao;
    final String comoFazer;

    Gesto(String acao, String comoFazer) {
        this.acao = acao;
        this.comoFazer = comoFazer;
    }

    /** Gesto de um ponto só deslizando (ponto de 1 a 6). */
    static Gesto deUmPonto(int ponto, byte direcao) {
        switch (ponto) {
        case 1:
            return escolhe(direcao, CARACTERE_ANTERIOR, PROXIMO_CARACTERE, null, LER_CARACTERE);
        case 2:
            return escolhe(direcao, PALAVRA_ANTERIOR, PROXIMA_PALAVRA, ECO, LER_PALAVRA);
        case 3:
            return escolhe(direcao, LINHA_ANTERIOR, PROXIMA_LINHA, null, LER_LINHA);
        case 4:
            return escolhe(direcao, APAGAR_CARACTERE, ESPACO, NOVA_LINHA, null);
        case 5:
            return escolhe(direcao, APAGAR_PALAVRA, ESPACO, TECLADO_NORMAL, null);
        case 6:
            return escolhe(direcao, APAGAR_LINHA, COPIAR_TUDO, null, COLAR);
        default:
            return null;
        }
    }

    /** Gesto de segurar um ponto e deslizar outro dedo. */
    static Gesto segurando(int segurado, int deslizando, byte direcao) {
        boolean esquerda = deslizando <= 3;
        if (segurado == 6 && esquerda) {
            return escolhe(direcao, INICIO_DO_TEXTO, FIM_DO_TEXTO, null, LER_TUDO);
        }
        if (segurado == 3 && !esquerda) {
            return escolhe(direcao, APAGAR_TUDO, MODO_ENTREGA, null, null);
        }
        if (segurado == 1 && !esquerda) {
            return escolhe(direcao, null, null, CONTAR, null);
        }
        if (segurado == 4 && esquerda) {
            return escolhe(direcao, null, null, PROXIMA_SUGESTAO, SUGESTAO_ANTERIOR);
        }
        return null;
    }

    private static Gesto escolhe(byte direcao, Gesto esquerda, Gesto direita,
            Gesto baixo, Gesto cima) {
        switch (direcao) {
        case Disposicao.Toque.ESQUERDA:
            return esquerda;
        case Disposicao.Toque.DIREITA:
            return direita;
        case Disposicao.Toque.BAIXO:
            return baixo;
        case Disposicao.Toque.CIMA:
            return cima;
        default:
            return null;
        }
    }

    /** Os gestos que só valem feitos duas vezes depressa. */
    boolean exigeDuasVezes() {
        return this == APAGAR_LINHA || this == TECLADO_NORMAL || this == ENVIAR;
    }
}
