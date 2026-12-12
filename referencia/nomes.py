# Copyright (C) 2026 Lucas Antonio Ferreira de Oliveira
# SPDX-License-Identifier: GPL-3.0-or-later
"""Regras sobre nomes de arquivos e a conversão de textos para o latim 1.

- Conversão para o latim 1, a mesma para textos (texto_latin1 e
  converter_texto) e para nomes (corrige_latin1). Para cada caractere fora
  do latim 1, nesta ordem: o que está na tabela de transcrição vira o que a
  tabela diz; emoji ou bandeira vira o nome em português entre parênteses,
  " (rosto risonho) "; depois vem a forma de compatibilidade (o "fi" ligado
  vira fi), a letra sem o acento que o latim 1 não tem e a transliteração do
  unidecode (o russo Privet, o chinês Ni Hao). O que não tem equivalente
  vira espaço. Os espaços em volta do que foi trocado por nome,
  transliterado ou perdido ficam um só, e somem no começo e no fim da linha
  e ao lado de uma tabulação; os outros espaços do texto ficam como estão.
- Nos nomes, o que a conversão produz e o Windows não aceita em nome de
  arquivo ganha outra forma (os dois-pontos viram " -", as aspas viram
  apóstrofo); os espaços repetidos viram um só, e o nome não passa de 255
  caracteres.
- Nomes mal formados (com ` ´ ~ ^ /) e sua correção.
- Geração de nome único, acrescentando um número.

Os nomes dos emojis ficam no emojis.py (gerado pelo gerar_emojis.py); sem
ele, os emojis viram espaço, como os outros caracteres sem equivalente.
"""

import functools
import os
import re
import unicodedata

try:
    from unidecode import unidecode
except ImportError:  # a correção continua funcionando, só translitera menos
    unidecode = None

INVALIDOS = set('<>:"/\\|?*') | {chr(i) for i in range(32)}
MAL_FORMADOS = "`´~^/"
MAXIMO_NOME = 255   # o maior nome que o Windows aceita (sem a pasta)

# Caracteres que têm um equivalente direto dentro do latim 1, nos textos.
TRANSCRICAO_TEXTO = {
    # aspas e apóstrofos
    "\u2018": "'", "\u2019": "'", "\u201a": "'", "\u201b": "'", "\u2032": "'", "\u2035": "'",
    "\u201c": '"', "\u201d": '"', "\u201e": '"', "\u201f": '"', "\u2033": '"', "\u2036": "''",
    "\u2039": "<", "\u203a": ">",
    # traços, reticências e marcadores de lista
    "\u2010": "-", "\u2011": "-", "\u2012": "-", "\u2013": "-", "\u2014": "-", "\u2015": "-",
    "\u2212": "-", "\u2043": "-", "\u2026": "...",
    "\u2022": "-", "\u2023": "-", "\u2219": "-", "\u25cf": "-", "\u25aa": "-", "\u25e6": "-",
    # espaços
    "\u2002": " ", "\u2003": " ", "\u2004": " ", "\u2005": " ", "\u2006": " ", "\u2007": " ",
    "\u2008": " ", "\u2009": " ", "\u200a": " ", "\u202f": " ", "\u205f": " ", "\u3000": " ",
    # invisíveis
    "\u200b": "", "\u200c": "", "\u200d": "", "\u200e": "", "\u200f": "", "\u2060": "",
    "\ufeff": "",
    # símbolos
    "\u20ac": "EUR", "\u2122": "(TM)", "\u2116": "No", "\u2030": " por mil ",
    "\u2020": "+", "\u2021": "++", "\u203c": "!!", "\u2049": "!?",
    "\u2190": "<-", "\u2192": "->", "\u2194": "<->", "\u21d0": "<=", "\u21d2": "=>",
    "\u2264": "<=", "\u2265": ">=", "\u2260": "<>", "\u2248": "~",
    "\u221e": "infinito", "\u2713": "v", "\u2714": "v",
    # letras
    "\u0152": "OE", "\u0153": "oe", "\u0160": "S", "\u0161": "s", "\u017d": "Z", "\u017e": "z",
    "\u0178": "Y", "\u0192": "f", "\u02c6": "^", "\u02dc": "~",
}

