# Bitwig Production Tools

Bitwig Studio での制作と作業の自動化に使うツール集です。

| ツール | 用途 |
| --- | --- |
| [NeuralNote CLI](neuralnote-cli/README.md) | 音声を MIDI に変換します。生成した MIDI は Bitwig MCP でアレンジャーに配置できます。 |
| [Bitwig MCP](bitwig-mcp/README.md) | オーディオクリップの分割・インプレイスバウンスと MIDI ノート配置に対応する Bitwig Studio 拡張のソースを収録しています。 |
| [macOS](macos/) | Bitwig Studio のウィンドウの確認や操作に使う Swift スクリプトを収録しています。 |
| [X-TOUCH MINI](x-touch-mini/README.md) | BEHRINGER X-TOUCH MINI から Bitwig Studio を操作するコントローラースクリプトです。 |
| [X-TOUCH MINI Companion](X-TOUCH%20MINI%20Companion/README.md) | macOS の常駐パネルでプリセットとサンプルを試聴・評価します。 |
| [MIDI コピー](midi-copy/README.md) | Bitwig のアレンジャーで選択した MIDI クリップを Synthesizer V Studio 2 Pro に転送します。選択ノートの歌詞をコピーするスクリプトも収録しています。 |

## 音色を探して試聴する

Codex には「キックを探して」「Kawaii Future Bass 向けの Pluck を5件探して」のように依頼できます。通常の制作では開発用の進捗管理を省きます。ツールの変更・検証時は [開発モード](AGENTS.md#開発モード) に自動で切り替えます。

Bitwig MCP を有効にし、[Companion](X-TOUCH%20MINI%20Companion/README.md) をビルド済みなら、リポジトリ直下でも実行できます。

```sh
./audition sample kick
./audition preset "Kawaii Future Bass" Pluck -n 5
./audition preset "明るいパッド"
./audition sample kick --options '{"exclude_kinds":["loop"]}' --search-only
```

既定は最大10件です。`-n` で1〜20件を指定できます。試聴一覧を開くと現在の試聴は停止します。検索だけの場合は `--search-only` で WAV 生成と一覧切替を省けます。ジャンルと役割を指定した場合は推薦、プリセットの検索語だけなら通常検索を使います。通常検索から試聴する場合はプレビューのある候補に絞ります。
