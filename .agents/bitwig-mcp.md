# Bitwig MCP の作業ルール

FM-4 の挿入・音色設計・FX・試聴と保存の確認は [Bitwig MCP で FM-4 の音色を作る](bitwig-mcp-fm4.md) を参照する。

Spire のプリセット一覧・試聴・説明更新・Favorites 同期は [Bitwig MCP で Spire を操作する](bitwig-mcp-spire.md) を参照する。

ボーカルを採譜して Bitwig に配置する作業は、[ボーカルトラックの MIDI 化](vocal-to-midi.md) の手順に従う。

## 変更と検証

- `project_save` に `project_snapshot` のプロジェクト名を指定する。既存コピーで名前不一致の拒否と Save 実行後のファイル内容変更を確認済み。

- オーディオ編集は `arrangement_split_audio_clip` と `arrangement_bounce_audio_in_place` を使用する。実機検証ではコピーのプロジェクト名とエンジン稼働を照合する。バウンスでは単一クリップの範囲を指定し、同じトラックの同じ範囲にあるクリップが新しい WAV を参照することを確認する。

- 上流は March7-code Bitwig MCP **0.20.0**。完全なソースは `bitwig-mcp/` にあり、変更は `src/` に実装する。ビルド・導入は [Bitwig MCP の README](../bitwig-mcp/README.md) を参照。
- `./gradlew test bwextension` の成果物は `bitwig-mcp/build/extensions/BitwigMCP.bwextension`。差し替え前の拡張をバックアップし、Bitwig 本体の再起動後にツール一覧で反映を確認する。
- 既存クリップの照合には `arrangement_get_note_clips` の概要と詳細を使う。トラック名が重複する場合は、概要にあるアレンジャーのトラックインデックスで対象を指定する。挿入後は別の読み取りで、対象トラック、開始拍、ノート数を確認する。テンポへの影響を検証する場合は、事前と事後の `project_snapshot` を比較する。
- 読み込みや異常系は、可能な範囲でテスト素材を使って確認する。実プロジェクトに書き込む検証では、対象プロジェクト・トラック・開始位置を先に照合する。

## 蓄積した知見

- MCP のローカル接続先は `http://localhost:61169/mcp`、Codex の登録名は `bitwig_mcp`。Bitwig の「設定 → コントローラー」でメーカー `March7-code`、製品 `Bitwig MCP Server` を選んで有効にする。
- Bitwig Studio 6.2 Beta 3 の macOS 同梱 Java には `java.desktop` がない。macOS では PNG レンダラーを必要時に生成する。MIDI 挿入は `java.base` で PPQ の標準 MIDI ファイル（形式 0・1）を読み取る。
- Bitwig 6.2 Beta 3 のアレンジャー読み取りは、ドキュメント固有の `nis()` と `EsT(Runnable)` を使用する。書き込みは `uIz()` → `cyZ.appendChanges(Runnable)` → `finally hIy()` の編集トランザクション内で行う。これらは Bitwig の内部 API なので、Bitwig 更新時に実動作を再確認する。
- `arrangement_import_midi_notes` の引数は絶対パスの `midi_path`、0 起点の `track_index`、四分音符単位で 0 起点の `start_beat`。ノートの音程、拍位置、長さ、チャンネル、ベロシティを取り込み、テンポ、拍子、CC は適用しない。対象はインストゥルメント／ハイブリッドトラック。既存クリップと重なる挿入は拒否する。実プロジェクトで 172 拍への挿入と 89 ノートの独立読み取りを確認済み。
- `sampler_get_average_pitch` は 6.2 Beta 3 の Sampler 内部解析を使用する。無音でもネイティブ平均が補間値を返すことがあるので、信頼できる非無音フレームを確認する。Tuner のライブ出力は `utility_device` の `read_tuner`。

