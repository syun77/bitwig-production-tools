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
- [Phase 5 高速編集](.agents/old/progress.md)の実装完了。最終整理で属性継承と選択を簡素化しswiftc代替13件、AppKit、署名と起動を再確認。選択先が4音のため実機書込は未実施。検証用空クリップを用意して分割・連続複製・切り貼り・ミュート・移動とUndo、別クリップへの貼り付けを検証する。
- [Phase 6 選択音の加工](.agents/old/progress.md)実装完了。最終整理で選択変更時の取消とスナップ再計算を追加し代替15件、AppKit、署名、起動を再確認。実機は既存4音でプレビューと取消のみ。次は検証用クリップで各加工の確定とUndoを照合する。
- [Phase 7 演奏表現](.agents/old/progress.md)実装完了。最終整理で強弱のみの時間保持と案内を改善し、代替18件・AppKit・署名・起動を再確認。実機は4音のプレビューと取消のみ。次は強弱差のある検証用和音で適用、再生、Undoを確認する。
- [Phase 8 作曲支援](.agents/old/progress.md)実装完了。最終整理で試聴重複を削除し、代替20件・AppKit・署名・起動を再確認。次は実機の検証用空クリップでスタンプ書込、転回とコード名、Undoの往復を確認する。
- [Phase 9 タイムバーとズーム](.agents/old/progress.md)実装完了。最終整理後に代替23件、AppKit、実機ループ復元、署名、起動を再確認。残りは実マウスの縦横ズーム操作感と、音源のある検証用トラックでのスクラブ聴感確認。
- [Phase 10 背景・編集先・ノート表現](.agents/old/progress.md)実装・導入完了。最終整理後にSwift代替24件・AppKit・実機切替・署名と起動を確認。実機は同一トラック2件で5種読取とPan置換・復元済み。残りは別トラックにある検証用2クリップの切替とPan以外の書き込み、聴感確認。
- [Phase 11 アルペジエーター](.agents/old/progress.md)実装・導入完了。最終整理後に代替26件・AppKit・実機2クリップのプレビュー・署名と起動を確認。次は検証用和音で適用・再生・Undoを実機確認する。
- [Phase 12 スイング](.agents/old/progress.md)実装・導入完了。最終整理後に代替29件・AppKit・実機2クリップのプレビュー・署名と起動を確認。次は検証用の連続音でスイングとアルペジエーターの適用、聴感、Undoを実機確認する。
- [Phase 13 ノートの選択と絞り込み](.agents/old/progress.md)実装・導入完了。最終整理後に代替31件、AppKit、実機2クリップ読取、署名、起動を確認。残りは和音のある実機クリップで音域・上声選択と加工プレビューの操作感を確認する。
- [Phase 14 数値編集](.agents/old/progress.md)実装・導入完了。最終整理後に代替34件・AppKit・実機2クリップのプレビュー・署名と起動を確認。残りは検証用和音でチャンネル・リリース変更を含む適用、再取得とUndoの実機確認。
- [Phase 15 ノート結合](.agents/old/progress.md)実装・導入完了。最終整理後に代替38件、AppKit、実機の単音拒否・再読取、署名と起動を確認。次は検証用の連続同音で結合、再取得、Undoを実機確認する。
- [Phase 16 強弱カーブ](.agents/old/progress.md)実装・導入完了。最終整理後に代替41件、AppKit、実機単音の適用防止、署名と起動を確認。残りは開始位置の異なる検証用複数音でカーブとVEL直線の書き込み、聴感、Undoの確認。
- [Phase 17 フレーズ反復](.agents/old/progress.md)実装・導入完了。最終整理後に代替44件、AppKit、実機2件のプレビュー、署名と起動を確認。残りは検証用クリップで複数回の反復を適用し、複製の再取得・選択・Undoを実機確認する。
- [Phase 18 ステップ入力](.agents/old/progress.md)実装・導入完了。最終整理後に代替47件、AppKit、実機4音のクリップで下書き、署名と起動を確認。残りは検証用クリップで適用・Undoとキー入力による試聴を確認する。

## Prism XT 実機確認
- tests/bitwig.py を作成。7ツール実機接続、4種類の変更・復元で896全値の誤差0。次は一時MIDIで発音確認。
- prism.patch で自動manifest有効、build.sh 最後に再署名。build/previous.K58lFd に退避し更新。署名・diff一致、indexed=true、New 5 先頭に挿入。初回0→896項目、PX 122を取得。次はstdio往復。
- ユーザー用VST3に新規配置、署名・diff一致。New 5 でID挿入タイムアウト。moduleinfo.json がなくMCPはID不明のため上流の自動生成を有効化して検証。
- 導入と検証を開始。完了条件は個人用 VST3 への配置、Bitwig の認識・発音、検証専用トラックで MCP 操作と復元。
- [開発計画](vst/prism%20xt/PLAN.md) の Phase 1〜10 初版は[完了履歴](.agents/old/progress.md)参照。外部ホストと JUCE 直接描画で検証。Bitwig への導入なし。
- 次は検証用プロジェクトで従来状態の読込、GUI 操作、テンポ同期、負荷と聴感、保存再読込、MCP が公開する PX 項目数と停止中の1値変更・復帰を照合。MCP の分析は設定のみ。GUI 操作ツールはタイムアウトしたため実ホストでのマウス操作は未確認。

## Bitwig MCP 制作機能5〜8（2027-01-01）
- 着手。DENS8全公開音色パラメーター、単独レンダーと解析、PHAZ6・DENS8の推薦、ドラムキット自動配置を実装・テスト・ビルド・実機検証し使用例を残す。既存の1〜4、別件のPrism XTは維持。次は既存コードとの接続調査。
- DENS8の104項目をヘッダーから抽出し、621件のFXPとPHAZ6を推薦に接続。New 4の検証用DENS8で公開ラベルを照合。次は解析とキット、テスト。
- 解析は既存PresetAcousticsとFFTを全区間に適用。DrumKitとProductionToolを追加。インデックスで909の11候補を確認。初回コンパイルの変数衝突を修正し、テストと実機検証へ。
- 初回 test bwextension 成功。旧版を before-device-tools.LEfIHr に退避、導入・cmp一致。別件のNew 5がアクティブのため再起動保留。合成WAV・全項目・推薦テストを追加。

## PHAZ6・DENS8 CLAP
- 両製品のCLAP対応を確認し、不足があれば補う。完了条件はビルドとホストからの認識確認。既存差分は維持。
- CLAPターゲットは既存だが実体なし。両build.shに生成と署名、DENS8 CMakeLists.txtに音色同梱を追加。次は両build.shを検証。
