# 作業進捗
完了済みの記録は [アーカイブ](.agents/old/progress.md) を参照。

## `vst` の `.gitignore` 候補調査（2027-01-01）
- 状態：調査完了。`vst` 配下の未追跡・無視済みファイル、生成物らしい拡張子、既存の除外規則を確認した。
- 結果：未除外の明らかなビルド生成物は見つからなかった。`vst/phaz6/build*`・依存ライブラリ・`tests/__pycache__`、`vst/dens8/ignore`・依存ライブラリ・`BUILD_VERSION`、`.DS_Store` は既存規則で除外済み。
- 判定：`vst/dens8/assets/installer` のプリセット・テーマ、`vst/common`、`vst/dens8/src`、PHAZ6 の追加ソース・テスト・文書は開発／配布に必要な実体のため、現時点では除外しない。
- 検証：`git status --short --ignored vst`、`git ls-files --others --exclude-standard vst`、`git check-ignore -v` を実行。`.gitignore` の変更、削除、コミットは未実施。

## DENS8 Compact・EDGE 実機確認の残り
- 2027-01-01 New 2 の検証用Inst 1にDENS8を挿入。停止中、先頭トラック・先頭デバイス。EXPERT 862×456、EDGE・4マクロ往復、変更競合・再使用拒否を確認。全110値復元。既存曲とユーザー設定に変更なし。
- LAB手動表示またはアクセシビリティ許可後に専用ツールでIDを再取得し、75/85/100%・Browse・Analysis・Routing・ドラッグ・Compare EDGE・再表示を確認。実機負荷、聴感と再読込は未確認。
- 新版のMCP登録済み。BitwigがDENS8 Editor Stateと経路32項目を公開せず、dens8_set_view拒否、get_routes取得不可。公開方法の見直し後に内部表示切替、PREVIEW・深さ確定待ちの保護と経路競合を再検証。PHAZ6の実機往復も別途残る。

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

## Safari の試聴一覧が空になる報告

- Safari と WKWebView で保存済み HTML を直接開くと全1,633件、Safari で piano は91件。元の画面では総件数がなく、初期化未完了と整合するが原因は再現できず未特定。初期化エラーと JavaScript 無効時の案内を追加済み。再発時は実際に開いたパス・開き方と表示された診断を照合する。

## X-TOUCH MINI Companion の実機確認

- 統合版の導入・最終点検・再検証は[完了履歴](.agents/old/progress.md)を参照。導入版には標準版にないノート編集処理があるため今後も更新時に差分を照合する。
- 残りは Bitwig での読み込みと実機操作。[手順](X-TOUCH%20MINI%20Companion/README.md)に沿って上段8、ブラウザー決定、試聴、LED、切断後の操作復帰を確認する。更新後はノブ2〜5、上段1〜4、下段6・7の Bitwig 停止・再生も実機で確認する。
- サンプル一覧で上段1の未適用時の点滅・適用後の点灯、ワンショットの直接置換、上段6・7の単体再生・停止、切断時の宛先解除を実機で確認する。パネルと MCP の検証結果は[完了履歴](.agents/old/progress.md)を参照。
- 上段8で再接続し、下段1・3の切替と LED、下段4の無反応を実機で確認する。

## MIDI 比較の実機操作

- 再生・編集同期とホイールの導入・停止時ジャンプ確認は[履歴](.agents/old/progress.md)を参照。残りは実再生のループ追従、物理上段4・6・7、ユーザーの編集と同時の反映確認。更新スクリプトの読み込み後に比較を開いて確認する。

- [実装と導入結果](.agents/old/progress.md)を確認済み。物理ボタン・LED は未確認。[比較の手順](X-TOUCH%20MINI%20Companion/MIDI_COMPARE.md)で下段1＋上段8、上段1の選択固定、ノブ、終了と復帰を確認する。同一トラックの飛び飛びの選択、選択解除、曲の切替も実画面では未確認。
- Synthesizer V への貼り付けはクリップボードの上書きが可能な時に midi_copy_to_clipboard で確認する。設定画面の BETA 非表示と挿入ブラウザー検索の実画面確認も残る。

