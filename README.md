# BrailleBrasil

Teclado braille em português para Android, para usar com o leitor de tela (TalkBack,
Jieshuo ou outro). Escreve segundo a Grafia Braille para a Língua Portuguesa, com
verificação ortográfica pelo dicionário do Dosvox. Derivado do Soft Braille Keyboard.

## Instalar

Baixe o instalador na seção Releases
(<https://github.com/lucasantoniocwb/braillebrasil/releases>). Requer Android 16 ou
mais novo.

Depois de instalar, abra o aplicativo: a tela dele explica como ativar o teclado e o
serviço de acessibilidade, e descreve todos os gestos.

## Enviar

O teclado envia por um gesto próprio: deslizar dois dedos juntos para cima, duas vezes
depressa. O gesto usa a ação que o próprio campo oferece (enviar, ir, pesquisar ou
concluir) e não faz nada em campos que não têm essa ação.

Nenhuma tecla envia. As teclas digitam só letras, algarismos, pontuação, espaço e
apagar; a quebra de linha nunca envia, e em campo de uma linha vira espaço. Todo o
envio fica num único arquivo, `Envio.java`, e a compilação falha se outro arquivo do
código tentar enviar.

## Pastas

- `nucleo/`: a parte em Java puro, que roda e é testada fora do Android: o tradutor da
  Grafia Braille, o verificador ortográfico, o dicionário e a conversão para o
  Latin-1.
- `app/`: o aplicativo: o teclado, o serviço de acessibilidade, a voz e a tela.
- `dicionario/`: os arquivos do dicionário do Dosvox, sem modificação. O dicionário
  usado pelo aplicativo é gerado deles a cada compilação.
- `referencia/`: os programas em Python dos quais o verificador e a conversão para o
  Latin-1 foram portados.

## Compilar

Precisa do JDK 17 ou mais novo e do SDK do Android com a plataforma 36. Informe onde
está o SDK pela variável `ANDROID_HOME` ou num arquivo `local.properties` com a linha
`sdk.dir=/caminho/do/sdk`. Depois rode:

    ./gradlew :nucleo:test assembleRelease

O instalador sai em `app/build/outputs/apk/release/`.

## Licença

Copyright (C) 2026 Lucas Antonio Ferreira de Oliveira.

O BrailleBrasil é software livre: você pode redistribuí-lo e modificá-lo nos termos da
GNU General Public License, publicada pela Free Software Foundation, na versão 3 da
licença ou, a seu critério, em qualquer versão posterior. O texto completo está no
arquivo `COPYING`.

Este programa é distribuído na esperança de que seja útil, mas SEM NENHUMA GARANTIA,
nem mesmo a garantia implícita de COMERCIABILIDADE ou de ADEQUAÇÃO A UM PROPÓSITO
ESPECÍFICO.

Partes vêm do Soft Braille Keyboard, sob a Apache License, versão 2.0
(`LICENSE-APACHE-2.0` e `AUTHORS-SoftBrailleKeyboard`). Os créditos completos, inclusive
os do Dosvox e do NVDA, estão em `CREDITOS.md`. Os arquivos `gradlew`, `gradlew.bat` e
`gradle/wrapper/` são do Gradle, também sob a Apache License, versão 2.0.