# Nos nomes, o que a tabela dos textos daria e o Windows não aceita.
TRANSCRICAO_NOME = dict(TRANSCRICAO_TEXTO)
TRANSCRICAO_NOME.update({
    "\u201c": "'", "\u201d": "'", "\u201e": "'", "\u201f": "'", "\u2033": "''",
    "\u2039": "(", "\u203a": ")", "\u2049": "!",
    "\u2190": "-", "\u2192": "-", "\u2194": "-", "\u21d0": "-", "\u21d2": "-",
    "\u2264": "-", "\u2265": "-", "\u2260": "-",
})

# O que a conversão produz (forma de compatibilidade, transliteração, nome
# do emoji) e não pode ficar num nome de arquivo, nem os sinais que um nome
# bem formado não tem (` ´ ~ ^).
TROCA_NOME = str.maketrans({":": " -", '"': "'", "<": "(", ">": ")", "/": "-", "\\": "-",
                            "|": "-", "?": "", "*": "", "`": "", "´": "", "~": "",
                            "^": ""})

# Marcas provisórias (da área de uso privado, que nunca sai da conversão)
SUAVE = "\uf8fe"     # espaço que se junta aos vizinhos (em volta de um nome de emoji)
LETRA = "\uf8fd"     # o mesmo, entre letras transliteradas (some antes de pontuação)
PERDIDO = "\uf8ff"   # caractere sem equivalente
MARCAS = SUAVE + LETRA + PERDIDO
RE_SO_LETRA = re.compile("(?<![ \uf8fd-\uf8ff])\uf8fd+(?![ \uf8fd-\uf8ff])")
RE_JUNTAR = re.compile("[ \uf8fd-\uf8ff]*[\uf8fd-\uf8ff][ \uf8fd-\uf8ff]*")
RE_CONVERTER = re.compile("[#*0-9](?=\ufe0f?\u20e3)|[^\\x00-\\xff]")
FIM_DE_LINHA = "\n\r\t"
SELETORES = "\ufe0e\ufe0f"


def _ignorado(c):
    """Seletores de variação e marcas de etiqueta: somem sem deixar nada."""
    o = ord(c)
    return 0xFE00 <= o <= 0xFE0F or 0xE0000 <= o <= 0xE007F or 0xE0100 <= o <= 0xE01EF


def _limpa(texto):
    return "".join(c for c in texto if c not in INVALIDOS)


def _para_nome(texto):
    return _limpa(texto.translate(TROCA_NOME))


def tem_fora_latin1(nome):
    return any(ord(c) > 255 for c in nome)


def _so_latin1(texto):
    return all(ord(c) < 256 for c in texto)


# ------------------------------------------------------------------
#                              emojis
# ------------------------------------------------------------------

_tabela_emojis = None


def _emojis():
    """(nomes, maior sequência, primeiros caracteres); vazio sem o emojis.py."""
    global _tabela_emojis
    if _tabela_emojis is None:
        try:
            import emojis
            nomes = emojis.NOMES
        except ImportError:
            nomes = {}
        maior = max((len(k) for k in nomes), default=0)
        _tabela_emojis = (nomes, maior, {k[0] for k in nomes})
    return _tabela_emojis


def _emoji_em(texto, i, tabela):
    """(fim, nome) do maior emoji que começa em i, ou None. Os seletores de
    variação do meio e do fim ficam dentro do emoji. Um caractere sozinho que
    a tabela de transcrição conhece fica com a tabela (o sinal de marca
    registrada vira (TM), não o nome do emoji)."""
    nomes, maior, primeiros = _emojis()
    if texto[i] not in primeiros:
        return None
    chave = ""
    achado = None
    j = i
    n = len(texto)
    while j < n and len(chave) < maior:
        c = texto[j]
        j += 1
        if c in SELETORES:
            continue
        chave += c
        nome = nomes.get(chave)
        if nome is not None:
            achado = (j, nome, len(chave))
    if achado is None:
        return None
    fim, nome, tamanho = achado
    if tamanho == 1 and texto[i] in tabela:
        return None
    while fim < n and texto[fim] in SELETORES:
        fim += 1
    return fim, nome