## CoreMIDI -304 再発時の切り分け

- 起動時の MIDIServer 終了と接続の競合が候補。直近2回とも終了直後の再起動で、因果は未確定。次回は保存・終了後に時間を置き、Audio MIDI 設定の MIDI スタジオで認識確認後、開いたまま起動して比較する。未解決なら MCP 無効時と比較する。その後の2回の起動では X-TOUCH MINI の入出力が開いた。以前の失敗の原因は未特定。


## SV2 調声 MCP の実機確認

- 実装・導入と模擬試験は[完了履歴](.agents/old/progress.md)を参照。起動中の tools/list は旧6操作のみ。制作中の Bitwig は終了せず、実曲未変更。
- 次回の Bitwig 再起動後に `python3 bitwig-mcp/tools/bitwig-mcp.py list` で synthv_tuning、synthv_list で対象を確認する。必要なら SV2 のスクリプトを再スキャンし、Receiver v6 を起動する。
- [手動確認](midi-copy/docs/manual-test.md#調声の取得編集と復元)に沿い、検証用コピーで get → backup → edit のプレビューと適用 → 読み戻し → Undo／Redo → restore を確認する。歌声固有のボーカルモードと音素属性の実機値も未検証。

## Companion ナビゲーション実機確認（2026-12-29 22:45 JST）
- 実装・導入・模擬試験は[履歴](.agents/old/progress.md)参照。実行中の試験なし。Bitwigで必要ならコントローラーを再読込し、ALT＋上段8、ノブ1とクリックで移動・32拍表示、上段8で終了を実機確認する。
- 2026-12-29 22:56 JST BPM交換も導入・模擬画面確認済み。実機ではテスト曲でBPM設定と復帰を確認する。実行中の試験なし。
- 横長タイムライン導入済み。実機でALT＋上段8→ノブ1押下→回転で1拍移動と一覧復帰を確認する。模擬試験終了。
- ホイール更新済み。実機確認時はMacのShiftで追従解除・Optionで1拍移動と追従再開を確認する。
- 初期表示タイムラインの実機確認は次回のコントローラー再読み込み後に行う。

## sync_rhythm 実機確認
- 実装・試験・配置は完了。起動中は list --schema で旧引数を確認。実行中の試験なし。作業保存後のBitwig再起動時にsynthv_copy_lyricsのsync_rhythm、Receiver v7を確認し、midi-copy/docs/manual-test.md の譜割りの同期を検証用コピーで確認する。

## Companion ピアノロールの追加計測
- [Phase 1 実機確認と試聴競合の修正](.agents/old/progress.md)は完了。残りは実出力での押下から発音までの遅延測定（試聴要求の応答は38.3〜57.4ms）と、XCTestのある環境での ./swift-local test。現環境のCommand Line ToolsにはXCTestなし。
- [Phase 2 実装・実機編集往復](.agents/old/progress.md)は完了。残検証は高密度クリップでの実画面60fps、実マウスの⌥ホイールと履歴ショートカット、ドラッグ中の別クリップ切替、表現付き素材の複製。合成データで比較する。
- [Phase 3 実装・ループ実機確認](.agents/old/progress.md)は完了。最終整理で参照元の保護を共通化し、Swift代替チェック11件、AppKit描画・操作、controller.cjs、署名と起動を再確認。残りは物理X-TOUCH MINIで比較モードを開き、ピアノロール表示中のノブ4〜8の操作感を確認すること。
- [Phase 4 再生追従とスケール表示](.agents/old/progress.md)完了。最終整理で追従位置を分離し、swiftc代替11件・AppKit描画・controller.cjs・署名・起動を再確認。残りは実機X-TOUCH MINIの比較モードで再生位置の通知と切断後の自動切替を確認すること。

## Companion ピアノロール Phase 5
- 既存差分を保持し、連続複製、コピー・切り取り・貼り付け、矢印移動、左端伸縮、ミュート、分割を実装。単一操作ごとの衝突・版検査、選択維持、既存操作を検証する。
