# Copyright (C) 2026 Lucas Antonio Ferreira de Oliveira
# SPDX-License-Identifier: GPL-3.0-or-later
"""Verificação ortográfica com os dicionários do Dosvox (porte do DVDIC.PAS).

Usada pelos três programas (arquivos, editor e bobina): cada programa
carrega o dicionário uma vez, antes da primeira janela, se a verificação
estiver ligada (a opção ortografia do [geral] do arquivos.ini, que o F11 de
qualquer um deles liga e desliga para os três).

Arquivos (em Windows-1252), na pasta do programa (c:\\arquivos):
  diciona.dic  linhas "prefixo sufixo1 sufixo2 ..."; "=" é o próprio prefixo
  diciona.suf  seções [chave] seguidas dos sufixos da chave
  diciona.exc  palavras que não existem (sem diferenciar maiúsculas)
  diciona.nom  nomes, sempre certos (diferenciando maiúsculas)
  diciona.sug  linhas "original=troca", usadas para sugerir alternativas
Linhas começadas por * são comentários.

Palavra com maiúscula no meio ("iPhone", "AutoCAD", "CaSa") só está certa
se estiver no diciona.nom, escrita igualzinho; o diciona.dic não vale para
ela. Não contam como "no meio": a primeira letra, a letra logo depois de
hífen ou apóstrofo ("Grã-Bretanha", "D'Ávila") e as palavras todas em
maiúsculas ("BRASIL").
"""

import os

ARQUIVOS = ("diciona.dic", "diciona.suf", "diciona.exc", "diciona.nom", "diciona.sug")

VOGAIS = set("AEIOUaeiouÁÉÍÓÚáéíóúÂÊÔâêôÀàÃÕãõüÜèìòùîûÈÌÒÙÎÛ-'")
CONSOANTES = set("bcdfghjklmnpqrstvwxyzçñBCDFGHJKLMNPQRSTVWXYZÇÑ")
ALFABETO = VOGAIS | CONSOANTES


class SemDicionario(Exception):
    pass


def _linhas(caminho):
    with open(caminho, "rb") as f:
        dados = f.read()
    return dados.decode("cp1252", "c1_tolerante").splitlines()


def maiusc_ansi(s):
    """Maiúsculas como o maiuscAnsi do Dosvox (a..z e os acentuados do latim 1)."""
    saida = []
    for c in s:
        if "a" <= c <= "z":
            saida.append(c.upper())
        elif "à" <= c <= "þ" and c != "÷":
            saida.append(chr(ord(c) - 0x20))
        else:
            saida.append(c)
    return "".join(saida)


def maiuscula_no_meio(palavra):
    """Tem letra maiúscula depois de outra letra, sem ser toda em maiúsculas?"""
    if not any(c.islower() for c in palavra):
        return False
    for i in range(1, len(palavra)):
        if palavra[i].isupper() and palavra[i - 1] not in "-'":
            return True
    return False