# ------------------------------------------------------------------
#                    conversão caractere a caractere
# ------------------------------------------------------------------

def _suave(texto, marca=SUAVE):
    """Os espaços da ponta viram a marca de espaço que se junta aos vizinhos."""
    miolo = texto.strip(" ")
    if not miolo:
        return marca
    return ((marca if texto[0] == " " else "") + miolo
            + (marca if texto[-1] == " " else ""))


@functools.lru_cache(maxsize=8192)
def _caractere(c, nome):
    """(troca, perdidos) de um caractere fora do latim 1."""
    tabela = TRANSCRICAO_NOME if nome else TRANSCRICAO_TEXTO
    ajusta = _para_nome if nome else (lambda t: t)

    def pronto(troca):
        """Nos nomes, o que sobrou proibido sai; se não sobrar nada, é perdido."""
        if not troca:
            return troca, 0
        feito = ajusta(troca)
        if not feito.strip(" "):
            return PERDIDO, 0 if nome else 1
        if feito != feito.strip(" "):
            return _suave(feito), 0     # " por mil": o espaço se junta aos vizinhos
        return feito, 0

    if c in tabela:
        troca = tabela[c]
        if troca.strip(" ") or not troca:
            return pronto(troca)
        return troca, 0                 # espaços de largura especial: um espaço comum
    if _ignorado(c):
        return "", 0
    # forma de compatibilidade (ligaduras, expoentes, letras largas), com a
    # tabela aplicada nela
    compat = "".join(tabela.get(x, x) for x in unicodedata.normalize("NFKC", c))
    if compat and compat != c and _so_latin1(compat):
        if compat.strip(" "):
            return pronto(compat)
        return compat, 0
    # a letra sem os acentos que o latim 1 não tem
    for forma in ("NFD", "NFKD"):
        base = "".join(x for x in unicodedata.normalize(forma, c) if not unicodedata.combining(x))
        if base.strip() and _so_latin1(base):
            return pronto(base)
    # acento solto, que sobrou de uma letra já escrita
    if unicodedata.combining(c):
        return "", 1
    # transliteração (alfabetos, ideogramas)
    if unidecode is not None:
        t = unidecode(c)
        if t and "[?]" not in t and _so_latin1(t):
            t = ajusta(t)
            if t.strip(" "):
                return _suave(t, LETRA), 0
    return PERDIDO, 1


def _vizinhos(texto, m):
    antes = texto[m.start() - 1] if m.start() > 0 else "\n"
    depois = texto[m.end()] if m.end() < len(texto) else "\n"
    return antes, depois


def _junta_letras(texto, m):
    """Entre letras transliteradas, um espaço; antes de pontuação, nada."""
    antes, depois = _vizinhos(texto, m)
    if antes in FIM_DE_LINHA or depois in FIM_DE_LINHA:
        return ""
    if unicodedata.category(antes) in ("Ps", "Pi"):
        return ""
    cat = unicodedata.category(depois)
    if cat[0] == "P" and cat not in ("Ps", "Pi", "Pd"):
        return ""
    return " "


def _junta(texto, m):
    antes, depois = _vizinhos(texto, m)
    return "" if antes in FIM_DE_LINHA or depois in FIM_DE_LINHA else " "


