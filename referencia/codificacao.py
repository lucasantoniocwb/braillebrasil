# Copyright (C) 2026 Lucas Antonio Ferreira de Oliveira
# SPDX-License-Identifier: GPL-3.0-or-later
"""Detecção da codificação de arquivos de texto.

Copiado do novos.py: reconhece UTF-8 (com e sem marca), UTF-16, ASCII,
Latin-1, Windows-1252 e o antigo DOS (CP850), inclusive linha a linha em
arquivos misturados.
"""

import codecs
import re


def _c1_tolerante(erro):
    # bytes que o CP1252 nao define viram o caractere de mesmo numero, como faz o Windows
    return "".join(chr(b) for b in erro.object[erro.start:erro.end]), erro.end


codecs.register_error("c1_tolerante", _c1_tolerante)


PT_MINUSCULAS = set("áàâãéêíóôõúüç")
PT_MAIUSCULAS = set("ÁÀÂÃÉÊÍÓÔÕÚÜÇ")
PALAVRAS_COM_CRASE = {"à", "às", "àquele", "àquela", "àqueles", "àquelas", "àquilo"}
INICIAIS_MAIUSCULAS = set("ÁÀÂÉÊÍÓÔÚ")       # nenhuma palavra comeca com Ç, Ã, Õ ou Ü
PONTUACAO_COLADA_LEGITIMA = set("’‘“”«»–—…'\"´`ºª°")


_BORDAS = "".join(sorted(PONTUACAO_COLADA_LEGITIMA)) + "!#$%&()*+,-./:;<=>?@[\\]^_{|}~¿¡0123456789"


def nota_portugues(texto):
    """Palavra a palavra: +1 se tem forma de portugues, -1 se tem caractere improvavel."""
    nota = 0
    for palavra in texto.split():
        p = palavra.strip(_BORDAS)
        if not p or p.isascii():
            continue
        miolo = p.replace("-", "").replace("'", "").replace("\u2019", "")
        if not miolo or not all(c.isalpha() for c in miolo):
            nota -= 1
            continue
        boa = True
        if ("à" in miolo or "À" in miolo) and miolo.lower() not in PALAVRAS_COM_CRASE:
            boa = False                      # em portugues, "à" so existe nestas palavras
        for k, c in enumerate(miolo):
            if not boa:
                break
            if ord(c) < 0x80:
                continue
            if c in PT_MINUSCULAS:
                continue
            if c in PT_MAIUSCULAS and (miolo.isupper() or (k == 0 and c in INICIAIS_MAIUSCULAS)):
                continue
            boa = False
        nota += 1 if boa else -1
    return nota


def decodificar_linha_um_byte(linha):
    """Devolve (texto em CP1252, nota CP1252, texto em CP850 ou None, nota CP850)."""
    como_1252 = linha.decode("cp1252", "c1_tolerante")
    try:
        como_850 = linha.decode("cp850")
    except UnicodeDecodeError:
        return como_1252, nota_portugues(como_1252), None, None
    return como_1252, nota_portugues(como_1252), como_850, nota_portugues(como_850)


# como as letras portuguesas do DOS aparecem quando lidas em CP1252 (sem as que tambem sao legitimas)
RE_SINAIS_DOS = re.compile("[\u201a\u0192\u2021\u02c6\u00a1\u00a2\u00a3\u00b5\u00b6\u00c6\u00d2\u00d6\u00e4\u00e5\x81\x90\u00a0]")


