# Icon Studio

Editor Android nativo para desenhar e preparar ícones de aplicações, com uma interface otimizada para telemóveis.

## Ferramentas de desenho

- Traço livre e borracha com apagamento real.
- Linha, retângulo e círculo, com preenchimento opcional.
- Curvas suavizadas com ferramenta de nós para ajustar pontos.
- Texto vetorial, cores, espessura, gradientes lineares e grelha de alinhamento.
- Zoom no canvas quadrado de desenho.
- Seleção, reposicionamento, duplicação e remoção de elementos.
- Camadas: criar, selecionar, ocultar, renomear, reordenar e eliminar.
- Desfazer e refazer.

## Importação e projetos

- Importação de PNG/JPEG e SVG. Os SVG importados são rasterizados para o canvas; o texto criado no editor continua a ser exportado como texto vetorial.
- Gravação rápida local no dispositivo.
- Abrir e guardar ficheiros de projeto `.iconstudio`, com camadas, elementos, texto e imagens incorporadas.

## Exportação

- PNG 1024 × 1024, com fundo branco ou transparente.
- SVG vetorial, com paths, formas, texto e imagens incorporadas.
- PDF e ICO.
- ZIP de pacote Android com ícones legacy por densidade, foreground/background adaptativo e imagem de 512 × 512 para a loja.
- Filtros na exportação: original, escala de cinzentos, sépia e inversão.

Os ficheiros exportados são guardados em `Pictures/IconStudio` ou `Documents/IconStudio`, de acordo com o formato. Em versões antigas do Android, são guardados na pasta privada de Downloads da aplicação.

## Construção

Requer JDK 17 e Gradle 8.9 ou compatível com Android Gradle Plugin 8.7.3.

```bash
gradle assembleDebug assembleRelease bundleRelease
```

Os artefactos ficam em `app/build/outputs/`. O GitHub Actions compila APK Debug, APK Release não assinado e AAB Release.

## Limitações conhecidas

- A importação SVG é convertida para bitmap; não mantém os nós SVG originais editáveis.
- Os filtros são aplicados na exportação, não como pré-visualização ao vivo do canvas.
- O pacote Android gera os recursos padrão do launcher; nomes, cores e configurações de integração podem precisar de ajustes no projeto Android de destino.
- A assinatura do APK Release ainda depende de credenciais configuradas de forma segura no GitHub Actions.
