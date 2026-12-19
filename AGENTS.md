# Bitwig Production Tools の作業ルール

## 適用範囲

- このリポジトリは、採譜、MIDI 配置、コントローラー操作など、Bitwig Studio での制作を支援するツール集。利用方法はルートの [README.md](README.md) を参照する。
- X-TOUCH MINI の実装と機器固有のルールは [x-touch-mini/AGENTS.md](x-touch-mini/AGENTS.md) を参照する。進捗はルートの [PROGRESS.md](PROGRESS.md) に記録する。
- NeuralNote CLI の進捗は [neuralnote-cli/WORK_PROGRESS.md](neuralnote-cli/WORK_PROGRESS.md) に記録する。リポジトリ全体の変更や複数ツールにまたがる変更は [PROGRESS.md](PROGRESS.md) に記録する。
- MIDI コピーの仕様と導入手順は [midi-copy/README.md](midi-copy/README.md)、API の制約と検証手順は [midi-copy/AGENTS.md](midi-copy/AGENTS.md) を参照する。
- 楽曲のプロジェクト、WAV、採譜結果、個人用設定、認証情報は曲側またはローカル環境に置く。共有の検証素材には、小さな合成データを使う。

## 進捗の保存と知見の更新

- 着手前に `git status --short` と関連する進捗ファイルを確認し、未完了の関連作業は実際の差分と照合し、記録された次の手順から再開する。
- 作業開始時に目的と完了条件を記録する。変更、検証、判断、障害が発生した時点、長い処理の前、中断・終了前にも更新する。タスクごとに変更ファイル、検証コマンドと結果、残作業、ブロッカー、再開手順を残し、完了時は状態を更新する。進捗は作業ツリーに保存し、自動コミットやプッシュは行わない。
- 後から再利用できる、確認済みの手順や制約は作業中に下の「蓄積した知見」へ追記する。重複する記録は更新し、未確認の仮説は進捗ファイルに記録する。知見に秘密情報や個人情報は記録しない。

## NeuralNote CLI の実装と検証

- `neuralnote-cli/` を CMake のソースルートとする。ビルドと使い方は [NeuralNote CLI の README](neuralnote-cli/README.md)、仕様は [設計書](neuralnote-cli/docs/design.md) を参照する。ローカル検証用の WAV と MIDI は `neuralnote-cli/test/` に置ける。
- NeuralNote CLI は開発中のため、保守性や一貫性が向上する場合は互換性を破る変更も行う。変更の影響範囲を確認し、呼び出し元、テスト、設定、文書、使用例を新しい仕様に揃える。
- コードコメントには現行の動作、設計意図、制約のうち理解に必要な内容を残す。実装後は重複、不要な処理や互換コード、命名、構造を見直してから、関連する検証を再実行し、結果を進捗に記録する。

## Bitwig MCP の変更と検証

- `project_save` に `project_snapshot` のプロジェクト名を指定する。既存コピーで名前不一致の拒否と Save 実行後のファイル内容変更を確認済み。

- オーディオ編集は `arrangement_split_audio_clip` と `arrangement_bounce_audio_in_place` を使用する。実機検証ではコピーのプロジェクト名とエンジン稼働を照合する。バウンスでは単一クリップの範囲を指定し、同じトラックの同じ範囲にあるクリップが新しい WAV を参照することを確認する。

- 上流は March7-code Bitwig MCP **0.20.0**。完全なソースは `bitwig-mcp/` にあり、変更は `src/` に実装する。ビルド・導入は [Bitwig MCP の README](bitwig-mcp/README.md) を参照。
- `./gradlew test bwextension` の成果物は `bitwig-mcp/build/extensions/BitwigMCP.bwextension`。差し替え前の拡張をバックアップし、Bitwig 本体の再起動後にツール一覧で反映を確認する。
- 既存クリップの照合には `arrangement_get_note_clips` の概要と詳細を使う。トラック名が重複する場合は、概要にあるアレンジャーのトラックインデックスで対象を指定する。挿入後は別の読み取りで、対象トラック、開始拍、ノート数を確認する。テンポへの影響を検証する場合は、事前と事後の `project_snapshot` を比較する。
- 読み込みや異常系は、可能な範囲でテスト素材を使って確認する。実プロジェクトに書き込む検証では、対象プロジェクト・トラック・開始位置を先に照合する。

## 蓄積した知見

- NeuralNote v2.2.1 の推論基盤は `DamRsn/muscriptor.cpp` の `6edb16425d1d6b4c2a13f062659777066a2424c9`。入力は 16 kHz モノラル float32、出力は楽器別のノートイベント。エンジン既定の 200 ms 先頭パディング、無音処理、時刻補正を使う。
- 採譜対象は `TranscribeOptions::instruments` に渡す。ボーカルには上流の Voice グループを指定する。GGUF 重みにはコードと別の配布条件があるため、モデルカードと NOTICE を確認する。
- MCP のローカル接続先は `http://localhost:61169/mcp`、Codex の登録名は `bitwig_mcp`。Bitwig の「設定 → コントローラー」でメーカー `March7-code`、製品 `Bitwig MCP Server` を選んで有効にする。
- Bitwig Studio 6.2 Beta 3 の macOS 同梱 Java には `java.desktop` がない。macOS では PNG レンダラーを必要時に生成する。MIDI 挿入は `java.base` で PPQ の標準 MIDI ファイル（形式 0・1）を読み取る。
- Bitwig 6.2 Beta 3 のアレンジャー読み取りは、ドキュメント固有の `nis()` と `EsT(Runnable)` を使用する。書き込みは `uIz()` → `cyZ.appendChanges(Runnable)` → `finally hIy()` の編集トランザクション内で行う。これらは Bitwig の内部 API なので、Bitwig 更新時に実動作を再確認する。
- `arrangement_import_midi_notes` の引数は絶対パスの `midi_path`、0 起点の `track_index`、四分音符単位で 0 起点の `start_beat`。ノートの音程、拍位置、長さ、チャンネル、ベロシティを取り込み、テンポ、拍子、CC は適用しない。対象はインストゥルメント／ハイブリッドトラック。既存クリップと重なる挿入は拒否する。実プロジェクトで 172 拍への挿入と 89 ノートの独立読み取りを確認済み。
- `macos/bitwig-plugin-window.swift` は、Bitwig Plug-in Host が所有する浮動ウィンドウの確認・操作に使う。画面収録・アクセシビリティ権限を確認し、ウィンドウ ID と位置は毎回取得する。NeuralNote の音声読み込み、採譜、MIDI 書き出しは検証済み。自動ドラッグでは配置を確認できなかったため、アレンジャーへの配置は MCP の直接挿入を利用する。