class Dicionario:
    def __init__(self, pasta):
        self.pasta = pasta
        self.sufixos = {}
        self.dic = {}
        self.inexistentes = set()
        self.nomes = set()
        self.sugestoes = []
        self.ignoradas = set()
        self._cache = {}
        self.carregar()

    def caminho(self, nome):
        return os.path.join(self.pasta, nome)

    def carregar(self):
        faltam = [n for n in ARQUIVOS if not os.path.isfile(self.caminho(n))]
        if faltam:
            raise SemDicionario("Faltam na pasta " + self.pasta + ":\n" + ", ".join(faltam))
        self._cache = {}

        sufixos, chave, lista = {}, None, None
        for s in _linhas(self.caminho("diciona.suf")):
            s = s.strip()
            if not s or s[0] == "*":
                continue
            if s[0] == "[":
                if chave is not None:
                    sufixos[chave] = lista
                chave = s[1:]
                if chave.endswith("]"):
                    chave = chave[:-1]
                chave = chave.strip().lower()
                lista = []
            elif lista is not None:
                lista.append(s)
        if chave is not None:
            sufixos[chave] = lista
        self.sufixos = sufixos

        dic = {}
        for s in _linhas(self.caminho("diciona.dic")):
            s = s.strip()
            if not s or s[0] == "*":
                continue
            p = s.find(" ")
            if p < 0:
                prefixo, resto = s, "="
            else:
                prefixo, resto = s[:p], s[p + 1:].strip()
            dic.setdefault(prefixo.lower(), []).append((prefixo, resto))
        self.dic = dic

        self.inexistentes = {s.strip().lower() for s in _linhas(self.caminho("diciona.exc"))
                             if s.strip() and s.strip()[0] != "*"}
        self.nomes = {s.strip() for s in _linhas(self.caminho("diciona.nom"))
                      if s.strip() and s.strip()[0] != "*"}

        sug = []
        for s in _linhas(self.caminho("diciona.sug")):
            if not s:
                continue
            p = s.find("=")
            if p < 1:
                raise SemDicionario(f"Linha errada no arquivo diciona.sug: {s}")
            sug.append((s[:p].strip(), s[p + 1:].strip()))
        self.sugestoes = sug

    # ------------------------------------------------------------
    def _palavras_da_entrada(self, prefixo, resto):
        for suf in resto.split():
            if suf == "=":
                yield prefixo
            else:
                for s in self.sufixos.get(suf.lower(), ()):
                    yield prefixo + s

    def procura(self, palavra):
        """A palavra existe no dicionário? (procuraDic)"""
        r = self._cache.get(palavra)
        if r is not None:
            return r
        r = self._procura(palavra)
        if len(self._cache) > 200000:
            self._cache.clear()
        self._cache[palavra] = r
        return r

    def _procura(self, palavra):
        if palavra in self.nomes:
            return True
        if maiuscula_no_meio(palavra):
            return False    # só vale o diciona.nom, mesmo que exista no diciona.dic
        baixa = palavra.lower()
        if baixa in self.inexistentes:
            return False
        for n in range(len(palavra), 0, -1):
            entradas = self.dic.get(baixa[:n])
            if not entradas:
                continue
            for prefixo, resto in entradas:
                for p in self._palavras_da_entrada(prefixo, resto):
                    if p.lower() == baixa:
                        return True
        return False

    def certa(self, palavra):
        return palavra in self.ignoradas or self.procura(palavra)

    def alternativas(self, s):
        """As sugestões do Dosvox (geraAlternativasDic), sem repetir."""
        lista = []

        def poe(x):
            if x not in lista:
                lista.append(x)

        if not self.procura(s):
            chute = maiusc_ansi(s)
            if self.procura(chute):
                poe(chute)
        else:
            poe(s)
        if s and s[0] in VOGAIS:
            chute = maiusc_ansi(s)[0] + s[1:]
            if self.procura(chute):
                poe(chute)
            chute = "h" + s
            if self.procura(chute):
                poe(chute)
        for i in range(len(s)):
            prefixo, pesquisa = s[:i], s[i:]
            for orig, troca in self.sugestoes:
                if orig and pesquisa.startswith(orig):
                    chute = prefixo + troca + pesquisa[len(orig):]
                    if self.procura(chute):
                        poe(chute)
        return lista

    def adicionar(self, palavra):
        """Acrescenta a palavra no fim do diciona.nom."""
        caminho = self.caminho("diciona.nom")
        with open(caminho, "rb") as f:
            dados = f.read()
        novo = b"" if not dados or dados.endswith((b"\n", b"\r")) else b"\r\n"
        novo += palavra.encode("cp1252", "replace") + b"\r\n"
        with open(caminho, "ab") as f:
            f.write(novo)
        self.nomes.add(palavra)
        self._cache.pop(palavra, None)


# ------------------------------------------------------------------
#                    palavras dentro de uma linha
# ------------------------------------------------------------------

def palavras_da_linha(s):
    """[(início, fim, palavra)] como o Edivox separa: letras do alfabeto do
    dicionário, com hífen ou apóstrofo no meio quando seguidos de letra."""
    saida = []
    i, n = 0, len(s)
    while i < n:
        while i < n and s[i] not in ALFABETO:
            i += 1
        if i >= n:
            break
        ini = i
        while True:
            while i < n and s[i] in ALFABETO and s[i] not in "-'":
                i += 1
            if i < n - 1 and s[i] in "-'" and s[i + 1] in ALFABETO and s[i + 1] not in "-'":
                i += 1
                continue
            break
        if i == ini:   # hífen ou apóstrofo solto
            i += 1
            continue
        saida.append((ini, i, s[ini:i]))
    return saida


def palavra_em(s, col):
    """A palavra que contém a coluna col, ou None."""
    for ini, fim, p in palavras_da_linha(s):
        if ini <= col < fim:
            return ini, fim, p
        if ini > col:
            break
    return None


def palavra_antes(s, col):
    """A palavra que termina em col (o cursor logo depois dela), ou None."""
    for ini, fim, p in palavras_da_linha(s[:col]):
        if fim == col:
            return ini, fim, p
    return None


