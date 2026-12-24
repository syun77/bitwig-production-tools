# Bitwig Production Tools の作業ルール

## 適用範囲

- このリポジトリは、採譜、MIDI 配置、コントローラー操作など、Bitwig Studio での制作を支援するツール集。利用方法はルートの [README.md](README.md) を参照する。
- 楽曲のプロジェクト、WAV、採譜結果、個人用設定、認証情報は曲側またはローカル環境に置く。共有の検証素材には、小さな合成データを使う。

## 進捗の保存と知見の更新

- 完了した作業項目は Bitwig Production Tools の `.agents/old/progress.md` に移し、進行中の項目と残作業は現在の `PROGRESS.md` に残す。

- 着手前に `git status --short` と関連する進捗ファイルを確認し、未完了の関連作業は実際の差分と照合し、記録された次の手順から再開する。
- 作業開始時に目的と完了条件を記録する。変更、検証、判断、障害が発生した時点、長い処理の前、中断・終了前にも更新する。タスクごとに変更ファイル、検証コマンドと結果、残作業、ブロッカー、再開手順を残し、完了時は状態を更新する。進捗は作業ツリーに保存し、自動コミットやプッシュは行わない。
- 後から再利用できる、確認済みの手順や制約は作業中に該当するツール別文書の知見欄へ追記する。重複する記録は更新し、未確認の仮説は進捗ファイルに記録する。知見に秘密情報や個人情報は記録しない。

## ツール別の指示

Avenger のパート操作は [Avenger 用の指示](bitwig-mcp/tools/AVENGER.md) を参照する。

該当するツールの変更・検証を始める前に、以下の指示を読む。複数ツールにまたがる場合は、該当する文書をすべて読む。

| ツール | 指示 | 進捗 |
|---|---|---|
| Bitwig MCP | [bitwig-mcp.md](.agents/bitwig-mcp.md) | [PROGRESS.md](PROGRESS.md) |
| NeuralNote CLI | [neuralnote-cli.md](.agents/neuralnote-cli.md) | [WORK_PROGRESS.md](neuralnote-cli/WORK_PROGRESS.md) |
| X-TOUCH MINI | [x-touch-mini.md](.agents/x-touch-mini.md) | [PROGRESS.md](PROGRESS.md) |
| MIDI コピー | [midi-copy.md](.agents/midi-copy.md) | [PROGRESS.md](PROGRESS.md) |
| macOS 補助ツール | [macos.md](.agents/macos.md) | [PROGRESS.md](PROGRESS.md) |

リポジトリ全体と複数ツールにまたがる作業の進捗も、ルートの [PROGRESS.md](PROGRESS.md) に記録する。