def _converter(texto, nome=False, emojis=True):
    """(texto convertido, quantos caracteres se perderam)."""
    texto = unicodedata.normalize("NFC", texto)
    texto = texto.replace("\u00ad", "").replace("\u00a0", " ")
    if not RE_CONVERTER.search(texto):
        return texto, 0
    tabela = TRANSCRICAO_NOME if nome else TRANSCRICAO_TEXTO
    saida = []
    perdidos = 0
    i = 0
    while True:
        m = RE_CONVERTER.search(texto, i)
        if m is None:
            break
        j = m.start()
        saida.append(texto[i:j])
        achado = _emoji_em(texto, j, tabela) if emojis else None
        if achado is not None:
            fim, nome_emoji = achado
            if nome:
                nome_emoji = _para_nome(nome_emoji)
            saida.append(SUAVE + "(" + nome_emoji + ")" + SUAVE)
            i = fim
            continue
        c = texto[j]
        if ord(c) < 256:          # algarismo de um emoji de tecla desconhecido
            saida.append(c)
        else:
            troca, p = _caractere(c, nome)
            saida.append(troca)
            perdidos += p
        i = j + 1
    saida.append(texto[i:])
    resultado = "".join(saida)
    resultado = RE_SO_LETRA.sub(lambda m: _junta_letras(resultado, m), resultado)
    return RE_JUNTAR.sub(lambda m: _junta(resultado, m), resultado), perdidos


def converter_texto(texto, emojis=True):
    """(texto só com caracteres do latim 1, quantos caracteres se perderam).

    Os espaços que já estavam no texto ficam como estão, menos os que
    encostam no que foi trocado por nome, transliterado ou perdido."""
    return _converter(texto, emojis=emojis)


def texto_latin1(texto, emojis=True):
    """Conteúdo de um texto convertido para o latim 1.

    Também tira o hífen invisível (U+00AD) e troca o espaço fixo (U+00A0)
    por espaço comum.
    """
    return _converter(texto, emojis=emojis)[0]


def corrige_latin1(nome):
    """Devolve o nome só com caracteres do latim 1 e aceito pelo Windows."""
    nome = unicodedata.normalize("NFC", nome)
    if not tem_fora_latin1(nome):
        return nome
    base, ext = os.path.splitext(nome)

    def converte(texto):
        t = _converter(texto, nome=True)[0]
        return re.sub(r" {2,}", " ", t).strip()

    base = converte(base).rstrip(". ") or "sem nome"
    ext = converte(ext)
    if ext in (".", ""):
        ext = ""
    if len(base) + len(ext) > MAXIMO_NOME:
        base = base[:MAXIMO_NOME - len(ext)].rstrip(". ") or "sem nome"
    return base + ext


def nome_mal_formado(nome):
    return any(c in nome for c in MAL_FORMADOS)


RE_SINAIS = re.compile(" *[`´~^]+ *")


def acerta_nome(nome):
    """Remove ` ´ ~ ^ e troca / por -. Os espaços em volta do sinal tirado
    ficam um só (nenhum, no começo e no fim do nome); o que ficar sem nome
    antes da extensão vira "sem nome"."""
    s = nome.replace("/", "-")
    base, ext = os.path.splitext(s)

    def tira(m):
        if m.start() == 0 or m.end() == len(base):
            return ""
        return " " if " " in m.group(0) else ""

    base = RE_SINAIS.sub(tira, base)
    ext = "".join(c for c in ext if c not in "`´~^")
    if ext == ".":
        ext = ""
    if not base.strip(" ."):
        base = "sem nome"
    return base + ext


def precisa_corrigir(nome):
    """Nome com caractere fora do latim 1 ou com ` ´ ~ ^."""
    return tem_fora_latin1(nome) or nome_mal_formado(nome)


def corrige(nome):
    """Corrige os dois problemas: latim 1 primeiro, depois ` ´ ~ ^."""
    return acerta_nome(corrige_latin1(nome))


def nome_invalido(nome):
    return (not nome.strip()) or any(c in INVALIDOS for c in nome) or nome in (".", "..")


def nome_unico(diretorio, nome):
    """Se o nome já existe no diretório, acrescenta (2), (3)..."""
    if not os.path.exists(os.path.join(diretorio, nome)):
        return nome
    base, ext = os.path.splitext(nome)
    if os.path.isdir(os.path.join(diretorio, nome)):
        base, ext = nome, ""
    n = 2
    while True:
        candidato = f"{base} ({n}){ext}"
        if not os.path.exists(os.path.join(diretorio, candidato)):
            return candidato
        n += 1