# ------------------------------------------------------------------
#     os comandos de ortografia, sem janela (editor, campos, tl)
# ------------------------------------------------------------------

def sai_da_palavra(s, col, para_tras):
    """A coluna fora da palavra em que o cursor está: para frente, depois do
    fim dela; para trás, no começo dela (a palavra fica de fora da busca)."""
    if not para_tras:
        while col < len(s) and s[col] in ALFABETO:
            col += 1
    else:
        while 0 < col < len(s) and s[col] in ALFABETO and s[col - 1] in ALFABETO:
            col -= 1
    return col


def errada_na_linha(s, col, para_tras, certa):
    """(início, fim, palavra) da primeira palavra errada da linha s depois da
    coluna col (para trás, antes dela), ou None. certa(palavra) decide."""
    palavras = palavras_da_linha(s)
    if not para_tras:
        candidatas = (p for p in palavras if col is None or p[0] >= col)
    else:
        candidatas = (p for p in reversed(palavras) if col is None or p[1] <= col)
    for ini, fim, pal in candidatas:
        if not certa(pal):
            return ini, fim, pal
    return None


def palavra_das_sugestoes(s, col):
    """(início, fim, palavra) da palavra do Ctrl+W: a do cursor, ou a que
    acaba logo antes dele (pulando os espaços); None se não há."""
    while col > 0 and s[col - 1] == " ":
        col -= 1
    while col < len(s) and s[col] in ALFABETO:
        col += 1
    return palavra_antes(s, col)


def palavra_terminada(s, col):
    """Depois de digitar em col um caractere que não é letra: a palavra que
    ele terminou, ou None."""
    return palavra_antes(s, col - 1) if col > 0 else None


def escolher_sugestao(palavra, escolher, avisar):
    """Ctrl+W: as alternativas da palavra, mais "Ignorar tudo" e "Adicionar
    ao dicionário". escolher(titulo, itens) devolve o índice escolhido (ou
    None, ou negativo); avisar(texto) fala. Devolve a alternativa escolhida
    para trocar, ou None (desistiu, ignorou ou adicionou)."""
    d = dicionario()
    if d is None:
        return None
    alternativas = d.alternativas(palavra)
    itens = alternativas + ["Ignorar tudo", "Adicionar ao dicionário"]
    i = escolher("", itens)   # sem título: o NVDA lê só as alternativas
    if not isinstance(i, int) or i < 0:
        return None
    if i == len(alternativas):
        d.ignoradas.add(palavra)
        return None
    if i == len(alternativas) + 1:
        try:
            d.adicionar(palavra)
        except OSError as e:
            avisar(str(e))
            return None
        avisar("Palavra adicionada")
        return None
    return alternativas[i]


# ------------------------------------------------------------------
#        o dicionário do programa (um só, para todas as janelas)
# ------------------------------------------------------------------

SOM_PADRAO = r"C:\Program Files\NVDA\waves\textError.wav"
som = SOM_PADRAO        # som da palavra errada (a chave som do [geral] do arquivos.ini)
ligada = False          # a verificação está ligada neste programa
pasta = None            # pasta dos arquivos diciona
erro_carga = None       # por que o dicionário não carregou
_dicionario = None


def iniciar(pasta_dicionario, ligar):
    """Antes da primeira janela: guarda a pasta e, com a verificação
    ligada, carrega o dicionário (a janela só aparece depois)."""
    global pasta, ligada
    pasta = pasta_dicionario
    ligada = bool(ligar)
    if ligada:
        carregar()


def carregar(recarregar=False):
    """O dicionário do programa, carregado agora se preciso. None se não
    deu (o motivo fica em erro_carga)."""
    global _dicionario, erro_carga
    if _dicionario is not None and not recarregar:
        return _dicionario
    try:
        if _dicionario is not None:
            ignoradas = _dicionario.ignoradas
            _dicionario.carregar()
            _dicionario.ignoradas = ignoradas
        else:
            _dicionario = Dicionario(pasta)
        erro_carga = None
    except (OSError, SemDicionario) as e:
        _dicionario = None
        erro_carga = str(e)
    return _dicionario


def dicionario():
    """O dicionário já carregado, ou None (nunca carrega)."""
    return _dicionario


def ativa():
    """A verificação está ligada e o dicionário está carregado."""
    return ligada and _dicionario is not None


def certa(palavra):
    """Com a verificação desligada (ou sem dicionário), toda palavra é certa."""
    return not ativa() or _dicionario.certa(palavra)
