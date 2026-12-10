# Tab S9 FE High-End Unlocker

Módulo experimental para LSPosed (JingMatrix, hoje chamado **Vector**) que faz o
One UI Home do Galaxy Tab S9 FE (SM-X510) receber `HighEnd` ao ler
`SEC_FLOATING_FEATURE_LAUNCHER_CONFIG_ANIMATION_TYPE`.

- Atua em memória, somente no processo `com.sec.android.app.launcher`.
- Não edita `floating_feature.xml`, partições nem kernel.
- Altera uma única chave. Todas as outras leituras passam intactas.

**Não há garantia de que as animações mudem.** Outras flags, o hardware ou
condições internas do Launcher podem decidir o resultado.

## Diagnostico de margens (versao 0.2.0)

A versao 0.2.0 tambem tenta observar
`com.honeyspace.ui.common.workspace.HomeMarginCalculator.getWorkspaceMargin(Context, boolean, boolean)`
no processo do One UI Home. O hook registra ate 12 resultados `Point(x, y)` e os
dois argumentos booleanos. Ele e somente de leitura: nao altera as margens nem
o comportamento do Launcher.

Procure no log por `HOOK INSTALADO: HomeMarginCalculator...` e `MARGIN DIAG`.
Se a classe ou o metodo nao estiverem disponiveis no classloader do Launcher,
o modulo registra a falha e mantem o hook HighEnd original ativo.

## Como funciona

| Item | Valor |
|---|---|
| Classe | `com.samsung.android.feature.SemFloatingFeature` |
| Método principal | `getString(String)` |
| Método extra (se existir) | `getString(String, String)`, mesma chave |
| API | Xposed legada (82), apenas para compilação |

Ao carregar, o módulo faz um **autoteste**: lê a chave uma vez e registra o valor
original e o devolvido. Linhas `AUTOTESTE` vêm do módulo; linhas `LAUNCHER LEU`
são leituras de verdade feitas pelo One UI Home.

## 1. Enviar para o GitHub (pelo tablet, com Termux)

Salve `TabS9FE-HighEnd-Unlocker.zip` na pasta Download. No Termux, um bloco por vez:

```sh
pkg update && pkg install -y git gh unzip
termux-setup-storage
```

```sh
gh auth login -h github.com -p https -w -s workflow
gh auth setup-git
```

O `-s workflow` é necessário: sem ele o GitHub recusa o envio do arquivo de build.

```sh
gh repo clone 0L30N4RD0/TabS9FE-HighEnd-Unlocker ~/highend
cd ~/highend
ls -A
```

Se `ls -A` mostrar algo além de `.git`, `README.md`, `LICENSE` ou `.gitignore`,
pare e confira antes: arquivos antigos podem conflitar com estes.

```sh
unzip -o ~/storage/downloads/TabS9FE-HighEnd-Unlocker.zip
git config user.name "0L30N4RD0"
git config user.email "0L30N4RD0@users.noreply.github.com"
git add -A
git commit -m "Primeira versao do modulo"
git push -u origin HEAD
```

## 2. Compilar

O envio para `main` ou `master` já inicia o build. No GitHub: aba **Actions** >
**Build APK**. Para repetir, use **Run workflow**.

Com o build verde, baixe o artifact `TabS9FE-HighEnd-Unlocker-debug` no fim da
página da execução (vem como ZIP; extraia o `app-debug.apk`). Ou pelo Termux:

```sh
cd ~/highend
gh run watch
gh run download -n TabS9FE-HighEnd-Unlocker-debug -D ~/storage/downloads/highend-apk
```

## 3. Instalar e ativar

1. Instale o `app-debug.apk`. Se o Samsung bloquear, é o **Bloqueador
   automático**; desligue só para instalar e religue depois.
2. Ative o KernelSU como de costume e confira se o LSPosed/Vector aparece ativo.
3. No gerenciador, em **Módulos**, abra *Tab S9 FE High-End Unlocker* e ative.
4. No escopo, marque **somente** o One UI Home (`com.sec.android.app.launcher`).
   Se não aparecer, habilite a exibição de apps do sistema. Não marque o
   Framework do Sistema.
5. Reinicie apenas o Launcher (não precisa reiniciar o tablet):

```sh
su -c 'logcat -c'
su -c 'am force-stop com.sec.android.app.launcher'
```

Toque no botão Início, abra a gaveta de apps e os apps recentes.

**Atualizando o APK:** cada execução do GitHub Actions assina o APK de debug com
uma chave nova. Para instalar uma compilação nova, desinstale a anterior, instale,
ative o módulo e confira o escopo de novo.

## 4. Ver os logs

```sh
su -c 'logcat -d -s TabS9FE-HighEnd'
```

Também aparecem no gerenciador, em **Logs** > módulos.

Exemplo do que se espera (ilustrativo, não é um log real):

```
Modulo 0.1.0 carregado em com.sec.android.app.launcher (...)
Classe encontrada: com.samsung.android.feature.SemFloatingFeature | classloader=...
HOOK INSTALADO: getString(String)
AUTOTESTE getString(String): original=LowEnd -> devolvido=HighEnd
AUTOTESTE OK: a leitura retornou HighEnd
LAUNCHER LEU a chave (1) getString(String): original=LowEnd -> devolvido=HighEnd
Chamado por: ...
```

Se uma leitura gerar duas linhas (uma por sobrecarga), uma chama a outra: o valor
verdadeiro é o `original=` da **primeira**.

| O que aparece | Significado | O que fazer |
|---|---|---|
| Nada | O módulo não foi carregado | Conferir KernelSU ativo, módulo ligado, escopo, e reiniciar o Launcher |
| `FALHA` | Classe ou hook não funcionou | Enviar todas as linhas do log |
| `AUTOTESTE OK`, sem `LAUNCHER LEU` | O hook funciona, mas nenhuma leitura do Launcher passou por ele | Ver abaixo |
| `LAUNCHER LEU ... devolvido=HighEnd` | Objetivo da fase 1 atingido | Observar as animações |

Sem `LAUNCHER LEU`: as causas possíveis são método embutido (inline) pelo
compilador do Android, leitura por outro caminho (outra classe ou código nativo)
ou valor obtido de um cache. Primeiro tente **Re-optimize** no One UI Home pelo
gerenciador, se a opção existir, e reinicie o Launcher. Se continuar igual, é
preciso analisar o APK do Launcher.

## 5. Reverter

- Desative o módulo no gerenciador e rode
  `su -c 'am force-stop com.sec.android.app.launcher'`; ou desinstale o APK.
- Se o Launcher entrar em loop de falhas: abra as Configurações pela engrenagem do
  painel de notificações e desinstale o módulo; ou reinicie o tablet. Como o seu
  KernelSU precisa de ativação manual, após o reinício o módulo não é carregado
  enquanto você não ativar o root.
- O módulo não grava nada. Não se sabe se o Launcher guarda o valor lido; **não
  limpe os dados do One UI Home** para testar isso, pois apaga o layout da tela
  inicial.

## Problemas de build

- `Could not find de.robv.android.xposed:api:82`: o repositório
  `https://api.xposed.info/` está fora do ar ou inacessível. Rode o workflow de
  novo mais tarde.
- Push recusado citando `workflow`: refaça o `gh auth login` com `-s workflow`.
