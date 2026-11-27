# MCBrowser — NeoForge 1.21.1

Port do MCBrowser para o ambiente FutureMC:

Este projeto é um fork experimental do MCBrowser e pode conter bugs.

- Minecraft 1.21.1
- NeoForge 21.1.266
- Java 21
- Rinku NeoForge 3.0.4-1.21.1 (obrigatório, somente no cliente)

O arquivo produzido é `build/libs/fmc-browser-1.0.0-neoforge-1.21.1.jar`. Instale-o no diretório `mods` de cada cliente, ao lado de `rinku-neoforge-3.0.4-1.21.1.jar`. Não instale nenhum dos dois no servidor.

## Uso

- `/browser` ou `/br` abre o navegador.
- `/browser url <endereço>` abre o endereço em uma nova aba.
- `/browser close` fecha as abas em memória.
- `/wiki` abre a Minecraft Wiki.

O navegador aparece em janelas sobre o jogo. Arraste a barra superior para mover uma janela e o puxador no canto inferior direito para redimensioná-la. O `+` na barra superior abre outra janela; o `+` na faixa de abas ou `Ctrl+T` abre uma aba na janela ativa. `Ctrl+Tab` abre o navegador ou alterna entre janelas abertas; o atalho pode ser alterado nos controles do Minecraft. `Ctrl+Page Up/Down` ou a roda do mouse sobre a faixa alterna entre abas. O `×` de cada aba fecha apenas a aba; o `×` da janela fecha suas abas. `Esc` fecha o overlay mantendo as janelas abertas em memória.

Na barra de endereço, clique e arraste para selecionar texto; duplo clique seleciona uma palavra. Use Enter ou o botão à direita para navegar. O botão junto ao `×` maximiza ou restaura a janela. Quando o Chromium relata uma falha de rede na página principal, uma tela de erro exibe o código e permite tentar novamente.

Links HTTP(S) clicados no chat abrem na última aba ativa; se não houver nenhuma, uma nova janela é criada. As opções de links e confirmação do Minecraft são respeitadas. O botão `Externo` abre a página atual no navegador do sistema, útil quando um site não aceita o Chromium integrado ou exige verificações incompatíveis.

As opções do cliente ficam em `config/fmcbrowser-client.toml`; não requer Cloth Config nem Fabric API. Por segurança, downloads, persistência de cookies e abertura de aplicativos externos vêm desativados. Mensagens do servidor podem usar a inserção `open-prompt` em links para exibir a confirmação.

## Compilar

O projeto já contém as dependências de compilação do Rinku. Com Java 21 configurado:

```powershell
./gradlew.bat build
```

O Rinku não é embutido no JAR final; mantenha a dependência como um mod separado para que as atualizações de Chromium continuem independentes.
