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

- [0.26.0 制作ツール](../bitwig-mcp/tools/STUDIO_TOOLS.md) はCLIと `python3 bitwig-mcp/tools/bitwig-mcp.py stdio` で既存の拡張に51件を追加する。拡張HTTPの登録件数とは別。0.25.0で251件＋51件、既存midi_humanizeのスキーマ保持と両方の呼び出しを確認した。doctorのworkflow_count、tool_count、running_versionを個別に照合する。
- PolymerではADSRのモジュール番号とRemoteスロット順が一致するとは限らない。GRID/1/ADSRのcontrolsでアンプ側を解決する。PolysynthとFM-4には％表示のエンベロープがある。Nativeの初期化でも既存の自動化を保護する。
- 低音の同時発音検査ではDrum Machineを除外する。ノート時間はコンテンツ基準。オフセット、ループ、意図的なレイヤーがある場合は検査結果だけで修正しない。

- [Polysynth の音色作成](../bitwig-mcp/README.md#polysynth-の音色作成)。実機 UUID a9ffacb5-33e9-4fc7-8621-b1af31e410ef。OSC1OCT と OSC2OCT は 0/1/2/3/4 が 32′/16′/8′/4′/2′。OSC1_UNISON_VOICES と OSC2_UNISON_VOICES は TJI の整数制御。内部 FX は挿入時 EFFECT_CHAIN、polysynth_patch の読取パスは FX/番号/UUID/CONTENTS/項目。Classic LFO の RATE_BEAT は 3 が 1/4、4 が 1/8。ADSR→F1FREQ 深度29の保存再読込を確認。

- [Polymer の操作例](../bitwig-mcp/README.md#polymer-の挿入と音色編集)。実機 UUID 8f58138b-03aa-4e9d-83bd-a038c99a4ed5。Yy1 の5項目と SoY→RXB→frz→xFN の割当先に、BQx（Grid）と BcB（モジュレーター）の RXB→TJI を追加。重複は同一オブジェクトで判定し、現在の modules.controls からパスを引く。実機で Wavetable＋XP＋Macro＋Random は95項目、Notch は11。Random の時間単位 Hertz、RATE 内部値−0.5 は表示0.32。Macro→Random Amount→PhaseMod と Index を確認。PID の Poly Grid アクションと変換後の UUID 照合、Undo で Polymer に戻ることを確認。
- [Polymer の Companion 試聴](../bitwig-mcp/README.md#polymer-を-companion-で試聴する)。preset_index refresh のキーは Polymer/packages/… と Polymer/library/…。実ファイルは PresetIndex.Entry.file で解決。preset_preview に単音専用プロジェクトで MIDI60、velocity80、140 BPM、4拍、12拍まで、トラック−12 dB、revision polymer-c4-v80-140bpm-minus12-v1 を使い233件成功。リポジトリ直下の ./audition preset Polymer で10件表示、切替とMCP同期済みを確認。
- [ネイティブプリセット名指定](../bitwig-mcp/README.md#標準デバイスのプリセットを名前で読み込む)。native_preset_search は BitwigPresetDescription.Format.read と Eu1.acJ で device_uuid / device_id を照合する。インストール済みパッケージと標準ユーザーライブラリの .bwpreset が対象。device_nested_insert の preset は名前か返却キーを使う。同一デバイス内で同名ならキーを指定する。
- Scrawl の CrA.xxZ().FU() で独立したカーブを作り、Ik.DkT(位相,(振幅+1)/2,曲率) で点を並べて CrA.DkT(QsY) で反映。点は VbI の gDu、DkT、gfE。中央の同位相2点と正負の曲率を実測。共有FX挿入は BitwigNestedDevices でファイルを選び、UUIDとaG_の名前を確認。Delay+ PATTERN 2 は Ping L、Smooth Verb の REVERB_TIME は log10(秒)。
- Instrument Layerに複数のPolymerがある場合は polymer_layer の layer_index で先頭の子を指定する。Scrawlはリモートページがなく、Low-pass MGのCutoffがREMOTE/2、WavetableではREMOTE/3。必ずswap後にmodules.controlsで解決する。LFOは16th note＋SyncでRATEにlog10(0.25)を渡すと表示0.25。tools/polymer_lead.py --fx は2台の子と親FXを構築する。
- Polymer の Wavetable は unison_model と phase_mode を波形の列挙値から取得。Unison の有効IDは 1/3/5/7/16。Low-pass LD の Slope はラベル "12"/"18"/"24" と数値ID 2/3/4 を区別する。POST_FX の Distortion は FX/番号/UUID/CONTENTS/DRIVE。変換前にフィルターのモジュールパスを控え、Poly Grid 変換後の grid_add_oscillator で Bitwig の Alt 挿入を使う。元信号と Sawtooth → Mixer → IN の接続を実機照合済み。
- Multiband FX-3 の Qbi.fab は空帯域を列挙しない。JN で空の LOW_CHAIN、MID_CHAIN、HIGH_CHAIN を取得し device_nested_insert で Tool、Distortion、Amp、Reverb を挿入できる。

- 0.25.0 の doctor は FinishingTool 56件とシンセ初期化・ミキサー・オートメーションの5件を照合する。配置一致でも稼働版は旧版のままの場合がある。未保存タブを保護し、本体再起動後に running_features_match を確認する。
- [0.25.0 操作例](../bitwig-mcp/tools/PRODUCTION_ACTIONS.md)。合成WAVで reference_compare はリファレンス側を6 dB下げるとLUFS差が約−6、区間比較ではAB.wavとcompare.htmlを生成することを検証済み。試聴ページと番号付きWAVは同じ場所で使う。

- [0.23.1の挿入待機とミキサー](../bitwig-mcp/README.md#ミキサーの一括取得とプラグインのロード待ち0231) は合成テストで検証。device_insert の wait_ready=true で ready=false の場合も挿入済み。inspect で再確認する。mix_analyze の allow_partial=true は照合済みトラックのみを比較し、retry_tracks は同一区間の再試行に使用する。mix_balance は全件成功時のみ提案する。

- [制作工程の5機能](../bitwig-mcp/tools/STUDIO_WORKFLOW.md) は JDK 21 の StudioWorkflowTest で合成 WAV、MCP AudioContent 添付、目標未達時の出力抑止を検証できる。配置済みのファイルと実行中の版は別に確認する。再生中の配置後は旧版のままだったが、完全再起動後に project_snapshot と tools/list で 0.21.0 と追加4ツールを確認。実機では Peak Limiter → Tool の構成で master_finalize の目標未達・job_cancel 時に全リミッター値が復元され、出力先は作成されなかった。

- PHAZ6・DENS8 の CLAP は device_insert に name と format=clap を渡す。inspect の plugin_id は clap:audio.phaz6.synth / clap:audio.phaz6.dens8、plugin_status には版も付く。実測303 / 143項目。DENS8 CLAP は Editor State と32経路が公開され、3モードの切替と実効値の読取りが可能。VST3 との差は view_available と routes_available で判定する。

- [DENS8 v0.7](../vst/dens8/docs/bitwig-mcp.md) は DENS8 Edge を追加。Java は edge_available と values.Dens8Edge で判定し、経路の復号は拡張前が2400段階、追加後が2600段階（いずれも空の0を別に持つ）。VST3 と MCP は一緒に更新する。Pedalboard は145項目。Bitwig実測は110項目（既存104＋4ノブ＋View＋Edge）。withAutomatable(false) の Editor State と経路32枠が plugin_parameters に存在せず、view_available と routes_available は false。dens8_get_view の view は選択値であり、実画面の証明にはならない。LAB の Compare EDGE では A がマクロ合算後もゼロ。

- [DENS8 v0.6.3](../vst/dens8/docs/bitwig-mcp.md) の C++ は既存108項目＋表示2＋経路32。Pedalboard は144項目。Bitwig の数は実測し、名前の一意性で判定する。画面選択とエディターの状態は音色比較から除く。経路は 0 が空、1〜2400 が MacroRoutes の符号付き深さと対象。GUI権限は editor_visible から推定しない。

- PHAZ6試聴中のプロジェクト切替でノートオフ確認が失敗し、戻してからもrestore_idが得られるのに復元がタイムアウトした例がある。実機比較では操作前の公開値をプロセス終了後も参照できる形で一時保管し、プロジェクト名とエンジンを再確認する。

- PHAZ6 v0.9.13 は plugin_parameters の PHAZ6 Pluck にノブ値/100、PHAZ6 Bypass Pluck に1で個別バイパス。値変更後に phaz6_inspect で最新IDを取得して phaz6_audition。選択直後の値に戻し phaz6_preset_restore で全303値一致。

- [DENS8 v0.5](../vst/dens8/docs/macros.md) は ANALOG LAB の MACROS → Add starter routes で旧音色に推奨経路を追加できる。plugin_parameters で従来104＋4ノブの108項目。arrangement_track_automation の list_parameters で4経路を確認し、0〜2拍を直線補間して全ノブの表示追従と基準値不変を確認済み。検証用レーンは最後の点を消しても0拍目が残ったため、空の別プロジェクトを使う。

- PHAZ6 v0.9.11 の比較は plugin_parameters で PHAZ6 FX Bypass のみ1（原音）→0（FX有効）とし、各回 phaz6_inspect で最新IDを取得して同じ条件で phaz6_audition。選択直後のバイパス値に戻してから選択時のIDで復元。実機で全289値一致。

- [DENS8 v0.4](../vst/dens8/docs/analog-lab.md) は Bitwig Plug-in Host ARM64-NEON の MENU → DENS8 / ANALOG LAB で開く。停止中の試聴はトラックとマスターのメーターで確認できる。plugin_parameters 全104値を比較し、Cancel・EXPERT後は不変、Apply preset 後はチェック対象の音色に変わり Recent に入る。評価は取消後も残る。

- PHAZ6 v0.9.10 の同梱FXは phaz6_preset_select 後に plugin_parameters の名前で照合する。正規化値を EQ は round(24×値)−12、Type は round(4×値)、他は round(100×値) に戻すと FactoryEffects.inc の13値と比較できる。代表6音色で一致し、毎回 phaz6_preset_restore 後に全288値が元に戻った。

- [DENS8 v0.3](../vst/dens8/docs/bitwig-mcp.md) と PHAZ6 は SynthEdits を共用し履歴は製品別。DENS8 は正規化値を許容差 1e-6 で照合。Pedalboard で12項目の書き込み誤差は 3e-9 未満、復元後は全106項目一致。Bitwig では list で5ツールの登録を確認し、停止中の選択トラックで check_bitwig_edits.py により試聴と全104値の完全復元を確認済み。device_insert 成功直後は plugin_parameters に必要なパスが揃わない場合がある。読み込み後に check_bitwig_inspect.py を再実行して照合する。

- PHAZ6 0.9.9 の Harmonizer は plugin_parameters の PHAZ6 Harm Type（0/0.25/0.5/0.75/1）と Amount、Width、Strength で操作。値を変更したら phaz6_inspect で試聴用のIDを再取得する。変更した4項目を選択直後に戻し、選択時のIDで phaz6_preset_restore を実行すると実機で全288項目が完全一致した。

- [DENS8 v0.2](../vst/dens8/docs/bitwig-mcp.md) は再起動後に dens8_inspect を確認。check_bitwig_inspect.py で12項目が一致し、Bitwig公開104項目が不変。plugin_parameters の display_values に [0,0.5,1] を渡すと音色を変更せず表示値を検証できる。Hz・msへの単位統一と表示桁の丸めを考慮する。

- PHAZ6 0.9.4 の表示は phaz6_inspect の target_id で phaz6_get_view / phaz6_set_view（fm_lab、expert）を呼ぶ。表示は音色の revision と分離。エディター試験で双方向の切り替えと音色・マクロ維持、セッション試験でプランと復元の継続を確認。Bitwig 実機で vst/phaz6/tests/check_bitwig_view.py により初期状態とマクロ適用中の双方で往復し、表示以外の226値の一致を確認。

- PHAZ6 0.9.2 の EXPERT 実機試験では Bitwig を前面にし、Bitwig Plug-in Host ARM64-NEON のフローティング画面で Assign M1 を EG にドラッグする。BASE / NOW (Δ) は phaz6_inspect の macros の levels と照合できる。Favorites はブラウザーを開き直して件数と選択音色を確認する。

- [PHAZ6 0.9.0 内蔵マクロ](../vst/phaz6/docs/macros.md)は phaz6_inspect の macros_available を確認する。挿入直後は空のことがあり、読込後に再取得。Bitwig 公開226項目、4マクロ・54対象。route の未接続は null、編集は変更前の target と depth を渡す。check_bitwig_macros.py --play-and-revert で実機試験済み。複数 change_id は新しい順に復元する。

- PHAZ6 0.8.1 の連続試聴は check_bitwig_factory.py の --bells で検証する。Bitwig の通知は一度一致した後に逆戻りすることがある。全公開値の安定を確認し、再送は元の全値に一致した場合のみ1回に限定。選択直後の同じ音色の重複指定は同じ restore_id を使う。タイムアウト時は次の候補を選ぶ前に再取得する。

- PHAZ6 0.8.0 は VST3 と拡張が同じ builtin_pgm.zip を使用。phaz6_preset_search の preset_id は同梱のファイル名と0始まりのスロットで構成し、表示の slot は1始まり。v0.8 の選択には両方の更新が必要。旧187項目の順序・状態復元・192条件の音声は比較テストで一致した。Bitwig 6.2 Beta 3 実機では v0.8 が186項目を公開。選択結果の新しい revision で試聴し、次の候補を選ぶ前に restore_id で戻す。check_bitwig_factory.py で全186項目の復元を確認した。

- [PHAZ6 の音色操作](../vst/phaz6/docs/bitwig-mcp.md) は phaz6_inspect → phaz6_plan → phaz6_apply → phaz6_revert の順。6.2 Beta 3 の PHAZ6 0.4.1 は plugin_parameters で185件、Pedalboard で187件。86項目が両方で一致。VST3 読込時の float と整数から再計算した double に微差が出るため、復元には読み取った元の正規化値を使う。修正版を再起動後に新規2台で検証し、初回読み込み直後の OP2/6 Rate2 を含む全185項目の厳密一致を確認済み。更新後は Bitwig を再起動する。
- PHAZ6 v0.7 の試聴は phaz6_audition、保存は phaz6_save_preset。6.2 Beta 3 で .bwpreset を読み込むと device_chain_list のデバイス表示名はプリセット名に変わり、get_device_details は製品名 PHAZ6 のまま。文書側は OBw の VST3 クラス ID、コントローラー側は製品名で照合する。同名トラックでは project_snapshot が先頭を選択中として返すことがあるため、検証用トラックを別名にしてから選択位置とメーターを確認する。


- Bitwig 6.2 Beta 3 では isUsingBetaAPI() を false にすると Launcher の進捗・周回数のほか、createBrowserPanel と PopupBrowser の clearAllFiltersAction、searchText も使用不可。起動障害は Java 一時ディレクトリの bitwig-mcp.log で例外の最初の API 呼び出しを確認する。Extension Loaded だけでは成功と判断せず Server started と CLI list を確認する。非ベータ設定で MCP の 61169 と X-TOUCH MINI 専用 TCP 61179 の待受を実機確認済み。

- midi_copy_to_clipboard は API 26 の NoteStep.offset() をステップ単位で加算し、読み取り末尾の負の offset 用に1セル余分に監視する。MidiCopyTest で境界を検証。ビルドした拡張で MidiCopy.Payload を JsonMapper.shared() から JSON にし、Node で midi-copy/synthv/PasteBitwigMidi.js の validatePayload に渡して合成ノートの形式を確認できる。

- [プリセットとサンプルの自動検索タグ](../bitwig-mcp/README.md#プリセットとサンプルの自動検索タグ) は [英日対訳表](search-tags.md) からルートで `python3 bitwig-mcp/tools/build_search_tags.py` を実行し、辞書を再生成してビルドする。Java の判定規則だけを変更するときは SearchTags.VERSION の接頭辞を更新する。preset_search の query、preset_recommend の description、sample_index_search の purpose で順位に反映する。sample は楽器を instrument に指定し、tag_match_count が0なら条件内の候補にタグ一致はない。
- タグ導入時は preset_index refresh の changed が0でも search_tags は作成される。sample_index_search の楽器フィルター付き初回検索でも全素材に反映される。処理済み件数は search_tags の行数、タグあり件数は tags が空配列以外の行数で照合する。
- 自動付与の検討時は `preset-language.json` の検索方向に注意。「かわいい」から明るく軽い音を優先する規則を逆に使うと、明るく軽いだけの音に Cute が付く。検索語からの連想、`preset-profiles.json` の用途別適合度、素材ごとの測定結果を分けて扱う。サンプルの `assets.folder` は絶対パスなので、名称の照合は登録ルート配下に限定する。

- MCP のローカル接続先は `http://localhost:61169/mcp`、Codex の登録名は `bitwig_mcp`。Bitwig の「設定 → コントローラー」でメーカー `March7-code`、製品 `Bitwig MCP Server` を選んで有効にする。
- Bitwig Studio 6.2 Beta 3 の macOS 同梱 Java には `java.desktop` がない。macOS では PNG レンダラーを必要時に生成する。MIDI 挿入は `java.base` で PPQ の標準 MIDI ファイル（形式 0・1）を読み取る。
- Bitwig 6.2 Beta 3 のアレンジャー読み取りは、ドキュメント固有の `nis()` と `EsT(Runnable)` を使用する。書き込みは `uIz()` → `cyZ.appendChanges(Runnable)` → `finally hIy()` の編集トランザクション内で行う。これらは Bitwig の内部 API なので、Bitwig 更新時に実動作を再確認する。
- `arrangement_import_midi_notes` の引数は絶対パスの `midi_path`、0 起点の `track_index`、四分音符単位で 0 起点の `start_beat`。ノートの音程、拍位置、長さ、チャンネル、ベロシティを取り込み、テンポ、拍子、CC は適用しない。対象はインストゥルメント／ハイブリッドトラック。既存クリップと重なる挿入は拒否する。実プロジェクトで 172 拍への挿入と 89 ノートの独立読み取りを確認済み。
- `sampler_get_average_pitch` は 6.2 Beta 3 の Sampler 内部解析を使用する。無音でもネイティブ平均が補間値を返すことがあるので、信頼できる非無音フレームを確認する。Tuner のライブ出力は `utility_device` の `read_tuner`。
- Sliced の分割方式 pitch は分割基準。BitwigSamplerSlices.meanPitch は素材先頭から全長を指定し、スライス別の音高や解析カーブは返さない。平均ピッチの実機確認記録は Single のみ。Grid Sampler の Pitch Out は再生位置の解析値。

- 右側ブラウザーパネルは Controller API 26 の `createBrowserPanel()` で一度だけ生成し、`Application.focusPanel("BROWSER")` で表示する。ソース名は `allSources().names()` の表示言語に従う。日本語 UI では「サンプル」で検証済み。
- BrowserPanel の `createFilterBank()` で各表示セクションと候補を取得できる。検索時の解除は `clearAllFiltersAction()` を使う。6.2 Beta 3 では個別ワイルドカードを選ぶと要約が解除されても結果が残る場合があった。

- サンプル検索索引は `~/.bitwig-mcp/sample-index.sqlite3`。Bitwig 6.2 Beta 3 の設定済み Sound Content Locations は内部設定モデルから読み取る。Sampler の平均ピッチはローカル素材の絶対パスで照合して索引へ追加できる。
- sample_index_search の folder は memberships.root との完全一致。登録ルート配下の未登録サブフォルダを指定しても絞り込めない。下位フォルダ名を必須にする場合は required_terms を使う（ファイル名も一致対象）。[検索条件](../bitwig-mcp/tools/SAMPLE_SEARCH.md)を参照。
- sample_index_search の library=sounds は既定で ~/Documents/Sounds。初回の拡張検索で既存索引の名前から属性を補完する。purpose は拡張条件付きでは順位付けのみ。楽器・種別・BPM・キーは専用の引数で指定する。FM と Producer Loops は判定から除外。再起動後にチャットの引数表示が古いときは、bitwig-mcp で `python3 tools/bitwig-mcp.py list --schema` を実行して稼働版を確認する。表示が旧版でも新条件の検索に成功した。
- [Phase 2 音響検索](../bitwig-mcp/tools/SAMPLE_SEARCH.md#音響解析と類似検索) は sample_index_register 後に sample_index_analyze で差分解析する。limit=0 は状態照会。再起動後にチャットの一覧に新ツールがない場合も、付属 CLI の call sample_index_analyze で実機の状態照会に成功。JDK 21 の AnalyzeSamples.java で初回一括解析済み。拡張子 WAV で Ogg Vorbis の素材は先頭の OggS と FFmpeg で読み取れた。冒頭12秒が無音のステムもある。audio_tags は全一致、similar_to は測定済み absolute_path。BPM の半速誤判定があるため include_estimates は既定で無効。
- [サンプル連続試聴](../bitwig-mcp/tools/SAMPLE_SEARCH.md#連続試聴) は sample_audition_batch に search または試聴順の sample_paths を指定する。再起動後の実機で付属 CLI から検索順と A/B/A の両方を生成し、各区間を FFmpeg の `atrim=start_sample=開始フレーム:end_sample=終了フレーム,asetpts=PTS-STARTPTS,apad=whole_len=19200,ebur128=peak=sample` で照合できた。48 kHz の短音は測定時のみ400 msまで無音を足す。試聴番号は segments の position から absolute_path を引く。
- [選択素材の読み込み](../bitwig-mcp/tools/SAMPLE_SEARCH.md#選択した素材を読み込む) は sample_load に absolute_path または manifest_path と position を指定。Phase 3 の実際の試聴一覧2組8区間で元パス一致を確認。古い一覧は試聴時のサイズと更新日時を含まない。drum_pad は list_tracks、sampler と pad_sampler はアレンジャーの番号を使う。
- sample_load の drum_pad は requested の後に drum_machine の list（project_name は省略）で occupied と first_device を確認する。pad_sampler の置換後にもパッド名が以前のまま残る例があるため、drum_pad_sample の sample_path で照合する。メインの Sampler は device_manage の resource_status で sample_name を再確認できた。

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

- Sylenth1 3.0.7.3 は VstW 内の FBCh を VST3 で復元できる。3031 と3045を読み込み、getState で3045に揃えた。展開後の16バイト目からのリトルエンディアン整数が0始まりの選択位置。各音色の全パラメーターは浮動小数点値で照合する（符号付きゼロの差あり）。Bitwig の保存版には Comp と空の Cont を保持。両版各1件で Bitwig 再保存時の選択位置・音色データ一致を確認。
- Sylenth1/FXB 以下はバンク名と1始まりの番号で元の音色と対応する。試聴は sylenth1-fxb-v1 の manifest.json と Sylenth1-analysis.csv を参照。BS Simple Bass 01 は弱打32で発音。FX Noise [BDG] は保存時の Osc A1 Volume が0なので試聴・解析のみ50%にした。SFX Infinite perception [AoF] の余韻は測定下限。
- 長いオーディオクリップを分割せずに区間採譜する場合、arrangement_export_audio の mode=stems で指定範囲を新規ディレクトリに書き出し、対象ステムと長さを照合できる。空の配置先は device_chain_list の track_name と track_index で確認し、arrangement_import_midi_notes の clip_length_beats で末尾の休符を含めた長さを指定可能。実機で32拍を読み戻して確認。
- arrangement_transcribe_to_midi の付属クライアントはこのツールだけ既定720秒。配置先は一意なトラック名で指定し、既存クリップに重なる範囲を拒否する。固定リンク ~/.bitwig-mcp/neuralnote の instruments と、ビルド済み拡張の Java からの一時 WAV 採譜を確認。実機で5〜6小節の音声を16〜24拍に配置し、重複拒否も確認済み。verified は配置の検証。音価は arrangement_get_note_clips の detail=notes と出力 MIDI を比較する。エージェント側で応答が途切れたら再実行の前に配置先を読み戻す。
- get_track_details に track_target=track と list_tracks の track_index を指定すると muted と soloed を取得できる。ステム比較は事前に両値を確認し、変更は比較後に復元して読み戻す。個別の音源がグループと同じステムに入る場合があるため出力ファイル名だけで判断しない。

- KORG M1 2.4.1 の /Library/Audio/Plug-Ins/VST/M1.vst/Contents/Resources では先頭12バイトの末尾NULと空白を除いて音色名を取得。preset_prog.bin は順に178バイト×1350、1869×100、178×2200。preset_combi.bin は206×1350、15158×50、206×1100。埋め込みキットは別候補に数えず種別と位置で識別。0x7f を含む25行は表示要確認。

- M1 検索は preset_search の plugins=["KORG M1"] または format=m1、bank は Program / Combination、音色名は search_mode=keyword。preset_index refresh で VST の2ファイルを直接登録。導入版の独立 Java と再起動後の実機 preset_search で piano が153行と98行、M1HousePiano と FilmScore 各1行。

- M1 2.4.1 の独立 VST2 ホストでモードごとに100枠を公開。初期 FilmScore、effSetProgram(1) で Pankala、PROG 切替後の同操作で Piano 16、PROG の BROWSER → SEARCH → K01 01 → OK で M1HousePiano。effGetProgramName と MIDI 60、強さ96、44.1 kHz、256フレーム単位、出力1+2の非無音を確認。検証時はデモ表示（音色保存不可、20分制限）。同名レコードの特定にはカードと番号の照合が別途必要。

- M1 2.4.1 の認証表示はホストの起動形式にも依存した。単体のコマンドライン実行では VST2 / VST3 とも DEMO、同一ホストを固有の Info.plist を持つアプリバンドルにして署名すると通常画面。今回の環境で再認証せず両モード20分超の出力に成功。独立ホストの DEMO 表示だけで再認証の要否は判断できない。
- M1 は M01〜M21、K01、T01〜T11 の各カード選択後に effSetProgram(99) と effGetProgram で上限を照合し、番号と effGetProgramName を確認。M01〜M03・M19〜M21 は各100、それ以外の M は各50。K01 は Program 100 / Combination 50。T はファイル内100枠刻みで Program は100,20×10、Combination は100,23,20,26,20,20,24,20,20,20,20。0x7f は取得名で <、~ は >。実機で選べる3463件の WAV と解析・対応表は ~/.bitwig-mcp/preset-previews/korg-m1-241-v1/。has_preview=true で検索する。ノート60、強さ96。Wait...... は発音が1.4秒後なので約10秒保持した。

- KORG M1 2.4.1 は独立ホストの effGetChunk(0) が m1a 形式で、Bitwig 6.2 Beta 3 の VST3（5653544B4C4D316D3100000000000000）の Comp にそのまま入る。エディターを初期化して別インスタンスで全3463件の状態復元名と番号を確認。Bitwig で再保存した2件も展開後の Program（3503270から1869バイト）と Combination（3472960から15158バイト）がそれぞれ一致。M1 保存版は旧検索 ID のまま [preset_load](../bitwig-mcp/README.md#検索結果を選択トラックに読み込む) で使用する。対応表は KORG M1/.loads.json。試聴済み M1 の loadable と full の preset_path、試聴一覧のリンクを導入版の独立 Java と Node で照合した。

- 再起動後、付属 CLI で preset_search → preset_load の dry_run と実機の挿入・置換に成功。M1 の device_chain_list は保存版のファイル名由来の名前、preset_load の previous_device は M1 になる例あり。試聴一覧は GET で確認画面を表示。

- Sylenth1 の発音設定は plugin_parameters の一覧で Mono Legato、Polyphony、Porta Mode、Porta Time を探し、各 parameter の display_value で判定する。実機で Polyphony の正規化値 0.1875 は表示 3。必要な同時音数は arrangement_get_note_clips の notes から異なる音高の重なりを数え、境界の微小な丸め誤差を除く。

- 保存版と挿入後の plugin_parameters は同じ音色名でも異なる場合がある。Companion の候補一覧は保存版、現在値は選択トラックを対象にする。Avenger の PITCH ごとの Porta 設定から同時発音数は確定できない。

- plugin_parameters の display_values は1回最大16件。Serum 2 の Porta Time は正規化値 0 の表示が 0.0 ms。arrangement_get_note_clips の content_beat は素材の位置なので content_start_beat、duration_beats、loop を併用し、muted と truncated を確認する。

- preset_search の voice_mode、min_voices、glide は preset_voicings の保存版だけを照合し、未知の発音上限とグライドを各条件の判定から除外する。Bitwig 起動中でも JDK 21 とビルド済み拡張で tools/SearchPresets.java に同じ JSON を渡して確認できる。Hive の .h2p は native/hive/ または native/hive_user/ と locator、M1 の保存版は .loads.json の ID を使う。

- preset_search と preset_recommend、preset_audition_batch の recommend は cursorTrack.position または track_index で対象を特定し、ミュート・ループ・トリミング反映後のノートを解析する。起動直後に選択情報が未確定だと target_midi.kind=unknown になる場合があり、プロジェクト読み込み完了後に再照会する。match_midi=false で元の順位を比較できる。

- sample_targets は選択トラックの空パッドを drum_pad、読み込み後の同じノートを pad_sampler として返す。合成 WAV 2件でノート36の初回読み込みと置換を確認。置換後も pad_name は旧名のまま残ることがあるため、sample_path と sampler_index を再取得する。

- [検索から Companion まで](../bitwig-mcp/README.md#検索してそのまま-companion-で試聴する) は、ルートの `./audition sample kick` または `./audition preset "Kawaii Future Bass" Pluck` で tools/list を省きバッチを直接呼ぶ。ジャンルなしの `./audition preset "明るいパッド"` はプレビュー付きの検索結果を同一セッションで試聴に渡す。`--search-only` は検索だけを実行する。別途検索済みなら `sample_paths` / `preset_ids` を渡す。再起動後の実機で両バッチの自動表示を確認。Companion の manifest 設定と応答の manifest_path の一致、CGWindowListCopyWindowInfo の画面上の同アプリのパネルを併せて確認する。プリセット索引は起動時に行データを先読みし、索引・ルートの変更で再読込する。WAV と元ファイルは検索時にも確認する。

- SV2 v4 では synthv_list の bound を確認し track_name / source_track で歌詞を扱う。初回のみ synthv_bind で channelId を登録しホスト内保存する。登録前は自動起動時にパネルの先頭12桁を synthv_list の ID と照合する。手動なら1台ずつ起動して増えた ID を照合する。順序は不定。synthv_get_notes、synthv_set_lyrics、synthv_copy_lyrics は通常 VST3 2.3.1 の両画面を閉じた状態で確認。既定はプレビュー、変更後は別呼び出しで対象範囲を再取得する。

- SV2 通常 VST3 2.3.1 で plugin_parameters は確認した3台すべて空。list_tracks と device_chain_list の番号はグループ行の有無でずれる。Bitwig の Channel.channelId() は API 20 以降のチャンネル UUID。SelectedPresetTarget の利用例には音源／ハイブリッド制限があり、オーディオトラックの照合には別途 channelId を観測する。
- synthv_retake は single と range のどちらも、指定がなければ all（ピッチ、タイミング、声色）を使用する。対象プレビューの preview_token を同じ指定に付けて dry_run=false で実行する。

- synthv_tuning は Receiver v6 を使用する。Java と受信 Lua のメールボックス往復は SynthVTuningTest.realLuaMailboxRoundTrip で確認できる。Lua が PATH にない場合はスキップされるので Gradle の XML を確認する。復元には同じ拍範囲・vocal_modes・グループ・登録状態が必要。

- Bitwig 6.2 Beta 3 のアレンジャー複数選択は文書スレッドで ApiProject.getTarget → yQw → aMd → fsT → gDu を読み、各 timeline event の getTarget と参照同一性で照合する。arrangement_selected_note_clips で同時刻・同名の別トラック2件を実機確認。曲名やクリップ名をキーにしない。内部 API のため更新時に再検証する。

- Bitwig 6.2 Beta 3 のエディター選択トラックは document.yQw().hzB().gDu() とトラックの getTarget() を参照同一性で照合する。arrangement_selected_note_clips の selected_tracks=true で1件と複数件の取得を実機確認。クリップ選択とトラック選択は独立している。

- Bitwig 6.2 Beta 3 の選択クリップの getColor は透明でも RGB が 0 になる。getAlpha255 が 0 なら color_rgb を省略する。今回の拡張差し替えでは Bitwig 本体の再起動なしで応答の変更を確認した。

- DENS8 v0.6 の実機検証では、LAB の Cutoff をドラッグして plugin_parameters の Filter Cutoff と照合する。M1 深さ+40%・ノブ50%で BASE 258.5 Hz、NOW 1.0 kHz を確認。経路は公開108値に含まれないため、再ドロップの Update と MACROS の Target / Depth を別に確認する。試験後は経路を Clear してから元の公開値と比較する。

- DENS8 v0.6.1 は MCP 拡張の更新のみ。include_macros が true の場合だけ M1〜4 を macros に出し、変更計画は最大16項目。PHAZ6 は整数0〜100、DENS8 は連続0〜1。共通の tools/check_synth.py は既定で読み取りのみ。--round-trip と --audition は検証用の停止中トラックで使用する。plugin_set_checked は plugin_status でパスを指定した際の1回限りの対象 ID と未丸めの from が必要。登録と実機での挙動は再起動後に確認する。

- Companion のピアノロールは arrangement_selected_note_clips の editor=true で選択を取得し、edit_revision を expected_revision として送る。ノート配列は時刻・音高順なので更新・削除には note_index を使用する。拡張の配置後も旧版が editor 引数を拒否する場合は、作業を保存してBitwigを再起動し、list --schema で arrangement_preview_note と expected_revision を確認する。

- ピアノロールの一括編集は editor=true の edit_batch を確認する。batch 内の note_index は全て同じ版の元配列を使う。実機で三連符の和音を複製し、古い版の拒否と無変更を確認。三連符の開始位置は 1.333333015 などで戻るため、表示上の位置照合では浮動小数の完全一致を避ける。

- ループ編集では、選択応答の loop がない場合はクリップの反復が無効。editor=true の edit_loop_start / edit_loop_length は丸め前の値。再生開始とループ開始が一致し、全音が1周期に収まる場合だけ編集できる。実機で4拍のクリップに2拍ループを設定し、4音が比較表示で8音に展開されることと境界超過の拒否を確認。

- arrangement_selected_note_clips の editor=true で複数選択時は edit_options の各候補の版を使用。実機の2クリップで arrangement_event_expression の expected_revision と expected_curve を指定して Pan を+25%に置換、points=[]で空に戻し、他方とノートの不変を確認した。

### デバイスの挿入と基準値（2027-01-01）

- macOS の plugin_inventory は標準パスの実体、Bitwig 索引、挿入 ID を分けて扱う。内蔵索引 v25 の UUID はヘッダー表と各エントリーの両方で照合する。Bitwig 更新時は FM-4・Tool の既知 UUID と突き合わせ、未対応形式で ID を推測しない。
- 初回音源挿入でトラックが自動改名される。挿入前はトラック番号と名前、挿入後は channelId と位置、チェーン増分、名前追従を確認する。別トラックを選択したまま DENS8、Chorus+、Delay-2、Reverb を順に挿入できた。
- native_device_parameters で Delay-2 の拍数は 1〜16。列挙型のキーは定義の実 ID を使い、PxU(int) で基準値を書き Daj() で照合する。Reverb の PRE-DELAY は表示入力 ms、内部秒。Mix と残響時間を含む3値は Undo 1回で戻せる。アレンジャーのポイントがあるときは基準値編集を拒否する。
- volume と pan は setImmediately 後に別のスケジュールで読み戻す。実機で .56 が −9.1 dB、.35 が −30 %。デバイスのリモートも即時設定で Chorus+ Mix の反映を確認。継続的な変化にはオートメーションを使う。

### DENS8 ファクトリーとドラム素材（2027-01-01）
- SynthParam.h の ID、Name と ParameterList.h のシンボルを照合する。Osc1Vol の保存名は Osc1Mix、FilterKeyTrack は FilterKeyFollow。実機公開名と104項目を照合済み。FXPの段階値はホスト向けに丸める。全項目の計画と復元は SynthFactoryTest で検証できる。
- WAV の RIFF data に OggS が格納されている場合はデータ部から Ogg を抽出してFFmpegでPCM化する。登録済み909の7役で変換と解析を確認。CH と OH はそれぞれ closed_hat と open_hat に対応する。

### Prism XT
- macOS VST3 1.3.4 は Audio Module Class ABCDEF019182FAEB4270546C50725874。JUCE の VST3_AUTO_MANIFEST 有効化と出力後の再署名が有効。plugin_inventory の installed、direct_insert、bitwig_indexed を個別に確認する。挿入直後の plugin_status は0件から896件に変化した。PX 122件。検証用プロジェクトでの stdio 7ツールの再試験は [Prism XT の手順](../vst/prism%20xt/README.md) を参照。

### 単独レンダーとキット実機検証（2027-01-01）
- 同じトラックでも再レンダーでDENS8の測定値は変化し得る。解析器同士を比較する場合は track_render の同一WAVに track_analyze の wav_path と ffmpeg ebur128 を適用する。
- 空の楽器トラックでは挿入後に名前が Drum Machine に変化した。device_chain_list に出現していてもコントローラーバンクの参照が DEVICE_NOT_FOUND となることがある。再試行するのは読み取りに限定し、挿入やロードを繰り返さない。
- Prism XT の PX Easy Output は plugin_parameters の名前から求めたパスを arrangement_track_automation の list_parameters と照合して操作可能。hold と linear の再生値、track_render の無音とフェード、再読込後の点を確認。project_snapshot とパラメーター読取は別時刻なので、補間の確認には書き出しも使う。
- 修正版で空の Inst 1 に track_name を明示しても、Drum Machine への自動改名後に1回で909の7音が配置された。新規プロジェクトでは project_snapshot の audio_engine_active を確認し、必要なら対象名を照合して project_manage の activate_engine を実行する。

### ミックス支援と復元
- Dynamics と Compressor+ の入力は SidechainComponent.setSource を使い、実機では qZ.xMX().JN() と preFader/postFader のターゲットを照合できた。Dynamics の HIGH_RATIO は初期値0で1対1、0.75で1対4。接続だけでは初期設定の Dynamics は圧縮しない。
- device_chain_restore は空のチェーンの先頭へ逆順に挿入する。番号付き .bwpreset だけでは表示名も連番になるため chain.json とセットで保持する。録音アームを受け付けないトラックでは batch_apply が rolled_back を返すことを確認した。rollback_incomplete の場合は unrestored の対象を再取得する。

### MORPH CLAP

- 0.3.0 の Brostep XML は CLAP 内 Presets に同梱。Bitwig のテスト用 .bwpreset で別の CLAP 状態を試す際は、各状態に個別の .clap-preset ファイル名を割り当てて参照先と ZIP 内の名称を一致させる。同名を再利用するとトラック名だけ変わり旧値が残る例を確認。plugin_parameters で実値を照合し、device_preset_save の結果に波形名と MODMATRIX が残ることも確認する。

- 0.3.0 の CLAP は106項目、controls.txt は36項目。VowelPos・VowelQ・VowelMix・StepGlide は連続の正規化値。Q の表示値は 0.5 + 11.5 × 正規化値。旧版は4項目すべて欠けても編集できるが、部分的に欠けた場合は再取得する。旧版状態の読み込みで Mix と Glide が0に戻ることをCLAPホストで確認。
- [MORPH](../vst/morph/README.md) は audio.phaz6.morph。v0.1.0 の CLAP 単体では101項目を公開。上流の Decay はリバーブとアンプで重複するため AMP を付けて分離。vst/common/test-clap.sh morph は controls.txt の31項目を一意に照合し、正規化値を変更・復元する。Bitwig 側では morph_inspect の editable と unsupported を確認する。

### 制作機能11〜14
- Prism XT の CLAP 用 PX 122項目と5音色は tools/prism_catalog.cpp で本体の Presets.h から生成し、src/main/resources/prism/controls.tsv に収録する。再生成手順は bitwig-mcp/README.md を参照。prism_analyze の track_audio はトラック単位で後段も含む。
- MIDI直接配置と一括オートメーションの既定は dry_run。既存点と同じ拍への書き込み許可は replace。mix_auto_balance は batch_apply / batch_revert に接続する。

### 一括編集の実機検証で確認した境界条件
- 新しいオートメーションレーンは作成時に0拍の点を持つ場合がある。作成後に再取得し、指定がなければ保持、同じ拍の更新は既存点を置換する。最終点の削除で初期点が再生成されることがある。
- フェーダーの上限は実機で6.000000000000001 dBと読める。読み取りのみ1 ULP分の端点補正を行い、書き込み範囲は維持する。gain_limited で+6 dBまで上げて batch_revert と track_snapshot で0 dBへの復帰を確認。

### 共通 PLUCK
- [操作手順](../bitwig-mcp/README.md#pluck-の操作)。専用 plan の PHAZ6 は pluck に整数、Prism XT は PX FX Pluck、MORPH は Pluck に0〜1を渡す。Prism の123項目は tools/prism_catalog.cpp で再生成し、MORPH 0.2.0 は公開102項目中32項目を controls.txt と照合。vst/common/test-clap.sh の phaz6、prism、morph は値の保存復元と20・80の保持音を比較する。

- 共通 PLUCK の Bitwig 実機確認では、新規プロジェクトに device_insert の name と format=clap で各音源を別トラックに挿入。PHAZ6 は values.pluck（整数）、Prism XT は values["PX FX Pluck"].normalized、MORPH は values.Pluck.normalized を使用。各製品の inspect → plan → apply → inspect → revert で35・80を各1回適用し、plugin_parameters の全値を照合。PHAZ6 303、Prism XT 898、MORPH 0.2.0 102項目で復元後の最大誤差0。

### 仕上げとプロジェクト管理 15〜24
- 複数のGradleテストが同時に同じbuild/test-resultsへ書くとXML出力で失敗し得る。専用の一時init.gradleに allprojects { layout.buildDirectory.set(file('/専用の絶対パス')) } を書き、-I で渡すとテスト・拡張出力を分離できる。導入時はそのbuildDirectory内のextensionsを照合する。
- FinishingTest.audio はFFmpegがある環境で6秒の合成PCMに対し loudnorm 2パスと再測定、A/B、WAV・FLAC・MP3、音響推薦を実行する。CLAPのCFBundleIdentifierを挿入用のCLAP IDと推定しない。
- マスターの未改名デバイスは getDisplayName が空文字になり得る。getTarget の aG_ を使うと EQ+、Tool、Peak Limiter の挿入順を照合できた。連続書き出しでは transport.setPosition が非同期で、次トラックの開始前に位置を再取得し復帰を確認する。
- plugin_rescan の request_host=true は検証環境では host_rescan_unavailable。plugin_inspect のCLAPバンドル情報とホストの登録状況は取得可能。

### 追加した制作ツールの反映確認
- 導入済み拡張とビルド成果物が cmp で一致しても、稼働中の tools/list がソースの FinishingTool.SPECS と一致しない場合がある。件数に加えてツール名の差集合と nextCursor を確認する。ディスク上の一致だけで稼働版を判定しない。
- 0.22.0 からは python3 bitwig-mcp/tools/bitwig-mcp.py doctor で稼働版、FinishingTool の不足、標準配置とビルドの一致を分けて確認する。配置後、旧版の稼働中はファイル一致でも追加8件を missing に表示した。使い方は bitwig-mcp/tools/PRODUCTION_EDITS.md。

### Bitwig 同梱 Java での区間比較と復元
- 同梱 Java 27 には java.desktop がなく、通常のJDKでテストが通っても javax.sound.sampled.AudioSystem の呼び出しで NoClassDefFoundError になる。mix_compare_sections は 0.22.1 で SampleAudio.measure と FFmpeg concat に変更し、4モードのPCM連結、添付、バックグラウンド処理を実機確認した。
- mix_snapshot の restore 後は project_snapshot で復元先の名前と audio_engine_active を確認。false なら復元先で project_manage の activate_engine を実行してから track_snapshot を読む。

### 0.23.0 制作支援の検証
- [操作例](../bitwig-mcp/tools/PRODUCTION_SUITE.md)。Bitwig同梱Java 27で拡張単体のPCM読取、左右独立のFFT、音量合わせ、ピークA/B、構成図リソースの読込を確認。90 Hz・6 dB差の同時信号は既定値で60〜120 Hz帯に重なり率1.0。時間は区間先頭基準で、マスキングの聴感判定には試聴を併用する。
- ホストを再起動する前は doctor の default_install_matches_build が true でも running_version は旧版のまま。0.23.0で追加した9件を含めFinishingToolの照合対象は45件。
