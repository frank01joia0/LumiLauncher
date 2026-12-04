# LumiLauncher

Um launcher Android minimalista com o jeitão do Windows Phone: letras finas, uma cor de realce que você escolhe e nada piscando pra chamar sua atenção.

*A minimalist Android launcher inspired by Windows Phone's Metro design.*

▶ [Vídeo de demonstração](demo/lumilauncher-demo.mp4), gravado do preview com dados de exemplo.

## O que tem

- **Tela inicial** com relógio e seus apps favoritos em texto, com contador de ligações perdidas e mensagens.
- **Gaveta de apps** com busca, letras que pulam pra uma grade de A a Z e ícones que seguem a cor de realce.
- **Telefone, mensagens e notas embutidos**, no mesmo estilo. Funcionam só com permissões ou, se você quiser, como app padrão de telefone e SMS (com tela de chamada própria).
- **Animações do Windows Phone**: turnstile, feather, pivôs deslizando e o "tilt" ao tocar.
- **20 cores de realce** do Windows Phone ou qualquer cor sua.
- **Papel de parede** opcional, com um véu escuro pra manter o texto legível.
- **Sons do discador e vibração** que respeitam o modo silencioso e o vibrar.
- **Introdução** na primeira abertura, que pode ser vista de novo depois.

Em andamento: um teclado no mesmo estilo (`teclado.html`, por enquanto só o preview) com corretor, emoji e português, inglês e espanhol.

## Instalar

Baixe o APK em [Releases](../../releases) e instale. Na primeira abertura a introdução pergunta se o LumiLauncher deve ser a tela inicial e, se você quiser, o app de telefone e SMS.

Android 8.0 ou mais novo.

## Ver no navegador

Abra `launcher.html` (launcher), `call.html` (tela de chamada) ou `teclado.html` (teclado) no navegador. Sem o Android por trás, eles usam dados de exemplo.

## Compilar

Não usa Gradle: só as ferramentas do Android SDK (build-tools 34, platform 34) e um JDK.

```bash
android/build.sh
```

Gera `LumiLauncher.apk` na raiz, assinado com a chave de depuração do Android.

O app é uma WebView carregando `launcher.html`, com uma ponte Java (`android/src/com/lumilauncher/MainActivity.java`) pra lista de apps, ícones, contatos, chamadas, SMS e papel de parede.

## Créditos

- Fonte [Selawik](https://github.com/microsoft/Selawik) da Microsoft, sob a SIL Open Font License (`fonts/OFL.txt`).
- Listas de palavras do teclado: [FrequencyWords](https://github.com/hermitdave/FrequencyWords) de Hermit Dave, CC-BY-SA 4.0 (`teclado/dados/CREDITOS.txt`).
- Emoji: dados do Unicode 16.0.

Windows Phone é marca da Microsoft. Este projeto não tem ligação com a Microsoft.

## Licença

Copyright (C) 2026 frank01joia0 e colaboradores do LumiLauncher.

Este programa é software livre: você pode redistribuí-lo e/ou modificá-lo sob os termos da **GNU General Public License**, versão 3 ou (a seu critério) qualquer versão posterior, publicada pela Free Software Foundation (`GPL-3.0-or-later`). Ele é distribuído na esperança de ser útil, mas SEM NENHUMA GARANTIA. Veja o texto completo em [`LICENSE`](LICENSE).

Fontes e listas de palavras seguem as licenças delas, citadas acima. A primeira versão publicada (commit `c17aa07`) saiu sob a licença MIT.