- 右側ブラウザーパネルは Controller API 26 の `createBrowserPanel()` で一度だけ生成し、`Application.focusPanel("BROWSER")` で表示する。ソース名は `allSources().names()` の表示言語に従う。日本語 UI では「サンプル」で検証済み。
- BrowserPanel の `createFilterBank()` で各表示セクションと候補を取得できる。検索時の解除は `clearAllFiltersAction()` を使う。6.2 Beta 3 では個別ワイルドカードを選ぶと要約が解除されても結果が残る場合があった。

- サンプル検索索引は `~/.bitwig-mcp/sample-index.sqlite3`。Bitwig 6.2 Beta 3 の設定済み Sound Content Locations は内部設定モデルから読み取る。Sampler の平均ピッチはローカル素材の絶対パスで照合して索引へ追加できる。

- Bitwig 6.2 Beta 3 の外部プリセット一括保存は `plugin_preset_export`。ネイティブ挿入前にファイル形式と対応プラグインを照合する。読み込みエラーで通常の挿入コールバックが完了しない場合がある。状態取得には Rlc のネイティブ保存用コールバック、ファイル作成には UI1 の保存処理を用いる。検証時は別プロジェクトの空トラックを使い、生成ファイルを再読み込みして状態と空チェーンを照合する。

- `spire_preset_list` は macOS の Spire の `workspace_dir` から `workspace.db` を特定し、SQLite の読み取り専用接続で取得する。1クエリの結果をリテラル部分一致で絞り込み、決定的な順序でページングする。実機で Factory と User の合計1527件、および DB の検証前後一致を確認済み。

- `preset_audition` は専用の1トラックプロジェクト、試聴 MIDI、空のデバイスチェーンを使う。既存 WAV は初回だけ明示的に紐付け、以降は対応形式ではプリセットの音色本体と埋め込みリソース、未対応形式ではファイル全体を使い、レンダー範囲・サンプルレート・手動レシピリビジョンと WAV の内容を照合する。最初のキャッシュ不一致を試験出力として検査し、合格した試験出力を保存する。ノートオフ時刻の変更は再測定だけで対応する。6.2 Beta 3 / Spire CLAP で既存128件を取り込み、変更1件だけ再出力、再実行で全件再利用を確認。

- `preset_description_update` は `FloatDeviceContentsFileFormat` の読み書きにより一時コピーで説明欄を更新し、残りのメタデータ・デバイス本体の一致を検査する。既存のメタデータ領域に収まる場合だけ元ファイルへ同じ inode のまま書き込む。6.2 Beta 3 の Nhato CLAP でブラウザー1件・タグ・Favorites維持と、複数のコピーで preview/apply/再実行/不一致拒否を確認。

- Bitwig 6.2 Beta 3 の Favorites は `mw.Daj().zXc()`。UI スレッド `nf.DkT(Runnable)` で `oh.DkT(rkz)` で既存登録を確認し、`oh.EsT(rkz)` で追加する。Nhato 25件を追加し、ブラウザーの Favorites で25件と、保存済みコレクションの既存491項目の保持を確認した。

- 外部音源の .bwpreset で音色の用途を調べる場合は `preset_category` を参照する。6音源の保存版で `device_category` が Synth でも、音色分類には Pad、Lead、Pluck、Plucks などが入っていた。[横断検索の設計案](../bitwig-mcp/tools/PRESET_SEARCH.md) を参照。