def detectar_e_decodificar(dados):
    """Devolve (texto, codificacao, linhas_dos) ou (None, motivo, 0)."""
    if dados.startswith(b"\xef\xbb\xbf"):
        return dados[3:].decode("utf-8", "replace"), "UTF-8 com marca", 0
    if dados.startswith((b"\xff\xfe", b"\xfe\xff")):
        return dados.decode("utf-16", "replace"), "UTF-16", 0
    amostra = dados[:65536]
    if b"\x00" in amostra:
        pares, impares = amostra[1::2], amostra[0::2]
        for zeros, outros, cod in ((pares, impares, "utf-16-le"), (impares, pares, "utf-16-be")):
            if len(zeros) >= 4 and zeros.count(0) > 0.9 * len(zeros) and outros.count(0) < 0.05 * len(outros):
                texto = dados.decode(cod, "replace")
                imprimiveis = sum(1 for c in texto[:20000] if c.isprintable() or c in "\r\n\t")
                if imprimiveis >= 0.95 * min(len(texto), 20000):
                    return texto, "UTF-16", 0
        return None, "binário", 0
    if dados.isascii():
        return dados.decode("ascii"), "ASCII", 0
    try:
        return dados.decode("utf-8"), "UTF-8", 0
    except UnicodeDecodeError:
        pass
    if not re.search(rb"[\x80-\x9f]", dados):
        return dados.decode("latin-1"), "Latin-1", 0
    # caminho rapido: sem nenhum sinal tipico de texto do DOS, e CP1252 puro
    como_1252 = dados.decode("cp1252", "c1_tolerante")
    if not RE_SINAIS_DOS.search(como_1252):
        return como_1252, "CP1252", 0
    # CP1252 ou DOS (CP850): a maioria do arquivo decide; uma linha so vai contra
    # a maioria quando a diferenca e clara
    linhas = dados.splitlines(keepends=True)
    analise = []
    soma_1252 = soma_850 = 0
    for linha in linhas:
        if linha.isascii():
            analise.append(("ascii", linha.decode("ascii")))
            continue
        try:
            analise.append(("utf8", linha.decode("utf-8")))   # linha em UTF-8 no meio de um arquivo ANSI
            continue
        except UnicodeDecodeError:
            pass
        t1, n1, t8, n8 = decodificar_linha_um_byte(linha)
        soma_1252 += n1
        soma_850 += n8 if n8 is not None else n1 - 1
        analise.append(("um", (t1, n1, t8, n8)))
    arquivo_dos = soma_850 > soma_1252
    partes, linhas_dos = [], 0
    linhas_utf8 = linhas_altas = 0
    for tipo, conteudo in analise:
        if tipo == "ascii":
            partes.append(conteudo)
            continue
        linhas_altas += 1
        if tipo == "utf8":
            partes.append(conteudo)
            linhas_utf8 += 1
            continue
        t1, n1, t8, n8 = conteudo
        if t8 is None:
            partes.append(t1)
            continue
        if arquivo_dos:
            usar_850 = not (n1 >= n8 + 2)
        else:
            usar_850 = n8 >= n1 + 2
        partes.append(t8 if usar_850 else t1)
        linhas_dos += usar_850
    if linhas_utf8 and linhas_utf8 + linhas_dos < linhas_altas or linhas_utf8 and linhas_dos:
        rotulo = "codificações misturadas"
    elif linhas_dos == linhas_altas:
        rotulo = "CP850 (DOS)"
    elif linhas_dos:
        rotulo = "CP1252 e CP850 misturados"
    else:
        rotulo = "CP1252"
    return "".join(partes), rotulo, linhas_dos


# =================================================================== UTF-8 lido como ANSI

def _c1_volta(erro):
    # Inverso do c1_tolerante: os caracteres U+0080 a U+009F voltam ao seu byte.
    trecho = erro.object[erro.start:erro.end]
    if all(0x80 <= ord(c) <= 0x9f for c in trecho):
        return bytes(ord(c) for c in trecho), erro.end
    raise erro


codecs.register_error("c1_volta", _c1_volta)

# Primeiro byte de uma sequência UTF-8 de 2 a 4 bytes, seguido de bytes de
# continuação, como aparecem quando lidos em Windows-1252.
_CONTINUACAO = "\u0080-¿€‚ƒ„…†‡ˆ‰Š" \
               "‹ŒŽ‘’“”•–—˜™š" \
               "›œžŸ"
# Só os primeiros bytes comuns nesse lixo em textos ocidentais: Â Ã Å Æ Ë
# (2 bytes) e â ï (3 bytes). Assim "«É»" e afins nunca são tocados.
RE_EMBARALHADO = re.compile("[\u00c2\u00c3\u00c5\u00c6\u00cb][" + _CONTINUACAO + "]"
                            "|[\u00e2\u00ef][" + _CONTINUACAO + "]{2}")


def consertar_utf8_lido_como_ansi(texto):
    """Desfaz "Ã§", "â€”" e afins: texto UTF-8 que foi lido como Windows-1252.

    Cada trecho suspeito só é trocado quando volta a ser UTF-8 válido;
    "SÃO PAULO" e palavras legítimas ficam intactas.
    """
    if not RE_EMBARALHADO.search(texto):
        return texto

    def troca(m):
        trecho = m.group(0)
        try:
            return trecho.encode("cp1252", "c1_volta").decode("utf-8").replace("\ufeff", "")
        except (UnicodeEncodeError, UnicodeDecodeError):
            return trecho

    return RE_EMBARALHADO.sub(troca, texto)
