# 作業進捗

## NeuralNote CLI の作業ルールをルートに統合

- 状態：作業中。
- 目的：ルートの `AGENTS.md` に NeuralNote CLI 固有の実装方針と知見を含め、既存の Bitwig MCP と macOS の指示を維持する。
- 完了条件：ルートから CLI の作業ルールと進捗ファイルを確認でき、重複した指示がない。
- 次の手順：既存の共通ルールと CLI 固有の指示を照合して統合する。
- 変更済み：共通の進捗・知見のルールと NeuralNote CLI 固有の実装方針・推論の知見をルートに統合した。重複を解消するため `neuralnote-cli/AGENTS.md` を削除し、CLI の既存進捗の保存先は維持した。
- 次の手順：リンクと指示の重複、Git の差分を確認する。
- 検証：Python で Markdown の相対リンク、行末の空白、CLI の指示の一元化、Bitwig MCP と macOS の指示を確認。 `git diff --check` は成功。
- 変更ファイル：`AGENTS.md`、`PROGRESS.md`、`neuralnote-cli/AGENTS.md`（削除）。
- 状態：完了。残作業・ブロッカーなし。

## 旧 NeuralNote-CLI ディレクトリの削除可否確認

- 状態：確認中。
- 目的：移行元を削除しても CLI の動作と作業資産に影響がないかを調べる。
- 次の手順：Git 履歴、移行済みファイル、ビルド時と実行時の参照を照合する。
- 状態：確認完了。
- 結果：旧ディレクトリのローカル削除は CLI の動作に影響しない。移行先にソース、文書、旧作業記録、検証データがあり、CMake キャッシュとコンパイル設定に旧ディレクトリの参照はない。CLI のバージョン表示と Voice の列挙が成功。旧 Git 履歴は README の初期コミットのみで、ローカルの origin/main と一致する。
- 残作業：移行先のファイルは未追跡でコミットがない。GitHub 上の旧リポジトリも整理する場合は、先に移行先の保存と検証データのバックアップを確認する。GitHub 側の状態は未確認。
- 変更ファイル：移行元の `WORK_PROGRESS.md` と移行先の `PROGRESS.md` に結果を記録した。削除は実行していない。

## X-TOUCH MINI の統合

- 状態：ローカル作業完了。
- スクリプト、操作ガイド、機器固有の開発ルールを `bitwig-production-tools/x-touch-mini/` に集約した。移行元には案内 README を置いた。
- 最終見直し：共通作業ルールを統合先ルートに寄せ、インストール手順と相対リンクを確認した。スクリプトは移行元の Git HEAD とバイト単位で一致し、`node --check` と両リポジトリの `git diff --check` が成功した。
- 残り：Bitwig 実機では未確認。コミットとプッシュは未実施。移行元 README の GitHub リンクは統合先を公開すると有効になる。

## MIDI コピーの統合

- 状態：ローカル移行完了。
- 変更：`midi-copy/` に Bitwig と Synthesizer V のスクリプト、Python ブリッジ、テスト、手動検証手順、MIT ライセンス、API の知見を集約した。ルートの README と AGENTS から参照できる。移行元の README に移行先の案内を置いた。
- 最終見直しと検証：起点ディレクトリとショートカットのパスを明記した。実装、テスト、手動検証手順、ライセンスは移行元の Git HEAD と一致。Python テスト 9 件、全 3 件の JavaScript 構文チェック、Markdown 相対リンク、両リポジトリの `git diff --check` が通過。
- 残り：Bitwig と Synthesizer V の実機操作は [手動検証手順](midi-copy/docs/manual-test.md) を参照。コミットとプッシュは未実施。移行元 README の GitHub リンクは統合先の公開後に有効になる。

## Bitwig MCP ソース統合とオーディオ編集

- 状態：完了。上流 0.20.0 のソースを `bitwig-mcp/` に統合し、macOS・アレンジャー互換、MIDI ノート挿入、オーディオ分割とバウンスを反映した。
- 現行ビルドは `bitwig-mcp/build/extensions/BitwigMCP.bwextension`。インストール済み拡張とバイト単位で一致。差し替え前の稼働版は Extensions の `BitwigMCP-before-audio-tools.bwextension.backup`。
- 実機：Bitwig 6.2 Beta 3 の検証用コピーで、172〜204 拍のボーカルを 188 拍で分割。再分割は `changed:false`、2クリップにまたがるバウンスは拒否。172〜188 拍のバウンス・イン・プレイスは同じトラックで WAV に置換し、出力パスを読み戻した。143 BPM の16拍に対応する 6.713288 秒の非無音 WAV を確認。

## Bitwig MCP のプロジェクト保存

- 状態：完了。project_save を追加して変更クラスをコンパイルし、Bitwig を再起動。検証用コピーで保存前後の SHA-256 と名前不一致の拒否を確認。README に使い方を記載。

## Bitwig MCP の基本編集操作

- オーディオクリップとキューマーカーの一覧、Undo／Redo、任意指定の MIDI 差し替えを追加。変更クラスをコンパイルし導入済み。現在の Bitwig は終了時に元プロジェクトの保存確認を表示したため、再起動とコピーでの実機検証は保留。

- 実機検証完了。再起動後の検証用コピーでオーディオ一覧・マーカー取得、MIDI差し替え、Undo／Redo、元クリップの復元を読み戻した。名前不一致・既存区間への通常挿入の拒否も確認。