- サブディレクトリで Nyx が Git ルートを認識できない場合、JDK 21 と `./gradlew --settings-file local.settings.gradle.kts test bwextension` でリリース処理を除いてビルドできる。
- `preset_index` は初回と変更後に `{"action":"refresh"}` を呼ぶ。`preset_search` は `category` を正規化して完全一致、`search_mode: "keyword"` の `query` は複数の項目をまたいで全語一致。6音源の保存版で実機検証済み。[利用手順](../bitwig-mcp/README.md#外部音源の横断プリセット検索) を参照。

- ネイティブ対応後の `preset_search` は既定で保存版を含む全形式を検索する。`format: "native"` は Serum 2・Spire・Hive、`format: "bwpreset"` は保存版に限定する。Bitwig の replace_preset に渡せる preset_path は保存版だけ。Serum 2 の XferJson は先頭9バイトの識別子と8バイトのリトルエンディアン長に続く JSON を読む。Hive の Categories は親子をコロン、複数項目をカンマで区切る場合がある。Spire は読み取り専用で p.id を使い、ファイル名が同じ別バンクの音色を区別する。

- `preset_preview` の start は専用の空チェーンで保存版の検索 ID を試聴し、同名別フォルダーも別キャッシュにする。MIDI 60・velocity 80・140 BPM・4拍保持・0〜12拍の条件は `note_off_seconds: 1.7142857142857142`。実機で4音源の WAV と再利用、空チェーン復帰を確認。比較は同じ render_revision に絞る。測定末尾まで続く余韻は release_truncated で下限値を示す。既存 preset_audition キャッシュの取り込みは import_cache。[操作例](../bitwig-mcp/README.md#検索結果の試聴と日本語説明) を参照。
- Sylenth1 の SoundBanks にある FBCh（syl1）では3031が非圧縮、3045が zlib 圧縮で、確認した17バンクは各512スロット。format=fxb の native_path はバンク本体で、bank_slot が1始まりの音色位置。単体 .bwpreset と分けて扱う。

- `preset_preview` で外部音源を連続試聴する場合、プラグインのパラメーターが見えてもロード直後の書き出しでタイムアウトや打鍵の欠落が起こり得る。今回の環境では Serum 2 に `settle_ms: 600` を指定した後の172件で再発なし。Xpand!2 は `settle_ms: 1000` で初回の無音・先頭欠落があった6件の先頭発音を確認。待ち条件を変えて再試行するときは render_revision を更新する。打楽器は音域依存なので短音で発音キーを探し、ティンパニは強弱を変えて比較する。余韻が末尾まで続く音色は後続の打鍵を含まないよう確認し、範囲を広げて再測定する。

- `preset_search` の `similar_to` は測定済み ID を使い、既定で別音源・同じ試聴条件を返す。cat140 の v1 は MIDI 指紋とノートオフが一致すれば読み込み待ち -xp1000 と余韻延長 -tail30 を許容する。別音源がない場合のみ `same_recipe: false` で範囲を広げられる。明示した render_revision は完全一致のまま。[利用例](../bitwig-mcp/README.md#音響特徴量で類似プリセットを探す) を参照。

- 試聴一覧の更新は bitwig-mcp で `python3 tools/audition/build.py`。ローカルの auditions.json の丸め前の値を使い、WAV は HTML 基準の相対リンクで参照する。PresetSimilarity.java の変更時は tools/audition/similarity.js との一致も確認する。[比較手順](../bitwig-mcp/README.md#試聴一覧で類似音を聴き比べる) を参照。

- 試聴一覧の「Bitwig へ」は 127.0.0.1 の /audition で確認。CursorTrack 自身の DeviceBank と channelId で選択を照合する。挿入・置換後はトラック名がプリセット名に追従する場合がある。6.2 Beta 3 実機で Hive → Serum 2 の置換と Undo を確認。[選択トラックへの読み込み](../bitwig-mcp/README.md#試聴一覧から選択トラックに読み込む) を参照。

- [試聴一覧のお気に入り](../bitwig-mcp/README.md#試聴一覧のお気に入り) は HTML 側のプリセット ID をブラウザで保持する。Chrome の同一プロファイル・同一ローカルファイルで再起動後の復元を確認。別のブラウザや別パスへの移行には JSON バックアップを使用する。

- [試聴一覧と Bitwig Favorites の同期](../bitwig-mcp/README.md#bitwig-favorites-と双方向に同期する) は /audition/favorites で照合した保存版に限定。6.2 Beta 3 で UI スレッドの EsT と pjD による追加・解除と元の登録への復帰を確認。変更がない初回も「一致を記録する」でブラウザに次回の基準を残す。

- [試聴一覧のコレクション同期](../bitwig-mcp/README.md#試聴一覧のコレクションと双方向同期) は 6.2 Beta 3 で mw.Daj().eKB() のうち oh かつ Daj() が false の通常コレクションを列挙し、gfE(String) で既存名を照合する。DkT(String,int) は既存名で色を変更するため作成直前も重複を拒否。既存の登録・解除は UI スレッドで Favorites と同じファイル参照 API を使用。Jackson 3 で省略可能なリクエスト項目には Boolean を使う。
- Bitwig 6.2 Beta 3 の通常コレクションは UI スレッドで on.DkT(String) により改名、mw.EsT(on) により削除できる。on.VbI().VbI() の Path から変更前に退避する。macOS の検証では改名後も fileKey と作成時刻は一致した。これらは改名候補の照合に使い、確定前には対象の種類、名前、内容、改名先の空きを再確認する。
- 試聴一覧の一括同期では FavoriteSync の使い切りトークンが次のプレビューで置き換わる。各操作の直前に再プレビューし、対象 ID・統合結果・差分を確認してから適用する。Bitwig 側の削除と新規作成が同時に起きた場合は改名の可能性もあるため、対応が不明な行は初期選択から外す。
- お気に入りと全コレクションの統合同期では /audition/collections の確認画面から、お気に入りのプレビューと確定だけを /audition/favorites に送る。お気に入りは通常コレクションと独立した1行として扱い、個別同期と同じ保存先・同期基準を使用する。
- 自動同期は同一ループバックオリジンの確認画面で Web Locks により重複開始を防ぐ。変更がない場合も前回の同期基準と照合済みの所属が違えば保存する。改名時は次巡で所属を再照合する。Safari のローカル試聴一覧はファイルを直接開いた場合に検索表示を確認し、macOS の WKWebView で file の postMessage 送信元は null を確認した。
- この環境ではプリセット選定に Safari を操作せず、[AI エージェント向け検索](../bitwig-mcp/README.md#ai-エージェント向けの日本語プリセット検索) を使用する。`preset_search` に `{"view":"agent","query":"明るくて余韻が短いプラック","has_preview":true,"limit":5}` などを渡す。interpretation の keywords と evidence を確認し、選んだ ID を `preset_id` のみで再検索すると詳細や保存版のパスを取得できる。semantic_score は測定値を使った順位付けで、音源指定には plugins を利用できる。
- [感覚タグ](../bitwig-mcp/README.md#音響特徴量と感覚タグ) は preset_search の audio_tags に複数指定すると全一致。query は順位付けに使う。agent の tone_tags と evidence で選別し、preset_id だけで tone と acoustics を取得できる。減衰未観測・LUFS ゲート未満の null はゼロにしない。ローカルの preset-agent.jsonl は一括反映時のスナップショットで、更新手順は README 参照。
- [ジャンルと役割による推薦](../bitwig-mcp/README.md#ジャンルと役割によるプリセット推薦) は preset_recommend に genre と role を渡す。候補一覧は action=list、質感は description、必須タグは audio_tags、除外は avoid、Favorites の順位加点は prefer_favorites。rank と音響的な fit は別。選んだ id は preset_search の preset_id に渡す。実曲を解析せず測定済み保存版を推薦する。

- [推薦候補の連続試聴](../bitwig-mcp/README.md#推薦候補の連続試聴) は `preset_audition_batch` に `recommend` か順序付き `preset_ids` を渡す。ゲイン上限に合わせて共通目標が下がる場合は応答の `target_lufs` と比較する。各区間を FFmpeg の `atrim=start_sample=開始フレーム:end_sample=終了フレーム,asetpts=PTS-STARTPTS,ebur128` で再測定し、実機の3候補とも −21.7 LUFS を確認。連結全体には候補間の無音が含まれる。

- [試聴後の評価と採否](../bitwig-mcp/README.md#試聴後の評価と採否) は明示された評価を試聴区間の id に対応させて preset_rate に渡す。用途別なら genre と role を両方指定。推薦と連続試聴の feedback.points は順位への補正で、fit は不変。use_ratings=false で比較できる。実環境での確認には action=history を使い、テスト評価の保存は一時 DB の PresetRateToolTest で行う。

- [未評価の類似音色へのパーソナライズ推薦](../bitwig-mcp/README.md#未評価の類似音色へのパーソナライズ推薦) は preset_recommend と preset_audition_batch の recommend に unrated_only=true を渡す。inferred_preference は推定の補正、feedback は直接評価。personalization_strength=0 との順位差を比較できる。実履歴が空のときは no_signals で補正なし。一時索引の仮評価による順位変化を確認済み。

- [評価履歴から好みを分析する](../bitwig-mcp/README.md#評価履歴から好みを分析する) には preset_preference_profile の group_by=genre_role を使用。genre と role は片方だけでも絞り込める。実機の履歴が空なら no_ratings。一時索引で高評価と低評価が各3件ある2用途の比較を確認。comparison と unique_presets を見てから、tone_deltas と tags の delta_pp を解釈する。

- [用途別の好みを推薦に自動反映する](../bitwig-mcp/README.md#用途別の好みを推薦に自動反映する) には preset_recommend または preset_audition_batch の recommend を使用。正負各3音色以上を満たす範囲を exact、role、genre、overall の順で選ぶ。preference_profile.attempts と scope を確認し、profile_fallback=false で完全一致だけに限定、profile_strength=0 で補正を解除。索引コピーで4範囲を検証済み。実機の履歴0件時は scope=none。

- 検索で0件の場合は preset_search の interpretation.keywords を確認。「少し明るいパッド」は「少し」が必須語になり0件。「2000年代のJazz House風のエレクトリックピアノ」は年代とジャンルが必須語になり0件。genre と role を preset_recommend に分離すると候補が得られる。optional_keywords の一致は各候補の evidence.keywords で確認し、年代を保証しない。

- 初代 Serum の保存版は `preset_search` に `{"plugins":["Serum"]}` を指定する。試聴未作成の保存版も検索する場合は has_preview を省く。Serum 2 は別指定。初代の .fxp は対象外。

- ZENOLOGY は `preset_search` に `{"plugins":["ZENOLOGY"]}` で内蔵と Bitwig 保存版、`{"format":"zenology"}` で内蔵のみ。2.0.9 のローカル CSV から `preset_index` の refresh で4,217件を登録。内蔵は has_preview を省き、bank と bank_slot を BROWSE で参照する。音響条件や直接ロードが必要なら試聴済みの保存版を使う。

- ZENOLOGY の VST3 Contents/Resources/Patch と /Library/Application Support/Roland Cloud/ZENOLOGY の .exz・.sdz は、VEXP ヘッダーの [18,24) が ID、[32,56) がバンク名（末尾空白を除く）。32件でユーザー側の .fzi ファイル名と一致。付属 SoundList PDF は pdfplumber の find_tables でヘッダー列と番号行の座標を組み合わせ crop する。Tone Name と Drum Kit Name が対象。番号は種類ごとに重複する。Drum Kit Name に Category 欄がない場合は表種別を別途保持する。

- macOS の ZENOLOGY Pro 2.0.9 は AU の FactoryPresets が -10879、BROWSE は AXUnknown。独立ホストで NSView.dataWithPDF(inside:) と PDFKit の文字列を使うと BANK、番号と NAME、MODEL、CATEGORY を取得できる。VST3 はコンポーネントとコントローラーを接続し、getState → setComponentState で同期、初期化を待ちエディターを開いた。ウィンドウサイズをビューに合わせ、BANK/CATEGORY All、BANK 昇順で31行を30行刻みで走査。RATING が末尾に移る場合がある。境界行・バンク別連番・同一キーの一致を検証する。AU と VST3 で内蔵12バンク4,217件が一致し、各 .fzi サイズは 24 + 8 × 件数。追加バンクはファイルがあっても一覧に出ない場合がある。

- Serum 系は今後 Serum 2 を優先する。Serum 2 の .SerumPreset は plugin_preset_export や VST3 setState へ直接入力できない。専用ホストで Serum 2 エディターへ読み込んで processor と controller を取得し、両方を再読込できた。読み込み失敗時に直前の音色が残るため、controller の selectedPresetPath を元ファイルと毎回照合する。既存 .bwpreset は内包 .vstpreset の controller にある selectedPresetPath と presetHasBeenEdited で改名済みの未編集音色も判定できる。

- ZENOLOGY Pro 2.0.9 の内蔵音色は独立 VST3 ホストの BROWSE（BANK/CATEGORY All、BANK 昇順）で選択できる。先頭へ戻し CSV の0始まり行番号分をスクロールして先頭行を選択、選択表示のバンク・番号・名前を照合して IComponent.getState を取得する。PDFKit の文字列順序は固定でない。12バンク15件の状態を確認。VST3 クラス ID 324755DF8FDF4788B4CE5B70A8037EC4、Comp のみの .vstpreset を作り、空トラックで plugin_preset_export に渡す。4件で .bwpreset 内の plugin-states/*.vstpreset の Comp が元の163,228バイトと一致。device_manage replace_preset → device_preset_save 後も一致。既存2件は独自編集の可能性があり上書きしない。出力は .vstpreset.bwpreset で preset_category は空。バンクID・番号で区別し、音色名の / を安全な文字に置換する。全件の連続動作は未検証。

- Serum 2 の追加保存版は preset_search で plugins=["Serum 2"]、format="bwpreset"、bank="Factory" または "Packs" で分離できる。試聴の再測定中はキャッシュと索引の更新時点が異なることがあるため、ジョブ完了後に両者を再取得して WAV と測定値を照合する。633件で照合済み。

- ZENOLOGY 2.0.9 内蔵全4,217件で独立ホストの選択と別インスタンスへの状態復元を確認。PDFKit の選択欄で番号と名前の間にモデル名が入る2例があり、バンク・番号・音色名・分類を個別に照合する。Bitwig 6.2 Beta 3 で作成した ZENOLOGY 用 .bwpreset をひな型に、Comp、参照先 UUID、revision_id、音色名、ヘッダーの preset_category と本体の文字列フィールド 0xa1、オフセットを更新した。4例で Bitwig 再保存後も分類・Comp が一致。保存版は preset_search に `{"plugins":["ZENOLOGY"],"format":"bwpreset","bank":"PRST_"}` を指定すれば元からある直下2件を除ける。カテゴリーは CSV の原表記を使用。

- 旧 Serum の FXP は Serum 2 VST3 のエディターで読み込める。既存 controller の selectedPresetPath は S1 Presets のシンボリックリンクを解決して照合し、編集済みはパスだけで重複扱いしない。保存版の追加分は preset_search で `{"plugins":["Serum 2"],"format":"bwpreset","bank":"S1 Presets","has_preview":true}`。独立ホストでの試聴は cat140 の MIDI を使い、ピークをそろえた別の render_revision で登録したため他音源との類似検索は same_recipe=false を使う。BASS - BBBAKA、BASS - Zenshin は通常打鍵と広音域で無音、Macro 1 を77%にして発音確認。

- ZENOLOGY 2.0.9 保存版の試聴は独立 VST3 ホストでコントローラーと状態同期後に有効化し、各 Comp を復元して getState の完全一致を確認。ドラムは音の出始めが欠ける場合があり、無音区間を先行処理したテイクと各打音を比較した。PRST_E 0197 は range で発音、余韻の長い音色は30拍・64拍で再測定。保存版は `{"plugins":["ZENOLOGY"],"format":"bwpreset","bank":"PRST_","has_preview":true}` で4,217件。パッドは category に Synth Pad/Str、query に「広がりのある」など測定条件を指定する。試聴はピーク約−6 dBFSに揃えたため、音量は試聴用の値。

### VPS Avenger 2.5.3 の音色名検索

- 一時 AU ホストでは FactoryPresets が -10879、GL 表示は AX 子要素と PDF テキストなし。専用ウィンドウの CONTENT でパックとカテゴリを順に選び、右列のスクロール範囲を重ねて文字形状を照合できる。カテゴリは左列を使う。Instruments などで音色名の接頭辞が複数ある。I と l、空白は要確認。
- ローカルの ~/.bitwig-mcp/avenger-browser-2.5.3.csv は bank,category,name の UTF-8。preset_index refresh 後の format=avenger は個別音色、plugins=["Avenger"] は保存版も含む。Plucked → pluck、Bells → bell、Voice → vocal、Effects → fx を検索時に対応づける。bank は部分一致なので Factory に Factory 2 も含む。パック用 .bwpreset の試聴やパスは個別音色へ流用しない。
- Avenger 2.5.3 VST3 の独立ホストで CONTENT の行をダブルクリックするとロードできる。1クリックでは行だけが選択される。パック切替後に左右のスクロールが残るため、パック・カテゴリ・行とロード後の上部タイトルを照合する。画面の ◀ で前のパックの末尾へ移る例あり。キーボード左矢印の合成イベントでは再現しなかった。
- 5パック先頭と末尾の計10件で getState の Comp をクラス ID 6B417564564E47435752505241766772 の .vstpreset に入れ、空の楽器トラックで plugin_preset_export が成功。出力は .vstpreset.bwpreset となる。内包 Comp の完全一致と別ホストの表示名を確認。device_manage replace_preset で2件を読み戻し、再保存後の Comp は変化したが復元名は一致した。再保存の成否をバイト一致だけで判定しない。
- Avenger 2.5.3 の保存版は VPS Avenger/<パック>/<分類>/<名前>.bwpreset。実機の plugin_preset_export で作った同一バージョンのひな型に、Comp、VST3 のリスト位置と長さ、参照 UUID、revision_id、音色名、preset_category、本体 0xa1、オフセットを反映。個別保存版を検索するには plugins=["Avenger"] と format=bwpreset を指定し、直下5件はパック名の bank で除外する。保存版の bank はパック/分類。検索結果の総数には元のカタログも含む。
- 連続切替中は画面の更新と状態取得がずれるため、保存ファイルの Comp を別ホストで復元しタイトルまで照合する。XX Run Midiwars は前後移動で選べず、行の直接ダブルクリックでゲーム画面が開く特殊項目。カタログの SY Hardsyree は復元タイトルが SY Hardsvree。ファイル名はカタログ表記を採用した。
- 保存版の試聴は個別の .bwpreset から VST3 Comp を取得し、2.5.3 の独立ホストでロード後60msと停止状態8192サンプルを経てオフライン発音できた。140 BPM、44.1 kHz・24 bitステレオ、ピーク約−6 dBFS。SQ DidgerBambule は MIDI 60 では無音、36で発音。FX Demo FX は複数音域を使用。AR Electric Love Part 1 (Vocal)、BA Acid Liner 1 (arp)、BA Bit-Worx (arp) はノートオフ後も反復し、末尾120msをフェードしたため自然な余韻の比較から外す。試聴は format=bwpreset、has_preview=true で検索。avenger-253-v1 の manifest.json と Avenger-analysis.csv に対応を記録。
