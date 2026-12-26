# Bitwig Production Tools の作業ルール

## 適用範囲

- このリポジトリは、採譜、MIDI 配置、コントローラー操作など、Bitwig Studio での制作を支援するツール集。利用方法はルートの [README.md](README.md) を参照する。
- 楽曲のプロジェクト、WAV、採譜結果、個人用設定、認証情報は曲側またはローカル環境に置く。共有の検証素材には、小さな合成データを使う。
- Avenger のパート操作は [Avenger 用の指示](bitwig-mcp/tools/AVENGER.md) を参照する。

## モードの選択

依頼内容から毎回自動で選ぶ。モード名の指定や切替の確認は不要。制作と開発が混在する場合は、ツールの変更・検証部分に開発手順を適用する。

## 制作モード

既存のツールで曲を作る、音を探す、試聴する、評価する依頼が対象。通常の制作では Git・進捗の確認や記録、開発文書の一括読込、ツール一覧の取得、ビルドを省く。

- 「探して」「聴き比べたい」は、条件が分かれば最初の操作でリポジトリ直下から次のいずれかを実行する。事前検索は不要。ローカル接続やアプリ起動に実行権限が必要な環境では、最初からそのコマンドに必要な権限を申請する。既定は10件を Companion に表示。件数指定は `-n 5` などで反映する。
  - サンプル → `./audition sample kick`
  - ジャンルと役割で推薦 → `./audition preset "Kawaii Future Bass" Pluck`
  - ジャンル未指定・音色名や特徴で検索 → `./audition preset "明るいパッド"`
- 「検索だけ」「一覧だけ」「開かないで」は `--search-only` を付ける。WAV 生成・パネル切替を行わない。追加条件は `--options '{"bpm":150}'` など対象ツールの引数で渡す。指定済みの候補を試聴する場合は再検索せず `python3 bitwig-mcp/tools/bitwig-mcp.py call preset_audition_batch '{"preset_ids":["…"]}' --open-companion` を使う。サンプルは `sample_audition_batch` と `sample_paths`。
- ユーザーの指定を優先し、条件不足・未対応・失敗時だけ必要な情報を調べる。候補数と結果を簡潔に返す。試聴から評価や採否を推測しない。挿入・置換・保存は依頼された範囲で対象を照合して行う。個別操作の注意事項は必要なものを参照する。

## 開発モード

ツールや文書の変更、調査、テスト、計測、ビルド、導入が対象。以下の手順を適用する。

### 進捗の保存と知見の更新

- 完了した作業項目は Bitwig Production Tools の `.agents/old/progress.md` に移し、進行中の項目と残作業は現在の `PROGRESS.md` に残す。

- 着手前に `git status --short` と関連する進捗ファイルを確認し、未完了の関連作業は実際の差分と照合し、記録された次の手順から再開する。
- 作業開始時に目的と完了条件を記録する。変更、検証、判断、障害が発生した時点、長い処理の前、中断・終了前にも更新する。タスクごとに変更ファイル、検証コマンドと結果、残作業、ブロッカー、再開手順を残し、完了時は状態を更新する。進捗は作業ツリーに保存し、自動コミットやプッシュは行わない。
- 後から再利用できる、確認済みの手順や制約は作業中に該当するツール別文書の知見欄へ追記する。重複する記録は更新し、未確認の仮説は進捗ファイルに記録する。知見に秘密情報や個人情報は記録しない。

### ツール別の指示

該当するツールの変更・検証を始める前に、以下の指示を読む。複数ツールにまたがる場合は、該当する文書をすべて読む。

| ツール | 指示 | 進捗 |
|---|---|---|
| Bitwig MCP | [bitwig-mcp.md](.agents/bitwig-mcp.md) | [PROGRESS.md](PROGRESS.md) |
| NeuralNote CLI | [neuralnote-cli.md](.agents/neuralnote-cli.md) | [WORK_PROGRESS.md](neuralnote-cli/WORK_PROGRESS.md) |
| X-TOUCH MINI | [x-touch-mini.md](.agents/x-touch-mini.md) | [PROGRESS.md](PROGRESS.md) |
| MIDI コピー | [midi-copy.md](.agents/midi-copy.md) | [PROGRESS.md](PROGRESS.md) |
| macOS 補助ツール | [macos.md](.agents/macos.md) | [PROGRESS.md](PROGRESS.md) |

リポジトリ全体と複数ツールにまたがる作業の進捗も、ルートの [PROGRESS.md](PROGRESS.md) に記録する。
