# Bitwig Production Tools

Bitwig Studio で音色を探す、録音を MIDI に変換する、Synthesizer V にノートを送るといった制作作業を支援するツール集です。

## 目的別ガイド

| やりたいこと | 最初に読むページ | 関連する手順 |
| --- | --- | --- |
| プリセットやサンプルを探す | [検索と試聴の始め方](#音色を探して試聴する) | [プリセットの推薦](bitwig-mcp/README.md#ジャンルと役割によるプリセット推薦)・[サンプルの絞り込み](bitwig-mcp/tools/SAMPLE_SEARCH.md#利用例) |
| 候補を聴き比べて Bitwig に挿入する | [X-TOUCH MINI Companion](X-TOUCH%20MINI%20Companion/README.md) | [プリセットの適用](X-TOUCH%20MINI%20Companion/README.md#選んだプリセットを-bitwig-へ反映)・[サンプルの挿入とドラッグ](X-TOUCH%20MINI%20Companion/SAMPLE_INSERT.md) |
| 実機のノブやボタンで Bitwig を操作する | [X-TOUCH MINI の導入](x-touch-mini/README.md#インストール) | [操作一覧](x-touch-mini/README.md#操作一覧) |
| クリップやデバイスの操作を自動化する | [Bitwig MCP](bitwig-mcp/README.md) | [API 一覧](bitwig-mcp/README.md#実装済み-api)・[MIDI ノート編集](bitwig-mcp/README.md#アレンジャーの-midi-ノート編集) |
| 音声を MIDI に変換する | [手元の WAV を NeuralNote CLI で採譜](neuralnote-cli/README.md) | [Bitwig のトラックを区間指定で採譜](bitwig-mcp/README.md#トラックを区間指定で採譜) |
| Synthesizer V Studio 2 Pro に MIDI を送る | [MIDI コピー](midi-copy/README.md) | [歌詞の編集](midi-copy/README.md#歌詞を-mcp-で編集する)・[AI リテイク](midi-copy/README.md#ai-リテイク) |

## 音色を探して試聴する

### 初回の準備

1. [Bitwig MCP を導入](bitwig-mcp/README.md#ビルドと導入)し、Bitwig Studio で有効にします。
2. 探したい素材に合わせて、[プリセットの索引を更新](bitwig-mcp/README.md#外部音源の横断プリセット検索)するか、[サンプルの保存場所を登録](bitwig-mcp/README.md#ローカルのサンプル検索)します。
3. 試聴する場合は [Companion をビルド](X-TOUCH%20MINI%20Companion/README.md#起動)します。macOS のパネルは X-TOUCH MINI 本体がなくても操作できます。

### 検索例

Codex には「キックを探して」「Kawaii Future Bass 向けの Pluck を5件探して」のように依頼できます。ターミナルではリポジトリ直下で次のコマンドを実行します。

| 探し方 | コマンド |
| --- | --- |
| Sounds からキックを探す | `./audition sample kick` |
| 音色の特徴でプリセットを探す | `./audition preset "明るいパッド"` |
| ジャンルと役割から5件の推薦を受ける | `./audition preset "Kawaii Future Bass" Pluck -n 5` |

既定は最大10件で、`-n` で1〜20件を指定できます。通常のプリセット検索で試聴する場合は、プレビューがある候補に絞ります。新しい一覧を開くと現在の試聴は停止します。

検索結果だけを確認するには `--search-only` を付けます。WAV の生成とパネルの切り替えを省けます。次の例では `--options` でループを除外します。

```sh
./audition sample kick --options '{"exclude_kinds":["loop"]}' --search-only
```

## 開発・検証

- [Codex の作業ルール](AGENTS.md)に沿って、通常の制作では進捗管理を省き、ツールの変更や検証では[開発モード](AGENTS.md#開発モード)に切り替えます。
- [NeuralNote CLI の設計](neuralnote-cli/docs/design.md)・[プリセット検索の設計案](bitwig-mcp/tools/PRESET_SEARCH.md)・[MIDI コピーの手動テスト](midi-copy/docs/manual-test.md)
- [macOS 用 Swift スクリプト](macos/bitwig-plugin-window.swift)で Bitwig のプラグインウィンドウを確認・操作できます。
