# 作業進捗

完了済みの記録は [アーカイブ](.agents/old/progress.md) を参照。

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

## Spire お気に入りを Bitwig に追加
- 目的：MCP にプレビューと追加を実装し、Nhato の25件を照合した後に Bitwig Favorites へ追加、既存項目を維持してブラウザーで検証する。
