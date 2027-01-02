# Bitwig MCP

Bitwig Studio で開いているプロジェクトを、MCP クライアントから読み取ったり編集したりするコントローラー拡張です。[March7-code の Bitwig MCP 0.20.0](https://github.com/March7-code/Bitwig-mcp/releases/tag/0.20.0) をベースに、アレンジャーのオーディオ編集、MIDI ファイルからのノート挿入・差し替えとノート編集、プロジェクトの保存と履歴操作を組み込んでいます。拡張のソースはこのディレクトリの `src/` にあります。

[0.26.0 の標準シンセ、MIDI展開、ミックス、マスター、版管理とCompanion試聴](tools/STUDIO_TOOLS.md)

[0.25.0 のシンセ初期化と検査、8音色の再利用、曲の展開、ミックス、A/B試聴](tools/PRODUCTION_ACTIONS.md)

[0.23.0 のマスキング分析、マスター比較、音色バンク、ドラム、構成図](tools/PRODUCTION_SUITE.md)

[0.22.1 の診断、複数クリップの差し替え、リズム変換、ミックス保存・比較](tools/PRODUCTION_EDITS.md)

[0.21.0 のループ展開、単位指定、試聴、区間解析、マスター検証](tools/STUDIO_WORKFLOW.md)

[← ツール一覧](../README.md) · [対応バージョン](#対応バージョン) · [ビルドと導入](#ビルドと導入) · [接続確認](#実行中のツール一覧を再取得) · [実装済み API](#実装済み-api) · [未実装 API](#未実装-api)

## 目的別ガイド

| 作業 | 手順 |
| --- | --- |
| プロジェクトを操作する | [再生・保存](#プロジェクトとトランスポート)・[アレンジャー](#アレンジャー)・[Clip Launcher](#clip-launcher)・[トラックとデバイス](#トラックデバイスオートメーション) |
| 音声や MIDI を編集する | [区間を指定して採譜](#トラックを区間指定で採譜)・[バウンスして採譜](#ボーカルを採譜して配置する)・[ノート編集](#アレンジャーの-midi-ノート編集) |
| Synthesizer V を使う | [MIDI 転送](../midi-copy/README.md)・[歌詞編集](#synthesizer-v-studio-2-の歌詞編集macos)・[調声と復元](#synthesizer-v-の調声と復元)・[AI リテイク](#synthesizer-v-の-ai-リテイク) |
| プリセットを選ぶ | [横断検索](#外部音源の横断プリセット検索)・[推薦](#ジャンルと役割によるプリセット推薦)・[Companion で試聴](#検索してそのまま-companion-で試聴する)・[評価](#試聴後の評価と採否)・[同期](#試聴一覧のコレクションと双方向同期) |
| サンプルを使う | [登録](#ローカルのサンプル検索)・[Sounds の検索](#sounds-の検索)・[連続試聴](#サンプルの連続試聴)・[読み込み](#選んだサンプルを読み込む) |
| 音色を作る | [デバイスの挿入](#デバイスの挿入とリモートコントロール)・[FM-4](#fm-4-の音作り)・[Sliced Sampler](#sliced-sampler)・[MSEG](#mseg)・[Avenger](tools/AVENGER.md) |
| プリセットを管理する | [一括保存](#外部プラグインのプリセット一括保存)・[差分レンダー](#プリセット試聴の試験出力と差分レンダー)・[説明の更新](#既存プリセットの説明をまとめて更新する)・[Spire のお気に入り](#spire-のお気に入りを-bitwig-に追加する) |

以下のコマンドは、特に指定がない限り `bitwig-mcp/` で実行します。音色の検索と試聴だけなら、[リポジトリ直下の audition](../README.md#音色を探して試聴する) から始められます。

## 対応バージョン

このリポジトリの Bitwig MCP は **Bitwig Studio 6.2 Beta 3（macOS）** で動作確認済みです。拡張には Controller API 26 以降が必要です。他のバージョンおよび Windows・Linux での互換性は未検証です。

アレンジャーの一部、ネストされたデバイスチェーンの一覧、Sliced Sampler の編集には Bitwig の内部 API を使います。Bitwig Studio の更新後は検証用プロジェクトで動作を確認してください。PNG を返す2ツールは `java.desktop` を必要とするため、同モジュールを含まない macOS 版 Bitwig の同梱 Java では利用できません。

## ビルドと導入

JDK 21 を用意し、このディレクトリで実行します。

```sh
./gradlew --settings-file local.settings.gradle.kts test bwextension
```

このリポジトリのサブディレクトリでは、独立した Git ルートを要求するリリース用 Nyx を使わず、ローカル設定でビルドします。成果物は `build/extensions/BitwigMCP.bwextension` です。既存の拡張をバックアップしてから、`./gradlew --settings-file local.settings.gradle.kts installDevExtension` でビルドとインストールを行います。Bitwig Studio を再起動し、「設定 → コントローラー」でメーカー **syun77**、製品 **Bitwig MCP Server** を追加して有効にします。MCP クライアントの既定の接続先は `http://localhost:61169/mcp` です。

## 実行中のツール一覧を再取得

Codex 側のツール一覧は接続中のセッションに残ることがあります。`tools/bitwig-mcp.py` は、呼び出すたびにローカルの Bitwig MCP に新規接続して `tools/list` を取得します。拡張を差し替えて Bitwig を再起動したあと、既存の Codex セッションから新しいツールを確認・実行できます。

```bash
python3 tools/bitwig-mcp.py list
python3 tools/bitwig-mcp.py list --schema
python3 tools/bitwig-mcp.py --wait 10 call device_preset_page_list '{"track_index":0,"device_index":0}'
```

`--wait` は起動とツール登録を待つ上限秒数です。ツールの実行要求は自動で再送しません。引数に `-` を渡すと標準入力から JSON を読み込みます。接続先はループバックの `127.0.0.1` で、既定ポートは61169です。

## 外部プラグインの診断と検証

`plugin_status` に project_name、track_index、device_index を渡すと、プラグイン ID、エンジン状態、再生・録音・オートメーション書き込みによる制限、公開項目数を取得する。0件の場合はロード完了前や非公開の可能性がある。DENS8 v0.6.3 は editor_state と editor_visible を返す。未対応時の表示と macOS の GUI 操作可否は unknown。PHAZ6 の内部表示モードは phaz6_inspect で確認できる。

単一項目の安全な書き込みには、plugin_parameters 一覧のパスを plugin_status の parameter に渡す。返された target_id と value を使い、plugin_set_checked に `{"target_id":"取得したID","from":0.25,"to":0.4}` のように指定する。from は丸めずに取得値を使う。ID は5分間、直近128件、1回限り。別インスタンス、値や名前の変更、対象のアレンジャーオートメーション、再生・録音・書き込み中は拒否する。通信断や readback_mismatch の場合は値を再取得する。変更済みの可能性があり自動復元はしない。複数項目や復元には製品別の plan / apply / revert を使う。既存の plugin_parameters への直接書き込みにはこの対象照合は付かない。

以下は bitwig-mcp ディレクトリからの例。通常は読み取りのみ。検証用トラックを選択して停止し、変更を許可する場合だけ --round-trip を追加する。DENS8 と PHAZ6 は M1〜M4、MORPH は Osc1Pos・Osc1Bend・FilterCutoff・AmpRelease を20/40/60/80%（同じ場合は0）へ動かし、他の公開値と復元後の全項目を比較する。--audition も指定すると変更前後の単音を鳴らす。プロジェクト切替などで中断した場合は標準エラーに出た change_id と対象を確認して復元する。内部経路や実際の GUI 操作はこの検証の対象外。

```sh
python3 tools/check_synth.py dens8 "New 2" 0
python3 tools/check_synth.py morph "New 1" 0
python3 tools/check_synth.py phaz6 "New 1" 0 --device 0
python3 tools/check_synth.py dens8 "New 2" 0 --round-trip --audition
```

### PLUCK の操作

各音源の inspect で現在値を取得し、plan の changes に次のキーと from、to を渡します。apply 後は change_id を控え、revert で復元できます。初期値の0で処理を止め、値を大きくするほど高域がゆっくり減衰します。

| 音源 | ツール | キー | ノブ35にする to |
| --- | --- | --- | --- |
| PHAZ6 | `phaz6_plan` | `pluck` | 35（整数） |
| Prism XT の Prism Saw | `prism_plan` | `PX FX Pluck` | 0.35 |
| MORPH | `morph_plan` | `Pluck` | 0.35 |

Prism XT と MORPH は0〜1の正規化値を0.01刻みに丸めます。旧版でキーがない場合は、対応する CLAP と拡張を更新してから再取得します。

## 実装済み API

このリポジトリの Bitwig MCP が `tools/list` で公開するツールです。

### プロジェクトとトランスポート

| ツール | できること |
| --- | --- |
| `project_snapshot` | プロジェクト名、オーディオエンジンの状態、再生位置、テンポ、拍子、プロジェクトパラメーター、選択中のトラックやデバイスを確認する。 |
| `project_manage` | 新規作成、タブ切り替え、ファイルを指定したオープン・別名保存、Open／Save As ダイアログを呼び出す。 |
| `project_manage` の `activate_engine` | `project_name` の一致を確認してアクティブなプロジェクトのエンジンを有効化する。`audio_engine_active: true` を読み戻してから成功を返す。 |
| `project_save` | 指定名とアクティブなプロジェクト名が一致する場合に、Bitwig の保存操作を呼び出す。 |
| `project_undo`、`project_redo` | 指定名と一致するプロジェクトで、Bitwig の編集履歴を1件戻す・やり直す。 |
| `transport_start`、`transport_stop` | 再生を開始・停止する。 |
| `transport_control` | 拍・小節・キューマーカーへの移動、ループ範囲と有効化、メトロノーム、パンチイン／アウト、アレンジャー録音を操作する。 |
| `transport_set_global_scale` | アクティブなプロジェクトのグローバルスケールのルート音、スケール種別、または両方を設定する。 |
| `transport_set_tempo`、`transport_set_time_signature` | BPM と拍子を設定する。 |

`project_snapshot` の `global_scale` には Bitwig が表示する現在の `root_note` と `scale_type` が入ります。検証用プロジェクトでの値は `{"root_note":"C","scale_type":"Major"}` でした。プロジェクトを開いていない場合や、値の取得前は `null` を返します。

`transport_set_global_scale` には `project_name` と、`root_note` または `scale_type` の少なくとも一方を渡します。値は Bitwig の選択肢名で指定します。例は `{"project_name":"My Project","root_note":"G","scale_type":"Minor"}` です。応答の `requested` は設定を依頼したことを示し、結果は `project_snapshot.global_scale` で確認できます。

プロジェクト操作、トランスポートの追加操作、保存と履歴操作には、`project_snapshot` で取得した名前を `{"project_name":"プロジェクト名"}` の形で渡します。Undo／Redo は GUI での編集も含む共通履歴を操作し、対応する履歴が空なら `changed: false` を返します。保存の `save_requested: true` は操作の呼び出しを示します。初回保存ではダイアログが開くことがあります。ディスクへの保存は、必要に応じてプロジェクトファイルの更新や Bitwig の保存ログで確認してください。

`project_manage` の `open` と `save_as` には絶対 `.bwproject` パスを渡します。Bitwig がプロジェクトフォルダーを作成する場合、応答の `path` はその中のファイルを指します。`requested` は Bitwig に処理を依頼したことを示します。開いたタブは `project_snapshot`、保存先はファイルの有無で確認できます。

### アレンジャー

| ツール | できること |
| --- | --- |
| `arrangement_get_cue_markers` | キューマーカーの名前と開始拍を取得する。 |
| `arrangement_edit_cue_marker` | キューマーカーを追加・移動・改名・削除する。既存マーカーは拍と名前で指定する。 |
| `arrangement_get_audio_clips` | オーディオクリップの名前、開始・終了拍、フェード、素材パス、イベントのインデックス、ストレッチ方式、ストレッチマーカーを取得する。トラックを指定して絞り込める。 |
| `arrangement_insert_audio_file` | 絶対パスの音声ファイルを指定トラック・開始拍に配置する。現在のプロジェクトテンポで長さを換算し、RAW モードで再生する。既存クリップと重なる配置は拒否する。 |
| `arrangement_set_audio_clip_fades` | クリップのフェードイン／アウトを四分音符単位で設定する。0 で解除する。 |
| `arrangement_crossfade_audio_clips` | 指定した左クリップの終端と、そこに隣接する右クリップの間で、Bitwig のクロスフェード操作を実行する。結果のフェード長は素材の余裕に依存する。 |
| `arrangement_set_audio_event` | イベントの固定ゲイン、ストレッチ方式、ストレッチマーカー、移動、両端のトリム、分割を操作する。固定ゲインの指定はゲインエンベロープ全体を置き換える。 |
| `arrangement_split_audio_clip` | 指定トラックのオーディオクリップを指定拍で分割する。既存の境界を指定すると `changed: false` を返す。 |
| `arrangement_bounce_audio_in_place` | 範囲が完全に一致する単一クリップをプリ FX でバウンスし、その位置で差し替える。結果に新しい WAV のパスを返す。 |
| `synthv_list` | 応答する SV2 の接続 ID、登録状態、対応するトラック名と UUID を返す。 |
| `synthv_bind` | 初回に SV2 のプロジェクトへ Bitwig チャンネル UUID を登録する。既定はプレビュー。 |
| `synthv_get_notes` | 指定セッションの範囲内で始まるノートの歌詞・開始拍・長さ・音程を取得する。 |
| `synthv_tuning` | [調声と復元](#synthesizer-v-の調声と復元)。ノート・音素の属性とカーブの取得、編集、バックアップ、復元。 |
| `synthv_retake` | 指定ノートまたは区間に AI リテイクを生成して選択する。種類を省略するとピッチ・タイミング・声色すべて。既定はプレビュー。 |
| `synthv_set_lyrics` | 開始拍順に1ノート1要素で歌詞を設定する。既定はプレビュー。 |
| `synthv_copy_lyrics` | 歌詞をコピーする。sync_rhythm で転送先の音高を保って譜割りも同期可能。既定はプレビュー。 |
| `midi_copy_to_clipboard` | 選択中のアレンジャー MIDI クリップを Synthesizer V 用に macOS クリップボードへコピーする。 |
| `arrangement_get_note_clips` | MIDI クリップの一覧を取得し、指定クリップの元ノートを詳しく読む。ループの繰り返しは展開しない。 |
| `arrangement_transcribe_to_midi` | [トラックを区間指定で採譜](#トラックを区間指定で採譜)し、同じ位置に新しい MIDI クリップを配置して読み戻す。 |
| `arrangement_import_midi_notes` | 標準 MIDI ファイルからノートを読み込み、指定トラック・開始拍に新しいノートクリップを置く。条件を指定して既存クリップの差し替えもできる。`clip_length_beats` で末尾休符を含む長さを指定できる。 |
| `arrangement_edit_midi_notes` | 指定したアレンジャー MIDI クリップで、ノートの追加・削除・変更、範囲指定のクオンタイズ・移調を行う。引数は[アレンジャーの MIDI ノート編集](#アレンジャーの-midi-ノート編集)を参照。 |
| `clip_attributes` | アレンジャーと Launcher のクリップの名前、色、ミュート、再生開始位置、ループ設定を読み書きする。 |
| `arrangement_manage_clip` | 既存の MIDI／オーディオクリップを移動・複製・削除・改名・トリム・分割し、ループ範囲を設定する。エイリアスの作成・独立化にも対応する。 |
| `arrangement_event_expression` | MIDI ノートのゲイン、パン、移調、ティンバー、プレッシャーと、オーディオイベントのゲインカーブのポイントを読む・置き換える。 |
| `arrangement_export_midi` | プロジェクト全体、または指定したノートクリップを新規 MIDI ファイルに書き出す。 |
| `arrangement_export_audio` | 指定拍範囲のマスターまたは Bitwig のステムを24ビット WAVで書き出す。 |
| `preset_audition` | 試聴 MIDI で標準楽器・外部楽器の .bwpreset を試験レンダーし、変更分の WAV と測定 JSON を保存する。既存 WAV の取り込みにも対応。 |
| `preset_description_update` | 既存 .bwpreset の説明だけをプレビューまたは一括更新する。 |
| `arrangement_read_note_range` | 指定したトラックの小節範囲を読み、ノートを重ねて比較できるピアノロール画像と範囲情報を返す。 |

アレンジャーの `start_beat`、`end_beat`、`split_beat` は、0起点の四分音符単位です。たとえば4/4の44小節目は172拍です。アレンジャーのトラック番号はグループ行を含む0起点の順序で、`arrangement_get_audio_clips` や `arrangement_get_note_clips` から確認できます。

MIDI の挿入先はインストゥルメントまたはハイブリッドトラックです。絶対パスの `midi_path`、`track_index`、`start_beat` を指定します。PPQ の SMF 形式0・1に対応し、ノートの音程、位置、長さ、チャンネル、ベロシティを取り込みます。テンポ・拍子・CC は適用しません。既存クリップとの重複は通常拒否されます。`replace_clip_name` を指定すると、同じトラック・開始拍・名前のノートクリップ1つを差し替えられます。新しい MIDI が短い場合は元クリップの範囲を保持し、ほかのクリップと重なる場合は拒否します。

ストレッチマーカーの `warp_markers` は `beat` と素材先頭からの `seconds` を含む配列です。取得した配列を編集してアンカーを含む全点を渡します。イベント移動・トリム・分割にはクリップ内容の先頭からの拍を指定します。左端のトリムは `event_trim_start_beat`、右端のトリムは短縮後の長さを `event_duration_beats` に渡します。エクスプレッションの `points` はイベント先頭からの拍と値で指定し、省略すると現在の点を返します。ゲインの単位は dB、移調は半音、その他はパーセントです。

オーディオ書き出しでは `project_name`、`start_beat`、`end_beat` と絶対 `output_path` を指定します。`master` は新規 `.wav` パス、`stems` は新規ディレクトリのパスを受け付けます。MIDI 書き出しも新規 `.mid` パスを使用し、単一クリップの場合は `track_index` と `clip_index` を指定します。

`clip_attributes` は `track_index` と、アレンジャーの `clip_start_beat` または Launcher の `scene_index` を受け付けます。属性を省略すると現在値を取得します。`loop_enabled`、`loop_start_beat`、`loop_duration_beats`、`play_start_offset_beats`、`use_loop_start_for_quantization`、`muted`、`name`、`color` を個別またはまとめて変更できます。ループ開始と再生開始オフセットはクリップ内容を基準とした四分音符単位です。`color` に `#RRGGBB` を渡すと Bitwig が最も近いパレット色を選び、応答には実際の色が入ります。

アレンジャーでエイリアスを作成するには `arrangement_manage_clip` に `action: "alias"`、元の `track_index` と `clip_start_beat`、配置先の `start_beat` を渡します。別トラックへ配置する場合は `target_track_index` も指定します。`make_unique` でパターン共有を解除できます。MIDIクリップは、同じ一覧レスポンス内の `content_ref` が一致すれば同じパターンを参照しています。

### トラックを区間指定で採譜

`arrangement_transcribe_to_midi` は音声を出すトラックをポストフェーダーで WAV に書き出し、[NeuralNote CLI](../neuralnote-cli/README.md) で採譜します。元のクリップを分割せず、配置先と同じ時間範囲を使います。プロジェクトは保存しません。

初回はモデルと CLI を導入し、この README のあるディレクトリで次を実行します。既存のリンクがある場合はリンク先を確認します。MCP の引数から実行ファイルやコマンドは指定できません。

```sh
mkdir -p "$HOME/.bitwig-mcp"
ln -s "$PWD/../neuralnote-cli/build/neuralnote" "$HOME/.bitwig-mcp/neuralnote"
"$HOME/.bitwig-mcp/neuralnote" instruments
```

更新版の拡張を導入し Bitwig を再起動した後、`project_snapshot` でプロジェクト名とテンポ、拍子を確認してください。次の例は **5〜12小節の8小節** を新しいクリップにします。プロジェクト名とトラック名は実際の名前に置き換えてください。

```sh
python3 tools/bitwig-mcp.py call arrangement_transcribe_to_midi '{
  "project_name":"My Project",
  "source_track":"Synth",
  "destination_track":"Inst 6",
  "start_bar":5,
  "end_bar":12,
  "instrument":"synth_lead",
  "clip_name":"Hook-Synth"
}'
```

- 小節は1始まりで終了小節も含みます。曲頭から拍子が一定で対象範囲のテンポが一定の曲に使用します。現在の拍子・テンポから計算し、書き出し時間の不一致は拒否します。拍子やテンポの変化をすべて検出する機能はありません。20〜300 BPM、1回120秒以内です。
- 入出力のトラック名はグループを含むアレンジャー上で一意に一致する別々の名前が必要です。配置先は楽器またはハイブリッドに限定します。元のトラックの音量とエフェクトが採譜に影響します。処理中はプロジェクトを切り替えたり、トラック構成や内容を変更したりしないでください。
- `instrument` は CLI の `instruments` 一覧にある名前です。`clip_name` は省略可能です。末尾に休符があってもクリップは指定の小節数を保ちます。ノートなし、範囲超過、既存クリップとの重複時は配置しません。音源の追加は行いません。
- 成功時は `verified: true`、配置トラック、開始・終了拍、ノート数、`wav_path`、`midi_path` などが返ります。`~/.bitwig-mcp/transcriptions/` に実行ごとの WAV・MIDI・ログが残ります。不要になったデータは処理終了後に削除できます。
- 同時に1件のみ処理します。付属クライアントの既定タイムアウトはこのツールのみ720秒、CLI の実行上限は600秒です。応答が途切れても処理が続く場合があります。再試行の前に `arrangement_get_note_clips` で配置先を読み戻してください。

### Clip Launcher

| ツール | できること |
| --- | --- |
| `list_scenes`、`get_clips_in_scene` | シーンを一覧し、指定シーンのクリップとスロットを調べる。 |
| `scene_manage` | シーンの作成、挿入、改名、移動、複製、削除、起動を行う。 |
| `create_launcher_clip`、`launch_launcher_clip` | 指定スロットに空のクリップを作る、またはクリップを起動する。 |
| `launcher_clip_alias` | 同じトラックの既存の空スロットへエイリアスを作成し、または選択したクリップを独立化する。 |
| `launcher_playback` | トラックのLauncher再生・キュー状態を取得し、アレンジャーへ再生を戻す。 |
| `launcher_note_event_modulation` | Launcher の1ノートから同一トラックの音量・パンまたはデバイスリモートへの Event Modulation 量を取得・設定する。 |
| `launcher_clip_manage` | スロットを指定して録音・停止・移動・複製・削除・改名し、ループを設定する。移動・複製の対象先は空スロットを指定する。 |
| `note_read`、`note_add`、`note_delete`、`note_update`、`note_set_velocities` | 選択中の Launcher クリップ、またはトラックとシーンで指定したスロットのノートを読み取り・編集する。 |
| `arrangement_apply_launcher_scenes` | 複数の Launcher シーンにノートをまとめて書き込む。既定の `replace` は対象クリップを作り直し、`merge` は既存ノートを保持する。 |
| `scene_analyze_harmony` | 1シーン内の複数クリップを同じ時間軸に並べたピアノロール画像と、シーン・ループ情報を返す。 |

`launcher_clip_alias` は0起点のアレンジャー `track_index` と元の `scene_index` を受け付けます。作成時は `action: "alias"` と `target_scene_index` を、独立化には `action: "make_unique"` を指定します。Arranger と Launcher をまたぐエイリアス作成、Launcher の別トラックへの作成、Launcher のオートメーションクリップ、既存の重複パターンの統合は未対応です。

`launcher_playback` の `status` は `list_tracks` の `track_index` を指定します。Launcher が再生を担当しているか、復帰がキューに入っているか、どのスロットが再生中・録音中・キュー中かを返します。`return_to_arrangement` を実行する場合は `project_name` も指定します。

コントローラー設定でベータ API を使用しないため、Bitwig 6.2 Beta 3 でベータ API が必要な `clip_progress`（進捗率）と `loop_count`（周回数）は返しません。

`launcher_note_event_modulation` は `track_index`、`scene_index`、`step`、`midi_note`、`parameter` で指定します。`step` は0起点で、`step_size_beats` の既定は0.25拍、`channel` の既定は0です。`parameter` は `volume`、`pan`、`device_remote` のいずれかです。リモートの場合は対象トラック内の `device_index` と現在のMCPページの `remote_index`（0〜7）も指定します。書き込み時は `project_name` と `amount`（−1〜1）を渡します。書き込み応答の `amount` は変更前の値で、変更後は `amount` を省いた呼び出しで確認できます。

`launcher_clip_manage` の `duplicate_content` は同じクリップ内で内容を倍化し、`clear_steps` はクリップを保持してノートを消去します。`quantize` は `grid_beats` と任意の `amount`（0より大きく1以下、既定1）でノートをクオンタイズします。いずれも既存の `scene_index` を指定します。

### トラック、デバイス、オートメーション

| ツール | できること |
| --- | --- |
| `list_tracks`、`get_track_details` | トラックを一覧し、指定トラックの状態や構成を調べる。 |
| `track_control` | 改名、移動、複製、削除、録音アーム、ミュート、ソロ、音量、パンを操作する。メイントラックは別グループにも移動できる。 |
| `track_group` | 同じ親を持つメイントラックをグループにまとめる。 |
| `track_routing_control` | センドを dB で指定し、アレンジャートラック同士のオーディオ入出力を設定する。 |
| `create_track` | インストゥルメント、オーディオ、FX トラックを作る。 |
| `instrument_search`、`instrument_load` | Bitwig のブラウザーでデバイス・プリセットを検索し、指定トラックに読み込む。 |
| `sample_index_register` | 指定フォルダや Bitwig のサウンドコンテンツロケーションを単一 SQLite に差分登録する。 |
| `sample_index_locations` | Bitwig の設定にあるサウンドコンテンツロケーションを取り込まずに確認する。 |
| `sample_index_analyze` | 登録済みサンプルの音響特徴をローカルで差分測定する。 |
| `sample_targets` | 選択楽器トラックの Single Sampler、Drum Machine の空パッドと置換可能なパッドを取得する。 |
| `sample_load` | 検索結果の絶対パスまたは試聴番号から、元の素材を Sampler または Drum Machine に読み込む。 |
| `sample_audition_batch` | 検索条件または順序付きの登録済み素材から、音量を揃えた試聴 WAV と区間別の JSON を作る。 |
| `sample_index_search` | 楽器、素材種別、BPM、キー、長さ、音響タグで絞り込み、類似度、選定理由、絶対パスを返す。 |
| `browser_search` | トラックの挿入ブラウザーで検索し、カテゴリ・作者・タグで絞り込む。絞り込み候補も取得できる。 |
| `native_preset_search` | Bitwig 標準デバイスのプリセットを名前の一部やデバイス UUID で検索する。 |
| `device_nested_insert` | 親の FX チェーンや Instrument Layer に標準デバイスを挿入する。プリセット名または検索結果のキーを指定できる。 |
| `device_nested_parameters` | 指定したネスト済み標準デバイスの基準値を一覧・一括設定し、実際に保存される値を読み戻す。 |
| `device_chain_list` | アレンジャートラックのメインチェーンと、Bitwig内蔵コンテナ配下のチェーン・デバイスを再帰的に取得する。 |
| `get_device_details`、`device_set_remote_controls` | デバイスの情報を読み、公開リモートコントロールを設定する。 |
| `drum_machine` | Bitwig 標準 Drum Machine の挿入、パッドの一覧・設定、空パッドへのサンプル／内蔵デバイスの読み込み。 |
| `utility_device` | トラックのチェーン末尾へ Tool／Tuner／Sampler を挿入し、Tuner の検出音名・周波数・セント偏差・信頼度を読み取る。 |
| `device_modulators` | デバイスにモジュレーターを挿入し、モジュレーション出力の名前・値・マッピング有無を一覧取得する。 |
| `arrangement_device_modulators` | アレンジャーのメインチェーンにあるデバイスのモジュレーター本体を一覧取得・削除する。 |
| `device_preset_page_list` | デバイスページの名前、編集可否、スロットと割り当て先を取得する。 |
| `device_preset_page_edit` | 既存のプリセットページで、指定したノブだけを追加・差し替えする。 |
| `device_preset_page_create` | ネイティブデバイスにプリセット保存可能なリモートページを作成し、自身や子デバイスのパラメーターを最大8ノブに割り当てる。 |
| `plugin_inventory` | macOS の内蔵デバイスと外部音源・エフェクトを一覧し、索引の有無、挿入用 ID、プリセット検索への対応を調べる。 |
| `mixer_inspect` | ミキサーの音量、パン、ミュート、ソロ、録音待機、デバイス、センドをまとめて取得する。 |
| `device_insert` | 未選択のトラックにも名前または ID でデバイスを追加する。複数指定と読み戻しに対応。 |
| `track_select` | エディターでトラックを選択し、チャンネル ID の一致を確認する。 |
| `polymer_insert`、`polymer_parameters`、`polymer_patch`、`polymer_layer`、`polymer_curve` | [Polymer の挿入と音色編集](#polymer-の挿入と音色編集)。リモートコントロールに割り当てられた操作子も取得・変更。 |
| `native_device_parameters` | 内蔵デバイスの基準値・範囲・表示値を取得し、複数の値をまとめて変更・検証する。 |
| `fm4_insert` | 選択中の空インストゥルメントトラックに FM-4 を UUID で挿入し、チェーンの読み戻しで確認する。 |
| `fm4_patch` | FM-4本体・モジュレーター・内部FXの一覧と編集、変調経路、Voice Stack、同時発音数、モノ／ポリ切替。 |
| `fm4_velocity` | Expressions の Velocity を FM-4 の OP Mod に割り当て、深さの取得・更新・削除を行う。 |
| `fm4_parameters` | FM-4 の基準値を一覧取得し、周波数比、レベル、ADSR などをまとめて設定する。 |
| `fm4_matrix` | FM-4 の変調マトリクス20セルを一覧取得し、変調元と変調先を指定して個別に読み書きする。 |
| `phaz6_get_view` / `phaz6_set_view` | [PHAZ6 0.9.4](../vst/phaz6/docs/bitwig-mcp.md) の表示を取得・切り替え。inspect の target_id を使い、view に fm_lab または expert を指定する。 |
| `morph_inspect` / `morph_plan` | [MORPH](../vst/morph/README.md) の CLAP ID を照合し、36項目の値を取得して正規化値で変更を計画する。 |
| `morph_apply` / `morph_audition` / `morph_revert` | 停止中に変更を適用し、単音試聴と変更前の値への復元を行う。 |
| `dens8_get_view` / `dens8_set_view` / `dens8_get_routes` | dens8_inspect の target_id で内部画面を確認・切替し、4×8行のマクロ経路と BASE / NOW を読み取る。 |
| `dens8_inspect` / `dens8_plan` | [DENS8 v0.7](../vst/dens8/docs/bitwig-mcp.md) のEDGEを含む13項目と任意の4ノブ（include_macros）を取得し、正規化値で変更を計画する。Hz、ms、%、cents の変更前後も確認できる。 |
| `dens8_apply` / `dens8_audition` / `dens8_revert` | 停止中に適用・再取得、単音試聴、競合を保護した復元を行う。試聴には最新の revision、復元には change_id を使用する。 |
| `phaz6_inspect` / `phaz6_plan` | [PHAZ6 の音色操作](../vst/phaz6/docs/bitwig-mcp.md)。86項目の実値、対応版の pluck と6 OPの接続を読み、変更前後を確認する。v0.9 では[4マクロ](../vst/phaz6/docs/macros.md)の割り当て、名前、位置も編集できる。 |
| `phaz6_preset_search` / `phaz6_preset_select` / `phaz6_preset_restore` | [PHAZ6 の同梱1,056音色](../vst/phaz6/docs/bitwig-mcp.md)を検索して選択する。選択後は phaz6_audition で試聴し、直前の編集音色に戻せる。 |
| `phaz6_audition` / `phaz6_save_preset` | 最新の target_id と revision で現在の PHAZ6 を単音試聴し、新しい .bwpreset に保存する。[入力例と実機試験](../vst/phaz6/docs/bitwig-mcp.md) |
| `phaz6_apply` / `phaz6_revert` | 停止中に計画を適用・再取得し、変更 ID で後続編集を保護しながら戻す。 |
| `plugin_status` / `plugin_set_checked` | 外部音源の状態を読み、取得した対象と値が同じ場合だけ1項目を変更する。 |
| `plugin_parameters` | 外部プラグインの公開パラメーターを一覧取得し、パスで個別の取得と設定を行う。リモートコントロールへの割り当ては不要。 |
| `drum_pad_sample` | Drum Machine パッドの既存 Single Sampler が参照する素材の取得と差し替え。 |
| `plugin_preset_export` | 指定フォルダ以下の外部プリセットを Bitwig の `.bwpreset` に一括保存する。 |
| `device_preset_save` | アレンジャートラックのメインチェーンにあるデバイスを、サンプルを埋め込んだ新規 `.bwpreset` に保存する。 |
| `preset_index` | Polymer など9音源の .bwpreset と Serum 2・Spire・Hive・Sylenth1 のネイティブ索引を差分更新し、音源別の件数と警告を確認する。 |
| `preset_recommend` | ジャンル・役割・BPM・質感から測定済みの保存版を順位付けし、候補 ID と根拠を返す。 |
| `preset_audition_batch` | 推薦条件または候補 ID から音量を揃えた連続試聴 WAV と区間別の比較用 JSON を生成する。 |
| `preset_rate` | 試聴後の評価・採否・理由を保存し、履歴を照会する。推薦順位に自動反映。 |
| `preset_preference_profile` | 明示した評価に基づき、音響特徴量と感覚タグの傾向をジャンル・役割別に比較する。読み取り専用。 |
| `preset_search` | 日本語の要望やキーワードで横断検索する。`similar_to` で類似音色を探す。 |
| `preset_preview` | 検索 ID を使って試聴 WAV を生成・測定し、日本語説明を取得する。 |
| `spire_preset_list` | macOS の Spire ライブラリで Factory Sounds と User Library のプリセットを絞り込み、一覧取得する。 |
| `serum2_preset_list` | macOS の Serum 2 ネイティブプリセットを名前とフォルダで絞り込み、一覧取得する。 |
| `spire_favorite_sync` | Spire の指定フォルダーのお気に入りを Bitwig の対応する Spire CLAP プリセットの Favorites に追加する。 |
| `track_send_midi` | 指定トラックの既存経路へライブ MIDI 1.0 チャンネルメッセージを1件送る。 |
| `device_manage` | バイパス・有効化、削除、並べ替え、MCP から参照するリモートコントロールのページ切り替え、素材読み込み、ファイル指定のプリセット差し替えを行う。 |
| `arrangement_track_automation` | トラックの音量・パン・ミュート、またはメインチェーンで列挙できるパラメーターを対象に、指定拍のポイント取得・追加・移動・削除とカーブ設定を行う。値は0〜1。 |
| `arrangement_automation_clip` | アレンジャーのトラック音量・パンのオートメーションクリップを一覧取得・作成・削除し、クリップ内のポイントを一括で差し替え、同じレーンでエイリアス作成・独立化を行う。 |
| `automation_ramp_parameter` | リモートコントロール、トラック音量、パンを指定時間で変化させる。必要に応じてアレンジャーのオートメーション書き込みを有効にできる。 |

## 未実装 API

| 工程 | 未対応の操作 |
| --- | --- |
| アレンジャー MIDI | クリップ内の生 MIDI CC・ピッチベンドイベントの直接編集。公開 Controller API に該当する操作がなく、同梱の内部 `Clip.setMidiEvents` も 6.2 Beta 3 では処理を行いません。 |
| トラックとミックス | 物理オーディオ／MIDIポートを指定するルーティング。公開 Controller API の `SourceSelector` は選択状態の読み取りに対応します。物理ポートの列挙・設定と、HW Instrument／HW FX の端子割り当ては未対応です。 |
| Drum Machine | パッドの削除・移動、チョーク設定、パッド内のチェーン全体の編集。 |
| Bitwig 6.1／6.2 | Sampler の全再生モード・解析パラメーターの専用編集、トラックプリセット、ブラウザーのソース切り替え、β APIのオートメーションレーン制御は未対応です。 |
| ステム分離 | Controller API 26 の `StemBank`／`Stem` はステムミキサーを扱います。選択したクリップから音源を分離する公開メソッドは確認できなかったため、分離処理は実装対象外としました。 |
| ARA編集 | Bitwig 6.2 の ARA 機能はプラグインとアレンジャーの連携です。Controller API 26 に ARA の有効化、解析、編集、確定を操作する公開メソッドは確認できなかったため、実装対象外としました。 |
| モジュレーション | 任意のパラメーターへのデバイスモジュレーターのマッピング、アレンジャーの Event Modulators、オーディオイベントの Event Modulators、ノートの変調カーブ点・Spread編集は未対応です。公開 `NoteStep` で確認できる変調操作はノートからパラメーターへの量の読み書きです。 |
| オートメーションクリップ | Launcher 上のクリップ、音量・パン以外のレーン、クリップの移動・トリム・ループ、エイリアスの作成・独立化。公開 Controller API にはクリップ単位のポイント編集用メソッドが見当たらず、対応済み操作は Bitwig 6.2 Beta 3 の内部モデルを使用します。 |
| オートメーション | `list_parameters` に現れない外部プラグインパラメーターの個別ポイント編集。内部 `getParameterWithID` は複数点の書き込みを提供しますが、単一点の書き込みや既存ポイントの列挙は提供しません。ロード済みプラグインが公開したパスでは個別ポイントを編集できます。 |

## 採譜と MIDI 編集

## ボーカルを採譜して配置する

1. `project_snapshot` でプロジェクト名、BPM、オーディオエンジンの状態を確認する。`arrangement_get_cue_markers` と `arrangement_get_audio_clips` で対象区間を照合する。
2. 必要な境界を `arrangement_split_audio_clip` で分割し、`arrangement_bounce_audio_in_place` に `track_index`、`start_beat`、`end_beat` を渡す。エラーやタイムアウトが返ってもバウンスが完了している場合があるため、再試行前に同じ範囲のクリップが参照する WAV を読み戻す。
3. バウンスした WAV を [NeuralNote CLI](../neuralnote-cli/README.md) の Voice で採譜する。一定テンポの区間ではプロジェクトの BPM を指定する。
4. `arrangement_import_midi_notes` で MIDI を対象トラックに置き、`arrangement_get_note_clips` で開始拍とノート数を照合する。`project_save` で保存を呼び出す。

### アレンジャーの MIDI ノート編集

`arrangement_get_note_clips` を `detail: "notes"` で呼び、対象トラック・クリップ・ノートの番号を取得します。`arrangement_edit_midi_notes` には `track_index`、`clip_index`、`action` と次の引数を渡します。

| `action` | 追加の引数 |
| --- | --- |
| `add` | `note` に `content_beat`、`duration_beats`、`midi_note`。必要に応じて `channel`、`velocity`、`release_velocity`、`muted` |
| `update` | `note_index` と、変更するフィールドを指定した `note` |
| `delete` | `note_index` |
| `quantize` | `range_start_beat`、`range_end_beat`、`grid_beats` |
| `transpose` | `range_start_beat`、`range_end_beat`、`semitones` |

拍の基準はクリップ内容の0拍、単位は四分音符です。範囲は終端を含まず、ノートの開始拍で選びます。たとえば `grid_beats: 0.25` はノートの開始を最寄りの16分音符へそろえます。範囲内のノートの長さは維持します。ノート番号は編集後に取り直してください。チャンネルは0〜15、ベロシティは0〜1です。同じ音程・チャンネルのノートと重なる編集や、0〜127を超える移調は拒否します。ループやリンクで同じクリップ内容を参照する箇所にも編集が反映されます。

#### 公開 Controller API の範囲

Bitwig Studio 6.2 Beta 3 の同梱インターフェースで確認した範囲です。

- **MIDI CC・ピッチベンド**は、ライブ MIDI の送信機能が公開されています。既存のアレンジャークリップ内の生 MIDI イベントを拍位置で列挙・追加・変更・削除する操作は、公開 Controller API に見当たらないため未実装です。
- **ノートエクスプレッション**は、公開 API の `NoteStep` でノート単位のパン、ゲイン、ティンバー、プレッシャー、トランスポーズなどを設定できます。カーブのポイントの読み書きには内部プロジェクト API を使い、`arrangement_event_expression` で公開しています。

Bitwig が案内する公開 API のドキュメントは、アプリ内の Dashboard → Help → Documentation から確認できます。[Bitwig ユーザーガイド](https://www.bitwig.com/userguide/latest/midi_controllers/)

### Avenger の ARP をノートクリップにする

Avenger 2.5.3 の ARP 画面右上にあるプリセットメニュー（三本線）から **Export MIDI…** を選ぶ。
`arrangement_import_midi_notes` に `midi_path`、`track_index`、`start_beat` と、
末尾休符を含む1周の長さ `clip_length_beats` を四分音符単位で渡す。
16ステップなら 1/16 は 4 拍、1/16T は 8/3 拍。指定を省略すると最後のノート終端が使われる。

## アレンジャーで選択中の MIDI クリップを読む

`python3 bitwig-mcp/tools/bitwig-mcp.py call arrangement_selected_note_clips '{}'` は、選択したイベント本体を各トラックのタイムラインと照合し、元のノート、開始位置、再生オフセット、ループ情報を返します。同名のクリップやリンクしたクリップも別々に扱います。トラックとクリップの色を取得できた場合は、それぞれの `color_rgb` に RGB 整数（0xRRGGBB）を返します。`{"selected_tracks":true}` を指定すると、アレンジャーで選択した各トラックにある全 MIDI クリップを返します。空トラックも保持し、応答の `scope` は `tracks` になります。上限は128クリップ・合計20,000音です。非 MIDI 件数は `excluded`、未照合件数は `unmatched` です。後者がある場合は全件一致と判断できません。`{"identity_only":true}` で現在のドキュメント識別子だけを取得できます。

[比較パネル](../X-TOUCH%20MINI%20Companion/MIDI_COMPARE.md) は SHIFT＋上段8で開きます。Synthesizer V 用のコピーは次の MCP 操作を使います。

## Synthesizer V との連携

### 選択クリップを Synthesizer V にコピーする（macOS）

1. Bitwig のアレンジャーで MIDI クリップを1つ選択します。
2. MCP の `midi_copy_to_clipboard` を引数 `{}` で呼びます。開始時に「MDIクリップのコピー開始」と表示します。成功するとクリップボードが上書きされ、応答の `note_count` でノート数を確認できます。
3. Synthesizer V Studio 2 Pro で[既存の貼り付けスクリプト](../midi-copy/README.md)「Bitwig MIDIを貼り付け」を実行します。

リポジトリ直下から付属の MCP クライアントで呼ぶ場合は次のコマンドを使います。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call midi_copy_to_clipboard '{}'
```

MCP 拡張が選択クリップを直接読み、`/usr/bin/pbcopy` に `bitwig-synthv-midi` v1 の JSON を渡します。旧 Bitwig MIDI Copy コントローラー、Python ブリッジ、Companion は不要です。従来のコピー手順も引き続き使えます。

再生開始位置を0拍とし、再生範囲内で始まるノートを終了位置までコピーします。ループは展開しません。クリップ内の再生終了位置の上限は 16384/240 拍（約68.27拍）です。1/240拍のグリッド内で同じチャンネル・音程の複数の開始位置が同じセルに収まると区別できません。未選択、ノートなし、範囲外の場合は書き込み前に中止します。

### Synthesizer V Studio 2 の歌詞編集（macOS）

[常駐 Lua の導入手順](../midi-copy/README.md) に沿ってBitwig MIDI Receiver v7 を導入し、SV2 のスクリプトパネルを表示したままにします。次回からオーディオエンジンの有効化で自動起動します。パネルが非表示のときは引き続き手動起動できます。
初回登録時はパネルの ID 先頭12桁を `synthv_list` の完全な ID と照合します。手動で1台ずつ起動する場合は増えた ID からも確認できます。配列順は不定です。

1. 登録する各トラックに一意の名前を付け、通常のデバイス列に SV2 を1台置きます。SV2 の「ファイル」から「ホスト内に保存」を選ぶと、Bitwig が各インスタンスを個別に保存します。外部保存では各台に別の .svp が必要です。Bitwig の保存だけでは外部ファイルは更新されません。
2. `project_snapshot` のプロジェクト名と照合した接続 ID を使って、各台で次のプレビューを実行します。登録先が正しければ引数に `"dry_run":false` を追加して再実行します。既存の別 UUID を置き換える場合のみ `"replace":true` も必要です。

```sh
python3 tools/bitwig-mcp.py call synthv_bind '{"project_name":"曲名","track_name":"歌A","session":"A_ID"}'
```

3. `synthv_list` で `status` が `bound` になったことを確認し、プロジェクトを保存します。再読み込み後は接続 ID が変わっても、SV2 の ScriptData に保存した `channel_id` から現在のトラック名を取得できます。トラックの複製で UUID の登録が重複したときは、複製先の接続 ID を確認して再登録してください。

登録後は SV2 の画面を閉じたまま `track_name` で編集先、`source_track` でコピー元を指定できます。各指定は接続 ID と併用できません。歌詞の読み書きは MCP 拡張から直接行い、Python の常駐は不要です。

`session` は編集先、`source_session` はコピー元です。拍は 0 起点の四分音符単位で、開始拍を含み終了拍を含みません。
以下は 4/4 の44〜51小節をプレビューする例です。トラック名を実際の値に置き換えてください。

```sh
python3 tools/bitwig-mcp.py call synthv_list '{}'
python3 tools/bitwig-mcp.py call synthv_get_notes '{"track_name":"歌B","start_beat":172,"end_beat":204}'
python3 tools/bitwig-mcp.py call synthv_copy_lyrics '{"source_track":"歌A","track_name":"歌B","start_beat":172,"end_beat":204,"merge_extra":true}'
```

- 設定・コピーとも `dry_run` は既定で true です。返された `lyrics`、差分数 `changed`、結合数 `merged` を確認し、反映時だけ `"dry_run":false` を追加します。反映時に両端のデータを再取得し、書き込み後に照合します。プロジェクトの保存は別操作です。
- 直接編集は `synthv_set_lyrics` に `track_name` または `session`、`start_beat`、`end_beat` とノート数に一致する `lyrics` 配列を渡します。例として2音なら `["あ","い"]` です。
- コピーは開始拍の完全一致が既定です。`merge_extra:true` はコピー元だけにある音の歌詞を直前の対応音へ区切りなしで連結します。空白・特殊記号の発音は自動調整しません。先頭が合わない場合やコピー先だけにある音は拒否します。
- 同時開始、共有グループへの書き込み、制御文字、範囲内2000音超、128 KiB を超える要求には対応しません。タイムアウト時は再送前に対象を再取得します。

#### コーラスの譜割りも同期する

受信側に Bitwig MIDI Receiver v7 を導入します。両トラックが接続済みなら、操作ごとにプラグイン画面を開く必要はありません。4/4 の67〜74小節を指定する例です。

```sh
python3 tools/bitwig-mcp.py call synthv_copy_lyrics '{"source_track":"歌A","track_name":"歌B","start_beat":264,"end_beat":296,"sync_rhythm":true}'
```

- 既定の `sync_rhythm:false` は歌詞のみです。true と `merge_extra:true` の併用はできません。
- `original_count` が元の音数、`added` が追加数、`note_count` が結果の音数です。`notes` にはコピー先の元ノート番号（`destination_index`、範囲内で0起点）、音高、開始拍、長さ、歌詞が入ります。`changed` は追加を含む変更音数です。
- 適用時は同じ引数に `"dry_run":false` とプレビューで返った `"preview_token":"…"` を追加します。内容が変わったら再プレビューします。変更はSV2のUndo 1回分にまとめ、再取得で音高・開始・長さ・歌詞を検証します。自動保存しません。
- 両パートは単音で、各コピー元ノートと対応するコピー先ノートに時間の重なりが必要です。全てのコピー先ノートを順番に使い、必要な場合は分割します。対応候補のグループや音高が異なる場合、コピー先の音を削除する必要がある場合、共有グループ、範囲外へのはみ出し、変更する音に明示的な発音記号がある場合は拒否します。追加音にはコピー先の音高とコピー元の歌詞・譜割りを設定します。調声やリテイクの複製は行いません。

### Synthesizer V の調声と復元

`synthv_tuning` は [Bitwig MIDI Receiver v7](../midi-copy/README.md) と更新版 MCP を使います。SV2 2.1.2 以降の通常 VST3、歌声トラック1本を想定しています。更新後は作業を保存して Bitwig を再起動し、必要に応じて SV2 のスクリプトを再スキャンします。模擬試験済みです。初回は[検証用コピー](../midi-copy/docs/manual-test.md#調声の取得編集と復元)で確認してください。

1. `synthv_list` で登録済みの `track_name` を確認します。未登録のときは対象を照合して `session` を指定します。両方を同時には指定できません。
2. `get` で範囲内のノートとカーブを取得します。四分音符単位で先頭は0拍、終端は含みません。ノート番号は範囲内の開始順で0から数えます。
3. `backup` で現在の値を保存できます。`edit` と `restore` の実行時にも、変更があれば直前の状態を自動保存します。
4. `edit` または `restore` のプレビューで `changes` の変更前後を確認します。同じ引数に `"dry_run":false` と返された `preview_token` を追加して実行します。実行後に `verified` と `backup_id` を確認し、`get` で読み戻します。

```sh
python3 tools/bitwig-mcp.py call synthv_tuning '{"action":"get","track_name":"歌A","start_beat":0,"end_beat":4}'
python3 tools/bitwig-mcp.py call synthv_tuning '{"action":"backup","track_name":"歌A","start_beat":0,"end_beat":4}'
python3 tools/bitwig-mcp.py call synthv_tuning '{"action":"edit","track_name":"歌A","start_beat":0,"end_beat":4,"changes":[{"note_index":0,"parameter":"detune","value":5}]}'
python3 tools/bitwig-mcp.py call synthv_tuning '{"action":"restore","track_name":"歌A","start_beat":0,"end_beat":4,"backup_id":"保存時のID"}'
```

#### 編集できる値

| 対象 | `parameter` と MCP の編集範囲 |
| --- | --- |
| ノート | `detune` ±100セント、`expValueX`・`expValueY`・`dF0VbrMod` は −1〜1 |
| 音素 | `phoneme.0.strength` のように0起点で指定。`strength`・`position`・`activity` は0〜1、`leftOffset` は −0.5〜0.5 |
| カーブ | `pitchDelta` ±1200セント、`vibratoEnv` 0〜2、`loudness` −48〜12 dB、`tension`・`breathiness`・`gender` は −1〜1、`voicing` は0〜1 |
| ボーカルモード | 対応する音源で全操作に同じ `"vocal_modes":["Soft"]` などを指定し、`vocalMode_Soft` を0〜150で編集。名称は音源に合わせます。 |

[ノート属性](https://resource.dreamtonics.com/scripting/Note.html)は `get` の `attributes` にある数値だけを変更できます。[カーブ](https://resource.dreamtonics.com/scripting/Automation.html)は範囲内で始まるノートがあるグループの制御点を扱います。例えば `changes` に `{"group_id":"取得したID","parameter":"loudness","beat":2,"value":-1.5}` を入れると、曲頭から2拍の位置に点を追加または更新します。既存の点を削除するときは `value` を外し、`"delete":true` を指定します。範囲外の点は書き換えませんが、補間によって前後の聞こえ方が変わることがあります。

#### 復元の範囲と注意点

- バックアップは `~/.bitwig-mcp/sv2/tuning-backups/<backup_id>.tsv` に保存します。同じ内容は再利用します。歌詞とノート情報も照合用に含みます。SV2 のプロジェクト全体、AI テイク、歌詞、ノートの配置は復元対象外です。
- 同じ拍範囲とモード指定で復元します。指定範囲内の対応する調声値をまとめて戻すため、後から手動で追加した点の削除もプレビューに表示されます。復元結果の `backup_id` は復元直前の状態です。
- グループ共有、同時開始、対象や歌詞の不一致、プレビュー後の調声変更、バックアップ破損は拒否します。通信上限は128 KiBです。点が多い場合は、編集前に短い範囲へ分けてください。
- 変更は SV2 の Undo にまとめます。失敗時は書き戻しを試みます。タイムアウト時は再送前に `get` と退避 ID を確認してください。プロジェクトの保存は別操作です。

### Synthesizer V の AI リテイク

[Receiver v7](../midi-copy/README.md) と更新版の拡張を導入し、プロジェクトを保存して Bitwig を再起動します。SV2 で旧版の受信処理が動いている場合は再読み込みが必要です。公式 [RetakeList](https://resource.dreamtonics.com/scripting/RetakeList.html) は SV2 2.1.1 以降、パネル版は 2.1.2 以降です。

`track_name` または照合済みの `session` を指定します。対象は開始拍以上、終了拍未満に始まるノートです。拍は0起点の四分音符単位です。次の例は4/4の52〜56小節です。

```bash
# 区間の全ノート。mode 省略で all
python3 tools/bitwig-mcp.py call synthv_retake '{"track_name":"歌A","start_beat":204,"end_beat":224,"scope":"range"}'
# 同じ区間の先頭から10音目だけ、ピッチのみ
python3 tools/bitwig-mcp.py call synthv_retake '{"track_name":"歌A","start_beat":204,"end_beat":224,"scope":"single","note_index":9,"mode":"pitch"}'
```

- `single` の `note_index` は区間内の開始順で0起点。1音しかない区間では省略できます。`range` は区間全体を1つの Undo 操作にまとめます。共有グループや同時発音は拒否します。
- `mode` は `all`（既定）、`pitch`、`timing`、`timbre`。既定のプレビューで対象の歌詞・音程・開始拍を確認します。同じ引数に `"dry_run":false` と返された `"preview_token":"…"` を追加して実行します。ノートや指定条件が変わったときは再プレビューします。
- 各ノートに1テイクを生成し、開始順の `take_ids` を返します。`generation_verified` は生成数とノート情報の照合、`activation_requested` は選択呼び出しの完了を表します。選択中のIDと音声は読み戻しません。タイムアウト時は再実行前にSV2で確認してください。途中失敗時は今回生成したテイクの削除を試みます。以前の選択状態が必要ならSV2の Undo も確認してください。

## トラックとデバイスの操作

### トラックの移動とオートメーション

`track_control` の `move` では `anchor_track_index` に基準トラックを指定します。`before`／`after` は基準トラックと同じ親の直前／直後、`inside` は基準グループ内の末尾へ移動します。移動後はアレンジャーのトラック番号を取得し直してください。

アレンジャーオートメーションの `list_parameters` は `track_index` と `device_index` から利用できるパラメーターのパスを取得します。`list` は全点または `beat` に一致する点を返します。`update` には対象の `beat` と、変更する `new_beat`、`value`、`shape`（`linear`／`hold`）、`curvature` を渡します。内蔵デバイスの真偽値・選択式パラメーターは `hold` で編集します。ミュートは0が解除、1が有効です。最初のポイントを追加したとき、Bitwig が0拍に初期値を補う場合があります。

### ミキサーの一括取得とプラグインのロード待ち（0.23.1）

停止した検証用プロジェクトで、プロジェクト名と挿入先を確認してから実行します。

```sh
python3 tools/bitwig-mcp.py call mixer_inspect '{"project_name":"Test","tracks":"all","include_sends":true}'
python3 tools/bitwig-mcp.py call device_insert '{"project_name":"Test","track_index":0,"name":"DENS8","format":"clap","wait_ready":true,"timeout_ms":15000}'
```

- `mixer_inspect` は `list_tracks` と同じコントローラーバンク内の番号を使います。`tracks` は省略時に全件、配列は指定順です。デバイスは既定で含み、`include_devices:false` で省略できます。センドは既定で省略し、Launcher スロットや個々のデバイスのパラメーターは取得しません。
- `device_insert` の待機は既定で無効です。有効にすると挿入後、外部音源の空でないパラメーターパスが連続2回一致するまで待ちます。PHAZ6・DENS8・Prism XT・MORPH は専用 inspect の基本項目も照合します。内蔵デバイスはチェーン確認のみです。プラグイン内部の音声読み込みまでは保証しません。
- `timeout_ms` は待機有効時に1〜60000、既定15000。複数挿入では全体で共有します。挿入時間と進行中の読み取りは別です。`ready:false` でも挿入済みです。`readiness` のデバイス番号と項目数を確認し、再挿入せずに該当する inspect を再実行します。

### デバイスの挿入とリモートコントロール

#### ローカル音源の確認と一括挿入

`plugin_inventory` はブラウザーを開かずに、macOS の標準インストール先にある Bitwig の内蔵デバイスと、ユーザー・システムの Audio/Plug-Ins 以下の VST3、VST2、CLAP を調べます。`query` は名前の部分一致、`format` は形式、`offset` は0起点、`limit` は1〜256（既定64）です。

```sh
python3 tools/bitwig-mcp.py call plugin_inventory '{"query":"DENS8","format":"clap"}'
python3 tools/bitwig-mcp.py call plugin_inventory '{"format":"bitwig","limit":256}'
```

- `installed` は実ファイルの存在、`bitwig_indexed` はローカルの Bitwig 索引で名前を照合できたこと、`direct_insert` は挿入用 ID の取得可否を示します。読み込みの成功やライセンスの有効性は挿入時に確認してください。追加の検索フォルダー、他のOS、非標準のアプリ名は対象外です。
- 内蔵 UUID は Bitwig のデバイス索引 v25、VST3 ID は moduleinfo.json の Audio Module Class または既知の DENS8 ID を使用します。未対応の索引や ID 不明の音源は `warnings` と `direct_insert` を確認し、必要に応じて ID を明示してください。
- `preset_tools` は利用できる検索 API、`indexed_presets` は汎用プリセット索引での件数です。PHAZ6 の同梱音色は専用の `phaz6_preset_search` で調べます。

`device_insert` は `track_index` のメインチェーンに直接挿入します。対象はアレンジャーとトラックバンクで番号・名前が一致する通常トラックです。グループ自体は対象外です。トラック選択が必要なときだけ `track_select` に `project_name` と `list_tracks` の `track_index` を渡します。

```json
{"project_name":"My Project","track_index":0,"devices":[{"name":"DENS8"},{"name":"Chorus+"},{"name":"Delay-2"},{"name":"Reverb"}]}
```

単体は `{"project_name":"My Project","track_index":0,"name":"Chorus+"}` の形式です。名前は大文字小文字を区別せず完全一致で1件に絞ります。同名候補がある場合は `format` または ID を指定します。`devices` は1〜16件で、全指定を事前検査してから順次挿入します。`position` は `start` または `end`（既定）で、どちらでも指定順を保ちます。途中で失敗した場合、既に追加したデバイスは残ります。再試行前に `device_chain_list` で確認してください。

ID を直接指定する場合、`format` と `id` には、`bitwig` の UUID、`vst3` の32桁16進 ID、`clap` の文字列 ID、または `vst2` の32ビット整数 ID を指定します。チェーン内のデバイス数が1つ増え、指定位置の表示名が `expected_name` と一致した場合に `verified: true` を返します。タイムアウト時は、再試行前に `device_chain_list` で挿入結果を確認してください。

```json
{"project_name":"My Project","track_index":0,"format":"bitwig","id":"0815cd9e-3a31-4429-a268-dabd952a3b68","expected_name":"Note Transpose","position":"start"}
```

#### Polymer の挿入と音色編集

空のインストゥルメントトラックを選択し、プロジェクト名とトラック番号を確認して挿入します。既存の Polymer は `list` から始めてください。トラックとデバイスの番号は 0 始まりです。

```sh
python3 tools/bitwig-mcp.py call polymer_insert '{"project_name":"Test","track_index":0}'
python3 tools/bitwig-mcp.py call polymer_parameters '{"action":"list","track_index":0,"device_index":0}'
python3 tools/bitwig-mcp.py call polymer_parameters '{"action":"set","project_name":"Test","track_index":0,"device_index":0,"values":{"REMOTE/3/0/Cutoff":"1.2 kHz","REMOTE/3/1/Reso":"30 %","REMOTE/1/0/Attack":"10 ms"}}'
```

`CONTENTS/…` は本体の値、`REMOTE/ページ番号/スロット番号/ラベル` はリモートに割り当てた連続値・スイッチ・列挙値です。同じ対象の重複は最初のパスにまとめます。上の例は初期音色用です。プリセットやモジュールで割り当てが変わるため、変更後は再度一覧を取得し、`parameter` をそのまま使ってください。リモート未割り当ての対応項目は `GRID/…` と `MOD/…` に現れます。各モジュールの `controls` でパス、`choices` で交換候補を確認できます。

停止中に最大64項目をまとめて変更し、読み戻しに成功すると `verified: true` を返します。Undo 1回で一括変更を戻せます。数値は既定で内部値です。時間や周波数には単位付き文字列、列挙値には `labels` の数値IDまたは一意のラベル文字列を指定します。オートメーションポイントがある項目は編集できません。

##### 動きのあるベースを作る

[Alckemy の解説](https://www.youtube.com/watch?v=hbcr4Sil9pU) を参考にした [polymer_bass.py](tools/polymer_bass.py) は、停止中の選択済み空インストゥルメントトラックに音色を作ります。下記は `bitwig-mcp/` から実行します。プロジェクト名とトラック番号を置き換えてください。

```sh
python3 -B tools/polymer_bass.py "Test" 0 --fx --wavetable "$HOME/Library/Application Support/Bitwig/Bitwig Studio/installed-packages/5.0/Bitwig/Essentials/Wavetables/Digital/FM 1-2 Sweep.wt"
```

- 波形ファイルを省略すると Wavetable の初期波形を使います。上の例は Bitwig Essentials の代替波形です。数値はこの作例用の初期値で、作者の独自波形やプリセットは含みません。
- Wavetable の Unison を3、XP を Notch に設定します。Macro が Random の Amount を制御し、Random が PhaseMod と Index を動かします。返された `macro` の値を0〜1で動かすと変化量を調整できます。
- `--fx` は Multiband FX-3 を追加し、140 Hz 未満を Tool でモノ化、中域を Distortion、高域を Amp と Reverb で処理します。省略すると Polymer のみです。
- 複数の操作を順に実行します。途中で失敗した場合は `device_chain_list` と `polymer_parameters` を確認してください。自動巻き戻し、再生、保存、Poly Grid への変換は行いません。

##### 個別の操作

`polymer_patch` は停止中に実行します。モジュール交換で元の設定や割り当てが変わる場合があります。各操作後に `polymer_parameters` の `list` を再取得し、次に指定するパスを確認してください。以下は初期状態からの例です。

```sh
python3 tools/bitwig-mcp.py call polymer_patch '{"project_name":"Test","track_index":0,"device_index":0,"action":"swap","source":"GRID/14/Union","target":"Wavetable"}'
python3 tools/bitwig-mcp.py call polymer_patch '{"project_name":"Test","track_index":0,"device_index":0,"action":"swap","source":"GRID/4/Low-pass MG","target":"XP"}'
python3 tools/bitwig-mcp.py call device_modulators '{"project_name":"Test","track_index":0,"device_index":0,"action":"insert","modulator":"macro"}'
python3 tools/bitwig-mcp.py call device_modulators '{"project_name":"Test","track_index":0,"device_index":0,"action":"insert","modulator":"random"}'
python3 tools/bitwig-mcp.py call polymer_parameters '{"action":"list","track_index":0,"device_index":0}'
python3 tools/bitwig-mcp.py call polymer_patch '{"project_name":"Test","track_index":0,"device_index":0,"action":"route","source":"MOD/2/Macro/SOURCE","target":"REMOTE/7/7/Amount","amount":0.8}'
python3 tools/bitwig-mcp.py call polymer_patch '{"project_name":"Test","track_index":0,"device_index":0,"action":"route","source":"MOD/3/Random/RANDOM","target":"REMOTE/2/3/PhaseMod","amount":0.15}'
```

`route` は `sources` の変調元と連続値のパスを接続します。深さは −1〜1、0 で解除します。`routes` で接続を確認できます。Random の Amount は基準値を0に下げておくと Macro から増やせます。`wavetable` は `source` に Wavetable のモジュールパス、`target` にローカルの .wt または Bitwig が波形として読める .wav の絶対パスを指定します（最大64 MiB）。

##### Wavetable の広がりと内部 FX を調整する

[Thomas Foster の Polymer 解説](https://www.youtube.com/watch?v=yNPaudL27sU) の操作例です。初期の Union から `swap` で Pulse に替えると Sync（`WRAP`）を調整できます。以下は Wavetable と Low-pass LD に交換した後の例です。毎回 `list` でパスと候補を確認してください。

```sh
python3 tools/bitwig-mcp.py call polymer_patch '{"project_name":"Test","track_index":0,"device_index":0,"action":"unison_model","source":"GRID/14/Wavetable","target":"prime"}'
python3 tools/bitwig-mcp.py call polymer_patch '{"project_name":"Test","track_index":0,"device_index":0,"action":"phase_mode","source":"GRID/14/Wavetable","target":"aligned"}'
python3 tools/bitwig-mcp.py call polymer_parameters '{"project_name":"Test","track_index":0,"device_index":0,"action":"set","values":{"REMOTE/2/4/Unison":5,"REMOTE/3/6/Slope":"18","REMOTE/6/6/Mode":"Pressure"}}'
```

- `unison_model` は flat / pyramid / prime、`phase_mode` は original / diffused / aligned。声数は Off / 3 / 5 / 7 / 16。広がりは `UNISON_DETUNE` と `UNISON_SPREAD` で調整します。Low-pass LD の傾きは文字列 `"18"` が数値ID `3` に対応します。
- `device_modulators` で lfo または adsr を挿入後、`route` で `MOD/2/LFO/LFO` や `MOD/3/ADSR/EG` を Wavetable の `TABLE_INDEX` に接続できます。変調元を替えるときは元の深さを0にします。
- 内部 Distortion の前で Voice Level を下げると歪み方が変わります。最終音量は Output で合わせます。次の例では内部 FX が空の状態から始め、挿入後の一覧で FX 番号と UUID を確認します。

```sh
python3 tools/bitwig-mcp.py call device_nested_insert '{"project_name":"Test","track_index":0,"parent_device_index":0,"component":"POST_FX","device_uuid":"b5b2b08e-730e-4192-be71-f572ceb5069b","position":"end"}'
python3 tools/bitwig-mcp.py call polymer_parameters '{"action":"list","track_index":0,"device_index":0}'
python3 tools/bitwig-mcp.py call polymer_parameters '{"project_name":"Test","track_index":0,"device_index":0,"action":"set","unit":"display","values":{"GRID/15/Gain - Vol/DRIVE":"-6 dB","FX/0/b5b2b08e-730e-4192-be71-f572ceb5069b/CONTENTS/DRIVE":"+10 dB","CONTENTS/OUTPUT":"-9 dB"}}'
```

##### Polymer を2台重ねて Melodic Techno Lead を作る

[動画の3分38秒から](https://www.youtube.com/watch?v=zXazxvKotxU&t=218s) の音作りと [Bitwig Studio まとめ wiki の手順](https://w.atwiki.jp/bitwig/pages/241.html) を参考にした例です。停止中に空のインストゥルメントトラックを選択し、`bitwig-mcp/` から次を実行します。

```sh
python3 -B tools/polymer_lead.py "Test" 0 --fx
```

- Instrument Layer の先頭に Scrawl を使う Polymer、次に Bell Saw の Wavetable を使う Polymer を挿入します。前者は ADSR で発音直後にノイズを加え、同期 LFO でピッチを揺らします。後者は7声、50セントのデチューンで厚みを出します。
- macOS の Essentials 以外の場所にある波形は `--wave "/path/to/Bell Saw.wt"` で指定できます。`--fx` は下記の共有FXを追加します。macOS の Bitwig 標準パッケージ保存先（installed-packages/5.0）に Essentials と Polarity Tools が必要です。挿入前にファイルの有無を確認します。実行中にエラーが出た場合はチェーンを確認してください。自動で巻き戻したり、再生・保存したりしません。
- 動画の Serum を Polymer に置き換えた近似例です。Scrawl はWiki図の4点を使います。フィルターは通過帯域を広げて近似しています。
- 共有FXは Hi Distortion（Mix 15%）、Delay+（Ping L、Mix 15%）、Smooth Verb（2.00秒）、Multi-Compression の順です。最後は Multiband FX-3 です。

既存の Instrument Layer は `device_index` に親デバイス番号、`layer_index` に0始まりのレイヤー番号を指定します。各レイヤーの先頭が Polymer の場合だけ操作できます。例では1台目を確認して2台目の声数を変更します。

```sh
python3 tools/bitwig-mcp.py call polymer_layer '{"action":"list","track_index":0,"device_index":0,"layer_index":0}'
python3 tools/bitwig-mcp.py call polymer_layer '{"action":"list","track_index":0,"device_index":0,"layer_index":1}'
python3 tools/bitwig-mcp.py call polymer_layer '{"action":"set","project_name":"Test","track_index":0,"device_index":0,"layer_index":1,"values":{"REMOTE/2/4/Unison":5}}'
```

`modulator` は `source` に `adsr` または `lfo` を指定して追加します。`swap`、`route`、`wavetable`、`unison_model`、`phase_mode` は同じレイヤーの一覧から取得したパスで指定してください。親の共有 FX は `device_nested_parameters` で個別に調整できます。

##### Scrawl の波形を編集する

`polymer_curve` は単体の Polymer と Instrument Layer 内の Polymer に対応します。単体では `layer_index` を省略します。モジュールのパスは `polymer_parameters` または `polymer_layer` から取得します。停止中の `set` は波形全体を置き換えます。元の点列を残したい場合は先に `list` してください。

```sh
python3 tools/bitwig-mcp.py call polymer_curve '{"action":"list","track_index":0,"device_index":0,"layer_index":0,"module":"GRID/14/Scrawl"}'
python3 tools/bitwig-mcp.py call polymer_curve '{"action":"set","project_name":"Test","track_index":0,"device_index":0,"layer_index":0,"module":"GRID/14/Scrawl","points":[[0,0],[0.5,1],[0.5,-1],[1,0]]}'
```

各点は `[位相,振幅,曲率]` です。曲率は省略すると0（直線）。振幅と曲率は−1〜1。位相は0から始め、1まで昇順に2〜256点を指定します。途中で同じ位相を2回続けると垂直な段差になります。上の例は[Wikiの波形図](https://w.atwiki.jp/bitwig/pages/241.html)の中央で上端から下端へ落ちる形です。

##### 標準デバイスのプリセットを名前で読み込む

`native_preset_search` は macOS の `~/Library/Application Support/Bitwig/Bitwig Studio/installed-packages` と `~/Documents/Bitwig Studio/Library/Presets` にある `.bwpreset` を検索します。Bitwig からネイティブデバイスの UUID を取得できるものが対象です。外部プラグインの音色は従来の `preset_search` を使います。

```sh
python3 tools/bitwig-mcp.py call native_preset_search '{"query":"Additive","limit":10}'
python3 tools/bitwig-mcp.py call native_preset_search '{"device_uuid":"8f58138b-03aa-4e9d-83bd-a038c99a4ed5","offset":0,"limit":20}'
```

`query` はファイル名の部分一致です。`device_uuid` だけでも、両方を組み合わせても検索できます。`total` が総件数で、`limit` は1〜100件、既定20件です。挿入時は `device_nested_insert` に検索結果の `device_uuid` と、完全な名前 `name` または識別キー `preset` を渡します。大文字・小文字、拡張子の有無は問いません。同じデバイスに同名の候補が複数ある場合は識別キーを使います。名前の省略時はデバイスの初期設定を使います。

次の例は、空のレイヤー0と共有FXを持つ Instrument Layer がトラック0の先頭にある場合です。既存の同一デバイスは置き換えません。

```sh
python3 tools/bitwig-mcp.py call device_nested_insert '{"project_name":"Test","track_index":0,"parent_device_index":0,"component":"LAYER/0","position":"end","device_uuid":"8f58138b-03aa-4e9d-83bd-a038c99a4ed5","preset":"Additive Pad"}'
python3 tools/bitwig-mcp.py call device_nested_insert '{"project_name":"Test","track_index":0,"parent_device_index":0,"component":"FX","position":"end","device_uuid":"5a1cb339-1c4a-4cc7-9cae-bd7a2058153d","preset":"Amphitheatre"}'
```

##### Poly Grid で Sawtooth を重ねる

変換は Polymer を置き換えます。先にフィルターのパスを控え、Polymer の音色調整を済ませてください。変換後は `polymer_parameters` が使えません。`grid_add_oscillator` は指定フィルターの IN 直前に Mixer を挿入し、元の入力と Sawtooth の配線を検証します。すでに Mixer が直結されている場合は追加を拒否します。追加後のレベル調整や任意の配線は Grid 画面で行います。

```sh
python3 tools/bitwig-mcp.py call polymer_patch '{"action":"convert_to_grid","confirm":true,"project_name":"Test","track_index":0,"device_index":0}'
python3 tools/bitwig-mcp.py call polymer_patch '{"action":"grid_add_oscillator","source":"GRID/4/Low-pass LD","target":"Sawtooth","project_name":"Test","track_index":0,"device_index":0}'
```

#### 内蔵デバイスの基準値とミキサー

`native_device_parameters` の `list` でメインチェーン上のデバイスのパス、値、表示値、範囲、オートメーションの有無を確認します。`set` は停止中に1〜64項目を事前検査して一括変更し、実際の基準値を検証します。1回の Undo で戻せます。オートメーションポイントのある項目、録音中、オートメーション書き込み中、外部プラグインは拒否します。読み戻し不一致時は再取得して確認してください。

```sh
python3 tools/bitwig-mcp.py call native_device_parameters '{"action":"list","track_index":0,"device_index":3}'
python3 tools/bitwig-mcp.py call native_device_parameters '{"action":"set","project_name":"My Project","track_index":0,"device_index":3,"unit":"display","values":{"CONTENTS/REVERB_TIME":2,"CONTENTS/PRE-DELAY":21,"CONTENTS/MIX":15.5}}'
python3 tools/bitwig-mcp.py call native_device_parameters '{"action":"set","project_name":"My Project","track_index":0,"device_index":2,"values":{"CONTENTS/LBEATTIME":3,"CONTENTS/RBEATTIME":3,"CONTENTS/MIX":0.185}}'
```

- `unit: "native"`（既定）は `list` の `value` と同じ単位です。`unit: "display"` の連続値は Bitwig の数値入力規則で解釈します。上記 Reverb の設定は残響2秒、プリディレイ21 ms、Mix 15.5 %。画面で自動的に変わる単位には注意し、返却された `display_value` を確認してください。スイッチは0/1、選択式は `labels` のキーの数値を使います。Delay-2 の拍数は1〜16で、同期時の3は付点8分です。
- `track_control` の `volume` と `pan` は0〜1の値を即時設定し、同じチャンネルで読み戻して `verified`、`value`、`display_value` を返します。タイムアウト時は対象トラックとオートメーションを確認してください。

```json
{"project_name":"My Project","track_index":0,"action":"volume","value":0.56}
```

#### プリセットページとリモートコントロール

`device_preset_page_create` はメインチェーンのネイティブデバイスを `track_index` と `device_index` で指定し、`project_name`、`page_name`、`mappings` を受け取ります。各マッピングには0〜7の `slot`、表示用の `label`、ネイティブの `parameter` パスを指定します。子デバイスを指す場合は `target_device_uuid` を渡し、同じ UUID が子チェーンに1台だけある必要があります。同名のページが既にある場合はエラーになります。`device_manage/select_page` と `get_device_details` で確認でき、`device_preset_save` に含まれます。

`device_preset_page_list` はファクトリーページとプリセットページを列挙し、`editable` で編集対象を区別します。空スロットにも番号があります。ネイティブの割り当て先を解決できるときは、パラメーターパスと、子デバイスなら UUID と名前を返します。`device_preset_page_edit` は既存の編集可能なページ名と、変更するスロットだけを `mappings` に渡します。同じパラメーターの再指定でラベルだけを変更することもできます。変更をプリセットに含めるには、編集後に `device_preset_save` を使います。

`device_nested_insert` と `device_nested_parameters` は `device_chain_list` の `track_index`、親の `parent_device_index` と `component` で単一チェーンを指定します。FM-4 の出力スロットは `FX` です。挿入では `device_uuid` と `position` を指定し、同一 UUID がそのチェーンにある場合は重複を拒否します。パラメーター操作ではチェーン内の `device_index` を指定します。`list` が返す `value` と同じ内部単位を `set` に渡してください。Reverb の `CONTENTS/MIX` は 0〜1 で、0.14 が14%です。変更は Bitwig の Undo／Redo とプリセット保存に対応します。

`plugin_parameters` はアレンジャー上の `track_index` とメインチェーンの `device_index` を指定します。一覧の `parameter` を追加すると個別に読み取り、さらに `value`（0〜1）を渡すと設定後の値を返します。プラグインがロード済みである必要があり、公開パラメーターがなければ空の一覧を返します。同じパスが `arrangement_track_automation` の `list_parameters` に現れる場合は、アレンジャーオートメーションの編集にも使えます。直接設定は、検証したプラグインで Bitwig の Undo 履歴に入りませんでした。

個別指定ではホストが返す `display_value`、表示文字列に付く単位の `unit`、離散値として公開される `choice_count` と `choices` を取得できます。取得できる項目だけを返します。`display_values` に0〜1の値を最大16個指定すると、設定を書き換えずに各値を表示文字列へ変換できます。

### Bitwig の挿入ブラウザー

通常版ではベータ API が必要な右側パネルの `browser_panel_search` は登録しません。サンプルの検索には `sample_index_search`、プリセットの検索には `preset_search` を使えます。

- `browser_search` はカテゴリー・作者・タグの絞り込みをリセットしてから指定の条件を適用します。検索語は空白で区切り、大文字小文字を区別せず、すべての語を含む候補名を MCP 側で探します。Bitwig 側の検索欄やその他のフィルターは変更しません。最大1,024件を調べ、返却上限を超えたページで停止します。`scanned_count` は確認した件数、`result_count` はそのうち一致した件数です。`truncated` が true のときは未返却の一致や未確認のページがあります。
- `browser_search` は `list_tracks` の `track_index` を使います。`query`、`category`、`creator`、`tag`、`limit`（1〜64、既定20）は任意です。例えば `{"track_index":0,"category":"EQ","creator":"Bitwig","limit":8}` で、フィルターを組み合わせられます。フィルターの値は `filter_options` に出る現在の表示名で指定してください。結果はデバイスチェーン末尾の挿入コンテキストに従います。検索では項目を読み込まず、処理後に検索用ポップアップを閉じます。すでにポップアップを開いている場合は先に閉じてください。
- `device_manage` のプリセット差し替えは `{"action":"replace_preset","project_name":"My Project","track_index":0,"device_index":0,"preset_path":"/path/to/Preset.bwpreset"}` の形で呼び出します。`preset_path` は読み取り可能な .bwpreset の絶対パスです。指定位置のデバイスを置き換えるため、プリセットによってはデバイスの種類も変わります。応答の `requested` は依頼を示します。反映は `get_device_details` で確認できます。
- `device_chain_list` は、アレンジャー側の `track_index` を指定します。各デバイスに `chains` があり、レイヤーは `chain_index`、Drum Machine のパッドは `midi_note` で区別できます。ネストしたSamplerの `nested_path` は、トップレベルの `device_index` と組み合わせて `sampler_get_slices`／`sampler_edit_slices` に渡せます。最大512デバイス・深さ16で、制限に達すると `truncated` が true になります。

`drum_machine` は `list_tracks` の `track_index` を使います。`insert` でトラックのチェーン末尾に Bitwig 標準 Drum Machine を追加します。以降は `get_device_details` で取得したメインチェーンの `device_index` を指定します。編集時は `project_name` が必要です。

- `list` は使用中の全パッドを返します。`note` に MIDI ノート番号（0〜127）を指定すると、空き状態を含めてそのパッドだけを返します。使用中のパッドは名称・先頭デバイス・デバイス数・各設定を取得できます。
- `load_sample` は `note` と絶対パスの `sample_path`、`insert_device` は `note` と内蔵デバイスの `device_uuid` を渡します。いずれも空パッドが対象です。
- `set_pad` は `note` と `control`、`value` を渡します。`name` は文字列、`mute`／`solo`／`active` は真偽値、`volume`／`pan` は0〜1です。編集応答の `requested` は Bitwig への要求を示します。反映は `list` で確認できます。

`device_modulators` は `list_tracks` の `track_index` と `get_device_details` のデバイス番号を使います。`insert` には追加で `project_name` と `modulator`（`lfo`、`segments`、`expressions`、または内蔵モジュレーターの UUID）を渡し、結果は `list_sources` で確認できます。Tool／Tuner とモジュレーターの挿入時に返る `requested` は Bitwig への要求を示します。モジュレーション出力値はオーディオエンジンの状態に従い、一覧は先頭128出力までです。

`arrangement_device_modulators` の `list` は `mseg_curve` と同じアレンジャーの `track_index` と `device_index` を使用します。グループを含む場合は `list_tracks` と番号が異なることがあります。`delete` には `project_name` と一覧から取得した `modulator_index` を渡します。`source_index` は出力の番号、`modulator_index` はモジュレーター本体の番号です。

`arrangement_automation_clip` は `track_index` と `parameter`（`volume`／`pan`）でレーンを指定します。`list` は名前・開始拍・長さ・パターン内の全ポイントを返します。`create` に `start_beat`、`duration_beats`、`points` と任意の `name` を渡します。`replace_points` と `delete` は `start_beat` で既存クリップを指定し、差し替え時は新しい全 `points` を渡します。開始拍はアレンジャー上の0起点、ポイントの `beat` はクリップパターン内の0起点です。ポイントは昇順で、`value` は0〜1、`shape` は `linear`／`hold`、`curvature` は−1〜1です。作成先にクリップや独立ポイントがある場合はエラーになります。Bitwig がクリップの端に独立ポイントを補う場合があります。共有パターンのポイントを差し替えると、そのパターンを共有するクリップに反映されます。

エイリアス作成は `action: "alias"` に元の `start_beat` と配置先の `target_start_beat` を指定します。`make_unique` は対象クリップを `start_beat` で指定して独立化します。同じ一覧で `content_ref` が一致するクリップは同じパターンを共有します。

### FM-4 の音作り

`fm4_insert` は、選択中の空インストゥルメントトラックのアレンジャー番号 `track_index` と `project_name` を受け取ります。X-Touch Mini と同じ、選択追従カーソルのデバイスチェーン先頭への UUID 挿入を使います。`device_chain_list` と同じ読み取り処理で先頭に FM-4 が1台だけあることを確認すると、`verified: true` とチェーンを返します。確認がタイムアウトした場合は `device_chain_list` で状態を確認してから再試行してください。

`fm4_velocity` はアレンジャーのメインチェーンにある FM-4 を対象にします。Expressions がなければ、`device_modulators` の `insert` で `modulator: "expressions"` を指定します。`fm4_velocity` の `list` は Expressions の番号と、Velocity から OP Mod への割り当てを返します。複数の Expressions がある場合は、設定時に `modulator_index` を指定します。

```json
{"action":"set","project_name":"My Project","track_index":0,"device_index":0,"operator":2,"amount":0.65}
```

`amount` は −1〜1 の変調深さです。0 は対象の割り当てを削除します。正の深さで強い打鍵ほど FM を強めるには、その OP から発音側への交点を `fm4_matrix` で設定し、OP Mod の基準値に上方向の余裕を持たせます。割り当ては Undo／Redo とプリセット保存に対応します。

`fm4_parameters` は、アレンジャーの `track_index` とメインチェーンの `device_index` で FM-4 を指定します。`list` は現在の基準値、設定範囲、Bitwig の表示値を返します。`set` には `project_name` と `values`（パスから値へのオブジェクト）を渡します。全値を事前検証し、一括変更をひとつの Undo にまとめます。

```json
{"action":"set","project_name":"My Project","track_index":0,"device_index":0,"values":{"CONTENTS/OP2_RATIO":2,"CONTENTS/OP2_MOD":0.35,"CONTENTS/AEG_DECAY":0.6}}
```

設定には `list` の `value` と同じ内部単位を使います。周波数比は倍率、Hz オフセットは Hz、ADSR は 0〜1、オン／オフは 1／0 です。出力レベルなど、一部の項目は表示と単位が異なるので `display_value` も確認してください。エレピの音色設計では、`fm4_matrix` で変調元と変調先を設定し、`fm4_parameters` で周波数比・出力・音量エンベロープを調整してから、`device_preset_save` で保存できます。

`fm4_matrix` はアレンジャーの `track_index` とメインチェーンの `device_index` で FM-4 を指定します。`list` は全20セル、`get` は指定した1セルを返します。`set` は指定したセルを変更し、結果を返します。`source` は `OP1`〜`OP4` または `noise`、`destination` は変調先のオペレーター番号1〜4です。`amount` は0〜1で、Bitwig のマトリクス表示の0〜100に対応します。

```json
{"action":"set","project_name":"My Project","track_index":0,"device_index":0,"source":"OP2","destination":1,"amount":0.625}
```

Bitwig 6.2 Beta 3 の内部モデルを使用します。変更は Bitwig の Undo／Redo に入ります。20セルの個別変更、他セルの保持、画面と保存プリセットへの反映を確認済みです。

#### FM-4 の変調経路と4音色の作成

[解説動画](https://www.youtube.com/watch?v=Q67bKaX_4Bo) の音作りを参考に、[fm4_voices.py](tools/fm4_voices.py) で Bass、Bells、Keys、Pads の4種類を作れます。設定値は独自に調整しています。エンジンを有効にして再生・録音・オートメーション書き込みを止め、空の楽器トラックを選びます。`bitwig-mcp/` から実行し、プロジェクト名と0始まりのトラック番号を合わせます。

```sh
python3 -B tools/fm4_voices.py "Test" 0 pads
python3 -B tools/fm4_voices.py "Test" 0 pads --verify-only
```

種類は `bass`（自己変調とAEG→Filter）、`bells`（非整数比とADSR）、`keys`（4声・Delay-2・Reverb）、`pads`（4声・Ladder・Classic LFO・Reverb）。作成は複数回の編集です。途中失敗時はチェーンと経路を確認してください。自動保存・再生はしません。`--verify-only` は先頭の FM-4 の指定値・20セル・指定経路・ボイス設定を読み取り専用で照合します。デフォルトプリセットの追加経路や未指定の値、音の一致は判定しません。

`fm4_patch` は `track_index` と `device_index` を指定します。書き込みにはさらに `project_name` が必要です。

| action | 引数と動作 |
|---|---|
| `list` | `parameters`、`modules`、`sources`、`routes`、`voices`、`polyphony` を取得。 |
| `stack` | `voices` 1〜16 で重ねる声数を設定。 |
| `polyphony` | `voices` 1〜64 で同時発音数を設定。1でモノ。 |
| `mode` | `source` に `modules[].module`、`polyphonic` に真偽値を指定。対応するモジュレーターのみ。 |
| `set` | `values` にパスと内部値、または単位付き文字列を最大64件指定。選択項目は `labels` の数値IDを使用。 |
| `route` | `source` に変調元、`target` に連続値のパス、`amount` に −1〜1 を指定。0で解除。 |

```sh
python3 tools/bitwig-mcp.py call fm4_patch '{"action":"list","track_index":0,"device_index":0}'
python3 tools/bitwig-mcp.py call fm4_patch '{"action":"stack","project_name":"Test","track_index":0,"device_index":0,"voices":4}'
python3 tools/bitwig-mcp.py call fm4_patch '{"action":"route","project_name":"Test","track_index":0,"device_index":0,"source":"VOICE/STACK_SPREAD","target":"CONTENTS/PITCH","amount":0.004}'
```

内部FXはFM-4直下のネイティブFXが対象です。`device_modulators` の `classic_lfo` で Classic LFO を挿入できます。挿入・並べ替えの後は `list` を再取得し、`modules[].controls` のパスを使います。FMマトリクスの交点は `fm4_matrix` で編集します。

#### FM-4 の OP Mod に ADSR を割り当てる

`device_modulators` の `action: "insert"` と `modulator: "adsr"` で FM-4 に ADSR を追加します。`fm4_adsr` の `list` はエンベロープと各 OP Mod への割り当てを返します。`configure` の `values` には、`list` に表示される `ATTACK`、`DECAY`、`SUSTAIN`、`RELEASE`、`DEPTH` を同じ単位で指定します。`set` では `operator` (1–4) と `amount` (−1〜1、0で解除) を指定します。複数の ADSR がある場合は `modulator_index` で対象を選び、変更時は `project_name` を指定します。

### ドラムパッドと MIDI 送信

`drum_pad_sample` はアレンジャーの `track_index`、メインチェーンの `device_index`、パッドの MIDI `note` を指定します。`sampler_index` はパッド内のデバイス位置で、既定は0です。読み取りは `sample_path` と `sampler_settings` を返します。差し替えは `project_name` とローカル素材の絶対パスを `sample_path` に指定します。戻り値は Bitwig が実際に参照するパスです。素材がプロジェクト内にコピーされる場合があります。ファイル終端に合っていた再生・ループ範囲は新しい素材の終端に合わせます。既存の明示範囲が新しい素材に収まらない場合は拒否します。

`track_send_midi` は `project_name` と `list_tracks` の `track_index` を指定し、`status` にチャンネル込みのステータスバイト（128〜239）、`data1` と `data2` に0〜127を渡します。プログラムチェンジとチャンネルプレッシャーでは `data2` を省略します。外部機器へ送る場合は、あらかじめ Bitwig 側で HW Instrument などの経路を設定します。応答の `requested` は Bitwig への送信要求を示します。

### Sampler と Tuner によるピッチ測定

`utility_device` の `insert` には `project_name`、`track_index`、`utility`（`tool`／`tuner`／`sampler`）を渡します。Tool の Gain、Pan、Width などは既存の `get_device_details` と `device_set_remote_controls` で扱えます。`read_tuner` には `track_index` と Tuner の `device_index` を渡します。検出時は `pitch_hz`、`pitch_semitones`、`note`、`error_cents`、`confidence` を返します。無信号時は `detected: false` です。

Sampler 素材の平均ピッチは `sampler_get_average_pitch` にアレンジャーの `track_index` とメインチェーンの `device_index` を渡して取得します（例 `{"track_index":0,"device_index":0}`）。ネストしたデバイスには `device_chain_list` で確認した `nested_path` も指定します。ファイル全体が対象で、再生やルートキーの変更は不要です。ローカル素材の参照パスが取得できれば `source_path` も返します。検出時は `pitch_hz`、MIDI 音高を小数で表す `pitch_semitones`、最寄りの `midi_note`、そのノートとの `error_cents` を返します。十分な信頼度の解析フレームがない場合は `detected: false` です。長い素材の解析でタイムアウトした場合は少し待って再試行してください。Bitwig 6.2 Beta 3 の内部モデルを使用します。

再生中の音を測る場合は Tuner を対象に `utility_device` の `read_tuner` を実行します（例 `{"action":"read_tuner","track_index":0,"device_index":1}`）。

### デバイスの素材管理

`device_manage` の `resource_status` は素材スロットの有無と、Bitwig が公開する `sample_name` を返します。`load_resource` は `resource_path` に対象デバイスが対応する素材ファイルの絶対パスを渡します。Sampler は `utility_device` で挿入してからファイルを読み込めます。素材の種類と置換動作は対象デバイスに従います。

### Sliced Sampler

| ツール | できること |
| --- | --- |
| `sampler_get_average_pitch` | Single／Sliced Sampler に読み込まれた素材ファイル全体の平均ピッチを Bitwig の解析から取得する。 |
| `sampler_get_slices` | 分割方式、サンプル長、分割範囲、各スライスの開始／終了位置と手動マーカーの位置を取得する。 |
| `sampler_edit_slices` | 手動マーカーの追加・移動・削除と、分割方式の切り替えを行う。 |

両ツールに0起点の `track_index` と、メインチェーン内の `device_index` を指定します。ネスト先を指定する場合は `nested_path` を追加し、外側から順に各ステップの `component`（コンテナが持つ内部チェーンの識別子）と、チェーン内の `device_index` を渡します。複数のチェーンを持つコンポーネントでは `chain_index` も指定します。ネスト先のコンポーネント識別子はデバイスごとに異なります。トラック番号はアレンジャー順で、グループ行を含みます。編集の各アクションは Bitwig の Undo 履歴を使います。

| `action` | 追加の引数 |
| --- | --- |
| `add` | 素材ファイル先頭からの秒数を `position_seconds` に指定する。 |
| `move` | 一覧の手動マーカーの `position_seconds` と、移動先の `new_position_seconds` を指定する。 |
| `delete` | 一覧の手動マーカーの `position_seconds` を指定する。 |
| `set_mode` | `mode` に `divisions`、`beats`、`onsets`、`pitch`、`manual` のいずれかを指定する。 |

### MSEG

`mseg_curve` はメインチェーン上のデバイスまたはそのモジュレーターにあるネイティブの MSEG カーブを対象とします。0 起点のアレンジャー `track_index` と `device_index` を指定し、モジュレーターが対象の場合はデバイス内の `modulator_index` も渡します。

| `action` | 追加の引数 |
| --- | --- |
| `list` | カーブ種別と、ポイント番号・位相・値・曲率を取得する。 |
| `add` | `phase` と `value`。 |
| `update` | `point_index` と、変更する `phase`、`value`、`curvature` のいずれか。 |
| `delete` | `point_index`。先頭の固定ポイントは削除できない。 |

`phase` は Bitwig のカーブ内の位相、`value` は0〜1、`curvature` は −1〜1 です。編集後はポイント番号を取り直してください。内部の `CONTENTS/CURVE` が対象で、ネストされたデバイスと Grid 内部、保持点・ループ範囲、カーブプリセットの入出力は未対応です。実機でのポイント編集と Undo は未検証です。

## プリセットの検索と試聴

### Polymer を Companion で試聴する

試聴音声を登録済みなら、リポジトリ直下から次のように実行します。既定は10件です。

```sh
./audition preset Polymer
./audition preset "Polymerの明るいパッド" -n 5
./audition preset "Bass" --options '{"plugins":["Polymer"]}' --search-only
```

`preset_index` の `refresh` で、インストール済みパッケージとユーザーライブラリの両方から Polymer のデバイスUUIDを持つ音色を登録します。パッケージのファイルはコピーせず元の場所から読み込みます。試聴音声はローカルに保存します。

新しい音色を追加した場合は `bitwig-mcp/` で以下を実行します。検索は100件ずつで、`offset` で続きを取得できます。

```sh
python3 tools/bitwig-mcp.py call preset_index '{"action":"refresh"}'
python3 tools/bitwig-mcp.py call preset_search '{"plugins":["Polymer"],"has_preview":false,"limit":100,"match_midi":false}'
```

未登録分の `id` を使い、[試聴用の単音プロジェクト](#検索結果の試聴と日本語説明)で `preset_preview` の `start` を実行します。既存の試聴条件は専用インストゥルメント1本、140 BPM、MIDI 60、ベロシティ80、先頭から4拍、トラック音量−12 dBです。完了後は元のプロジェクトで試聴できます。

```sh
python3 tools/bitwig-mcp.py call preset_preview '{"action":"start","preset_ids":["検索結果のID"],"project_name":"Polymer Preview C4","render_revision":"polymer-c4-v80-140bpm-minus12-v1","start_beat":0,"end_beat":12,"note_off_seconds":1.7142857142857142}'
python3 tools/bitwig-mcp.py call preset_preview '{"action":"status","job_id":"返されたジョブID"}'
python3 tools/bitwig-mcp.py call preset_audition_batch '{"preset_ids":["検索結果のID"]}' --open-companion
```

### 外部音源の横断プリセット検索

初回とプリセットの追加・変更・削除後に `refresh` を実行します。引数なしの `preset_index` は `status` と同じです。

```bash
python3 tools/bitwig-mcp.py call preset_index '{"action":"refresh"}'
python3 tools/bitwig-mcp.py call preset_index '{"action":"status"}'
python3 tools/bitwig-mcp.py call preset_search '{"voice_mode":"poly","min_voices":5,"glide":false,"has_preview":true,"limit":5}'
python3 tools/bitwig-mcp.py call preset_search '{"category":"パッド","diverse":true,"limit":5}'
python3 tools/bitwig-mcp.py call preset_search '{"plugins":["Spire"],"bank":"Nhato","query":"lead melodic"}'
python3 tools/bitwig-mcp.py call preset_search '{"plugins":["Serum 2","Hive"],"category":"Pluck","prefer":["bright","wide"]}'
python3 tools/bitwig-mcp.py call preset_search '{"format":"native","category":"パッド","diverse":true,"limit":5}'
python3 tools/bitwig-mcp.py call preset_search '{"format":"serumpreset","bank":"Factory/Lead"}'
python3 tools/bitwig-mcp.py call preset_search '{"format":"spire","library":"user","bank":"Nhato"}'
python3 tools/bitwig-mcp.py call preset_search '{"format":"h2p","category":"Pad","query":"soft attack"}'
python3 tools/bitwig-mcp.py call preset_search '{"format":"bwpreset","category":"Pad"}'
```

### 対象トラックの MIDI に合わせて候補を選ぶ

Bitwig 内の `preset_search`、`preset_recommend`、`preset_audition_batch` の `recommend` は、既定で選択中の楽器・ハイブリッドトラックを読み取ります。別のトラックは 0 始まりの `track_index` で指定します。選択や再生、トラックの設定は変更しません。

```sh
python3 tools/bitwig-mcp.py call preset_search '{"query":"saw","has_preview":true,"track_index":5,"limit":8}'
python3 tools/bitwig-mcp.py call preset_recommend '{"genre":"EDM","role":"Pluck","limit":8}'
python3 tools/bitwig-mcp.py call preset_audition_batch '{"recommend":{"genre":"EDM","role":"Pluck","track_index":5,"limit":8}}'
```

- アレンジャー全体の MIDI クリップを対象に、ミュート、トリミング、ループを反映して異なる音高の重なりを数えます。同音の重複は1音です。1/16拍未満の重なりは、1/32拍以内に発音を開始し十分に重なる短い和音を除き、レガートとして扱います。同時発音、2回以上の和音区間、発音時間の10%以上の重なり、半拍以上の持続のいずれかで複音と判定します。
- 複音時は必要音数以上の Poly かつグライドなしと確認できた候補を、件数制限より先に優先します。優先グループ内、残りのグループ内では各ツールの従来の順位を使います。上限・グライド不明の候補も残ります。厳密に絞り込む場合は次の発音条件を指定します。
- 単音では Mono、Legato、Poly を通常の順位で扱います。空トラック、選択なし、取得失敗、投影上限（50,000音）超過でも通常順位です。`match_midi:false` で判定を省略できます。単独 CLI、`preset_id` の個別照会、`preset_ids` による明示的な試聴順には自動優先を適用しません。
- 結果の `target_midi.kind` は melody / dyads / chords / empty / unknown、`required_voices` は必要音数、`chord_fraction` は無音を除いた和音時間の割合です。複音時の `midi_preferred` は各候補の優先有無です。候補選定と INSERT 後のコード自動対応は独立しています。

### 保存された発音設定で絞り込む

[発音設定の一括解析](../X-TOUCH%20MINI%20Companion/README.md#発音設定の一括解析)後は、`voice_mode`（poly / mono / mixed / unknown）、`min_voices`（2〜256）、`glide`（true / false）で絞り込めます。条件はページ分割前にすべて適用されます。Poly でも上限不明なら最低音数の指定時に除外されます。グライド不明も false には含めません。解析済みの項目だけが結果の `voice_mode`、`voices`、`glide` に入ります。未解析、解析版違い、ファイル変更済みの場合は絞り込み対象外です。Hive 固有形式を含む検索結果すべてが INSERT できるわけではありません。試聴版のあるものには `has_preview` を指定します。

Bitwig の起動中でも、JDK 21 とビルド済み拡張があれば同じ検索をローカルで実行できます。

```sh
java -Xmx768m -cp build/extensions/BitwigMCP.bwextension tools/SearchPresets.java '{"voice_mode":"poly","min_voices":5,"glide":false,"limit":5}'
```


旧版から更新した場合も、最初に一度 `refresh` を実行します。保存版の ID は維持されます。`format` の既定値 `all` は以下の全形式、`native` は下7行を対象にします。同じ音色でも保存形式や取得元が違えば別件です。`by_format` で内訳を確認できます。

| format | 対象 | 取得元と識別情報 |
|---|---|---|
| `bwpreset` | Serum、Serum 2、Spire、VPS Avenger、Hive、ZENOLOGY、Xpand!2、Sylenth1 | `~/Documents/Bitwig Studio/Library/Presets` の各音源フォルダー。Bitwig 用の絶対パス `preset_path` を返す |
| `serumpreset` | Serum 2 | `serum2_preset_list` と同じ標準フォルダー。ファイル名、内部名、作者、タグ、説明を取得。`native_path` を返す |
| `spire` | Spire | `spire_preset_list` と同じ読み取り専用の workspace.db。音色 ID `spire_id`、お気に入り、User のファイル名を返す |
| `h2p` | Hive | `/Library/Audio/Presets/u-he/Hive` と `~/Library/Audio/Presets/u-he/Hive`。バンク、作者、分類、特徴、説明、操作ヒントと `native_path` を返す |
| `fxb` | Sylenth1 | `~/Library/Application Support/LennarDigital/Sylenth1/SoundBanks` 以下の .fxb。バンクの `native_path` と1始まりの `bank_slot` を返す |
| `zenology` | ZENOLOGY 内蔵 | `~/.bitwig-mcp/zenology-browser-2.0.9.csv` のバンク名 `bank`、1始まりの音色番号 `bank_slot`、名前、カテゴリーを返す |
| `avenger` | VPS Avenger | `~/.bitwig-mcp/avenger-browser-2.5.3.csv` のパック名 `bank`、カテゴリー、音色名を返す |
| `m1` | KORG M1 | macOS 版 2.4.1 の `/Library/Audio/Plug-Ins/VST/M1.vst/Contents/Resources` にある `preset_prog.bin` と `preset_combi.bin` |

M1 の内蔵音色は `plugins=["KORG M1"]`（別名 `M1`）または `format=m1` で検索できます。`bank` は Program または Combination です。同名のレコードも位置ごとに保持します。音色名検索には `search_mode=keyword` を使います。カテゴリーは未登録です。特殊文字 0x7f は索引では � と表示します。

M1 2.4.1 のファイルから読み取った6,150行のうち、実機の33カードで選択できたのは Program 1,750件、Combination 1,713件です。試聴を登録済みの環境では `has_preview=true` で測定済みの音色に絞り、`preset_preview` の `get` で WAV と解析結果を確認できます。索引の更新だけでは WAV は生成されません。

```bash
python3 tools/bitwig-mcp.py call preset_search '{"plugins":["KORG M1"],"query":"piano","search_mode":"keyword"}'
python3 tools/bitwig-mcp.py call preset_search '{"format":"m1","bank":"Combination","query":"FilmScore"}'
python3 tools/bitwig-mcp.py call preset_search '{"plugins":["KORG M1"],"has_preview":true,"audio_tags":["slow_attack","wide"],"limit":5}'
```

### 検索結果を選択トラックに読み込む

Bitwig でインストゥルメントまたはハイブリッドトラックを選択します。`preset_search` の結果から `id` を `preset_load` の `preset_id` に渡します。Bitwig 保存版と、`loadable=true` の M1 が対象です。M1 は `view=full` で `preset_path` も確認できます。

```bash
python3 tools/bitwig-mcp.py call preset_search '{"plugins":["KORG M1"],"query":"M1HousePiano","has_preview":true,"view":"full"}'
python3 tools/bitwig-mcp.py call preset_load '{"preset_id":"25952759-2beb-3be2-9ddd-ee8e2d092297","project_name":"テスト","track_index":1,"dry_run":true}'
python3 tools/bitwig-mcp.py call preset_load '{"preset_id":"25952759-2beb-3be2-9ddd-ee8e2d092297","project_name":"テスト","track_index":1}'
python3 tools/bitwig-mcp.py call device_chain_list '{"track_index":1}'
```

`project_name` と 0 起点のアレンジャー番号 `track_index` は実際の選択先に合わせてください。`dry_run=true` ではトラック名、挿入位置、置換対象を確認できます。音源がある場合、置換するには `replace=true` が必要です。音源本体と内部チェーンが置き換わります。`requested=true` の後はチェーンを読み戻します。

M1 の試聴一覧（`~/.bitwig-mcp/preset-previews/korg-m1-241-v1/index.html`）の「Bitwig に読み込む」からも確認画面を開けます。標準ポートは 61169 です。更新版の拡張を導入したら Bitwig を再起動し、開いていた一覧を再読み込みします。

M1 2.4.1 のローカル保存先は `~/Documents/Bitwig Studio/Library/Presets/KORG M1/<種別>/<カード>/番号 音色名.bwpreset` です。同フォルダー直下の `.loads.json` は検索 ID をキーに、相対パス、保存版の SHA-256、試聴 WAV の SHA-256 をこの順に保持します。音色選択と状態復元を確認した3,463件を登録しました。対応がない行や保存版の変更を検出した行は読み込めません。保存版や対応表はリポジトリに含めません。`preset_index` の更新でこれらのファイルは生成されません。

Avenger の個別音色は、ブラウザー表示から作成したローカル CSV（UTF-8、見出し `bank,category,name`）を `preset_index` の `refresh` で登録します。CSV はリポジトリに含めません。Factory と Factory 2 は `library=factory`、Hardstyle X、Love303 1、Synthstruments は `library=packs` です。`bank` は部分一致なので Factory は Factory 2 も含みます。音色の ID はパック、カテゴリー、音色名から決まります。

`format=avenger` は個別音色のみ、`plugins=["Avenger"]` は Bitwig 保存版も対象です。個別音色には読み込み用パスや試聴 WAV がないため、検索時は `has_preview` を省きます。

```sh
python3 tools/bitwig-mcp.py call preset_search '{"format":"avenger","bank":"Hardstyle X","category":"リード","view":"agent"}'
python3 tools/bitwig-mcp.py call preset_search '{"plugins":["Avenger"],"query":"LD Apollo"}'
```

ZENOLOGY は BROWSE から取得したローカル CSV（UTF-8、見出し `Bank,Number,Name,Category`）を `preset_index` の `refresh` で読みます。2.0.9 の PRST_A〜L は全4,217件です。拡張パックと User は対象外です。CSV はリポジトリに含めません。音色はバンク ID と番号で識別します。内蔵音色には読み込み用パスや試聴 WAV が付かないため、検索時は `has_preview` を省きます。

```sh
python3 tools/bitwig-mcp.py call preset_search '{"plugins":["ZENOLOGY"],"limit":5}'
python3 tools/bitwig-mcp.py call preset_search '{"format":"zenology","bank":"PRST_F","query":"0387"}'
python3 tools/bitwig-mcp.py call preset_search '{"format":"zenology","category":"ブラス","view":"agent"}'
```

`plugins` だけを指定すると保存版も含みます。日本語の「ブラス」は Solo Brass、Ensemble Brass、Synth Brass が対象です。`category` に `Solo Brass` を指定するとその分類だけに絞れます。

初代 Serum は `Serum/` 以下の `.bwpreset` が対象です。`.fxp` は対象外です。拡張の更新後に `preset_index` で `{"action":"refresh"}` を実行し、`preset_search` に `{"plugins":["Serum"]}` を渡します。両世代を検索するには `{"plugins":["Serum","Serum 2"]}` を指定します。日本語の音色指定では「Serum」「セラム」は初代、「Serum 2」「セラム2」は第2世代を指します。

Sylenth1 では `plugins: ["Sylenth1"]` で保存版とバンク内の音色をまとめて検索できます。確認済みの FBCh 3031（非圧縮）と3045（圧縮）を対象にし、空欄、Init、初期値と同じパラメーターの枠、一部の見出しを除外します。バンク名が FactoryBank で始まるものを factory とします。この判定と分類は推定です。非対応バンクは更新結果の `errors` を確認してください。

元ファイルは読み取り専用です。ファイルはサイズと更新時刻、Spire は DB の一覧情報を比較し、`~/.bitwig-mcp/preset-index.sqlite3` を更新します。検索中にプラグインやプロジェクトを操作しません。ネイティブ音色のうち、対応する保存版を登録済みの M1 は検索 ID で読み込めます。

- `library` は Serum 2 の `factory`・`packs`・`user`、Spire の `factory`・`user`、Sylenth1 の `factory`・`user`、Hive の `system`・`user`、ZENOLOGY の `factory` に絞れます。既定の `all` 以外を指定すると保存版は対象外です。
- `category_source` は明示された分類が `metadata`、フォルダー由来が `folder`、名前の略号からの推定が `prefix`、不明なら空文字です。Hive は複数分類の親・子のいずれにも一致します。Serum 2 で内部名がファイル名と異なる場合は `embedded_name` に入ります。
- `indexed` が false なら初回更新が必要です。`by_plugin` は音源別件数、`unavailable` は利用できない取得元です。保存版は音源名、ネイティブは `serum2`、`spire`、`hive`、`hive_user`、`sylenth1`、`zenology` で示します。走査失敗時は該当音源の前回データを保持し、復旧後に再走査します。更新結果の `changed` は新規・再解析、`reused` は再利用、`deleted` は索引からの削除件数です。メタデータを読めないファイルも名前とフォルダーで検索でき、`warnings` に理由別件数を返します。
- `search_mode: "keyword"` のとき、`query` は空白区切りの全語を名前、音源、フォルダー、バンク、作者、音色分類、タグ、説明から部分一致で探します。`bank` はバンクまたは相対フォルダーの部分一致です。`plugins` は指定音源のいずれかに絞ります。`category` は表記ゆれを吸収した完全一致です。例として Pluck、Plucks、PL、プラックが同じ分類です。
- `prefer` はメタデータにある語を優先し、見つからない語を `unconfirmed` に返します。検索時は保存済みの測定タグと日本語説明も参照します。`diverse` が true なら同点内で音源を分散します。`limit` は agent で既定5、full で既定20、最大100で、続きは `next_offset` を `offset` に指定します。
- 詳細形式の `presets` の各項目に取得元と相対パス（バンク内はスロットを含む）または Spire の音色 ID に基づく ID、分類、タグ、説明、検索語の一致箇所 `matches` を返します。ファイルを移動すると ID が変わります。`load_verified` は未検証のため false です。

[設計と検証時の集計](tools/PRESET_SEARCH.md) も参照してください。

### プリセットとサンプルの自動検索タグ

ジャンル、雰囲気、感情、世界観、季節、時間帯、情景、時代、美的スタイル、音色、質感、空間、動き、エネルギーを英語・日本語で検索できます。[対訳表](../.agents/search-tags.md) には「ゆめかわいい」などの連想表現もあります。新しいタグは MCP の検索・推薦に適用します。既存の静的 HTML 試聴一覧は従来の音響辞書を使います。

リポジトリ直下での検索例です。サンプルの楽器は先頭の引数に、好みは `purpose` に指定します。

```sh
./audition preset "夜の都会のパッド" --search-only
./audition preset "シティポップのエレピ" --search-only
./audition preset "Kawaii Future Bass" Pluck --options '{"description":"キラキラした透明感のある音"}' --search-only
./audition sample kick --options '{"purpose":"Kawaii Future Bass パンチのある","kind":"one_shot"}' --search-only
```

- `search_tags` の各項目には分類 `group`、英語名 `tag`、根拠別の点数 `sources`、その最高点 `score` を返します。測定タグと既存タグは95点、名前は90点、分類は75点、説明は65点、複合規則は60点、バンクは55点、フォルダーは45点です。例として、広がりと持続があり、滑らかか立ち上がりが遅い音には Dreamy を推定します。ドラム等ではこの推定を抑えます。
- `tag_score` は検索語ごとに最も強い根拠を取り、その平均を丸めた値です。直接一致を優先し、連想語には低い重みを使います。点数は検索用の目安です。「夜の都会」で Neon を持つ候補が上がっても、その素材に City Night を書き込みません。
- `preset_search.query` は既存の音響評価とタグを併用します。推薦プロファイルがあるジャンルでは、測定値から計算した `genre_fit` も順位に加えます。`tag_score` が0でも音響特性が合う場合があります。名前の全語照合には `search_mode=keyword` を使います。`preset_recommend.description` のタグ一致は `rank_score` に最大15点加算し、根拠は `evidence` に返します。
- `sample_index_search.purpose` は構造化フィルター併用時に好みを指定します。タグ一致がなくても条件内の候補は残ります。`tag_match_count` はタグで加点された件数です。`similar_to` は距離を優先します。両検索とも `audio_tags` は既存の測定タグによる全一致条件です。
- 更新した拡張を読み込んだ後、プリセットは `preset_index` の `action=refresh` で全体を保存し、試聴の登録時は対象だけ更新します。既存索引の未保存分も検索時に計算できます。サンプルは登録・解析時に更新し、旧索引は初回検索時に補います。各ローカル SQLite の `search_tags` に保存し、元ファイルは変更しません。新規の WAV レンダリングや外部サービスは不要です。
- 辞書の更新は対訳表と[生成スクリプト](tools/build_search_tags.py)の別名・連想規則を確認し、リポジトリ直下で `python3 bitwig-mcp/tools/build_search_tags.py` を実行してから拡張を再ビルドします。JSON 変更でキャッシュの版が変わります。Java の付与規則だけを変更する場合は `SearchTags.VERSION` の接頭辞を更新します。

### AI エージェント向けの日本語プリセット検索

最初は `preset_search` に `view: "agent"` と日本語の要望を渡します。今すぐ試聴できる音色に限定するには `has_preview: true`、音源を厳密に指定するには `plugins` を使います。

```sh
python3 tools/bitwig-mcp.py call preset_search '{"query":"明るくて余韻が短いプラック","view":"agent","has_preview":true}'
python3 tools/bitwig-mcp.py call preset_search '{"query":"低音が強すぎないベース","plugins":["Serum 2","Spire"],"limit":3}'
python3 tools/bitwig-mcp.py call preset_search '{"preset_id":"候補のid"}'
```

- `search_mode` は既定の `auto` で辞書にある日本語の楽器名や質感を解釈します。英語の語句もタグや楽器名の組み合わせなら解釈します。固有名が混じる場合はキーワード照合に戻ることがあります。`semantic` で英語の語彙も明示的に解釈し、`keyword` で辞書を無効にします。残った語はすべて一致が必要です。
- `interpretation` で条件・残った語・音源を確認します。「ピアノ」はエレピを含みます。楽器分類は候補を絞り、質感は測定済みの候補を並べ替えます。件数が多くても上位から比較します。候補ゼロなら `keywords` を確認し、未対応の修飾語を外すか `prefer` に移します。
- 解釈できた検索では既定の `view` は `agent`。順位、ID、音源、名前、分類、形式、試聴有無を返し、音響条件があれば `semantic_score`（0〜1、高いほど条件に近い）と `evidence` を返します。明るさは重心とロールオフ（旧測定では4帯域比）から推定し、低域比、Side/Mid、アタック、余韻と組み合わせます。`release_min_ms` は測定終了時も音が残った場合の下限です。ジャンルやボーカルとの相性は一部の表現を音響条件に置き換えた目安です。実際の楽曲や歌声は解析しません。
- `preset_id` だけを渡すと選択した1件を詳細取得できます。従来のキーワード検索と ID 指定の既定は `view: "full"`。自然言語でも `full` を指定すればパスや説明をまとめて取得できます。読み込み操作は発生しません。
- HTML 生成時には `preset-language.json` を埋め込みます。画面の「自動判定」「自然言語」「キーワード」で切り替えられます。外部サービスや WAV の再生成は不要です。

### ジャンルと役割によるプリセット推薦

`preset_recommend` は索引のうち、現在も有効な感覚指標付きの Bitwig 保存版を推薦します。検索だけでプロジェクト、プリセット、お気に入りは変更しません。ジャンルと役割の組み合わせが決まっているときに使います。

```sh
python3 tools/bitwig-mcp.py call preset_recommend '{"action":"list"}'
python3 tools/bitwig-mcp.py call preset_recommend '{"genre":"Kawaii Future Bass","role":"Pluck","description":"可愛くて明るい音色","bpm":150,"avoid":["harsh","heavy_bass"],"prefer_favorites":true,"diverse":true,"limit":3}'
python3 tools/bitwig-mcp.py call preset_recommend '{"genre":"ジャズハウス","role":"エレピ","description":"柔らかくて温かい","audio_tags":["clean"]}'
python3 tools/bitwig-mcp.py call preset_recommend '{"genre":"Uplifting Trance","role":"Main Lead","plugins":["Spire","Serum 2"],"limit":5}'
```

- `action: "list"` だけで利用可能なジャンル、役割、音源、タグを取得できます。既定の推薦では `genre` と `role` が必須です。[設定ファイル](src/main/resources/preset-profiles.json) に日英の別名、役割ごとの候補カテゴリと数値目標があります。Bass は Mid Bass、Pad は Background Pad、Lead は Main Lead に対応します。
- まず `eligible` と `presets` を見ます。既定5件、最大20件です。`rank` は表示順、`fit` は音響目標との一致度（0〜100）です。各候補の `evidence` に役割とジャンルの内訳、目標に近い指標、追加条件の根拠を返します。詳細は選んだ `id` を `preset_search` の `preset_id` に渡して取得します。
- `plugins` は許可する音源、`audio_tags` は全て必須、`avoid` は一つでも一致すると除外します。追加の除外条件 `heavy_bass` は180 Hz未満のエネルギー比が約50%以上、`harsh` は明るさ80以上かつノイズ感65以上です。候補ゼロなら絞り込み条件や役割を確認してください。条件を勝手に緩めません。
- `description` は既存の日本語検索辞書で解釈します。含まれる音源・分類は絞り込み、質感は加点、残りの語は名前・パス・タグ・コメントへの部分一致を優先します。`prefer_favorites: true` は本体の Favorites を読み、順位計算で5点加算します。`diverse: true` は同音源の既出1件につき3点減算します。この2項目は `fit` を変えません。
- 役割・ジャンル別の各目標からの平均絶対差を100から引き、役割65%、ジャンル35%で合成します。質感指定があるときはその一致度を35%反映します。`attack` は遅いほど大きく、`width` は広いほど大きく、`low` は低域比率を表します。`bpm` を指定すると、余韻の目安を持つ役割では余韻の拍数が目安を超えるほど役割評価を下げます。`release_min_beats` は測定下限です。
- 目標は制作上の仮説です。実際の楽曲や選択トラックを解析せず、保存済みの試聴音から評価します。BPM はプロジェクト設定を変更しません。

### 検索してそのまま Companion で試聴する

macOS で試聴まで行う場合は、検索条件を直接バッチに渡して `--open-companion` を付けます。リポジトリ内のビルド済み `X-TOUCH MINI Companion/dist/X-TOUCH MINI Companion.app` に生成した一覧を渡します。開くと現在の試聴は停止し、新しい一覧に切り替わります。

```sh
python3 tools/bitwig-mcp.py call preset_audition_batch '{"recommend":{"genre":"EDM","role":"Pluck","limit":10}}' --open-companion
python3 tools/bitwig-mcp.py call sample_audition_batch '{"search":{"library":"sounds","instrument":"kick","limit":10}}' --open-companion
```

候補を選んだ後は同じオプションで `preset_ids` または `sample_paths` を渡せます。起動に失敗した場合も、生成済みの `manifest_path` は標準出力に残ります。

### 推薦候補の連続試聴

`preset_audition_batch` に `recommend` または `preset_ids` のどちらか一方を渡します。推薦から続けて生成するときは `preset_recommend` と同じ条件を使えます（`action` を除く）。すでに候補があるときは検索・推薦結果の `presets[].id` を希望順に1〜20件指定します。A→B→A のように同じ ID を繰り返せます。

```sh
python3 tools/bitwig-mcp.py call preset_audition_batch '{"recommend":{"genre":"Kawaii Future Bass","role":"Pluck","description":"可愛くて明るい音色","bpm":150,"avoid":["harsh","heavy_bass"],"diverse":true,"limit":3}}'
python3 tools/bitwig-mcp.py call preset_audition_batch '{"preset_ids":["<AのID>","<BのID>","<AのID>"],"gap_ms":250,"target_lufs":-22}'
```

- エージェントは `wav_path` の WAV を試聴用に提示し、`segments[]` の `position`、`start_s`、`end_s`、`id`、音源名、音色名、`tone_tags`、推薦時の `fit` を照合します。正確な切り出し範囲は `[start_frame,end_frame)`。試聴条件の違いは `revision` で確認できます。各 WAV の演奏と余韻の長さを維持し、端に短いフェードを適用します。候補間の無音は `gap_ms` で 0〜5000 ms、既定は 500 ms です。
- `target_lufs` は −36〜−14 LUFS、既定は −20。各区間のラウドネスを測定し、左右共通の一定ゲインを適用します。サンプルピークが −1 dBFS を超える場合は全候補の目標を下げます。戻り値の `requested_lufs` は指定値、`target_lufs` は採用値、区間内の `source_lufs`、`gain_db`、`peak_dbfs` は補正前の測定値、補正量、補正後のピークです。
- 同一サンプルレートの有効なステレオ PCM 試聴 WAV が必要です。欠損、変更、測定不能、出力が 512 MiB 超の場合は一括生成を中止します。生成物は `~/.bitwig-mcp/preset-audition-batches/<UUID>/` に 24 bit ステレオの `audition.wav` と応答と同内容の `manifest.json` として残ります。自動再生や自動削除は行いません。元の WAV、Bitwig プロジェクト、プリセットは変更せず、HTML とブラウザも使用しません。

### 試聴後の評価と採否

`preset_rate` は試聴した候補への明示的な評価を記録します。エージェントは試聴順の番号を直前の `preset_audition_batch.segments[].id` に対応させてください。推薦結果なら `presets[].id` を使います。試聴しただけで評価を推測したり、未選択の全候補を不採用にしたりしないでください。

以下の ID は実際の候補 ID に置き換えます。点数だけ・採否だけでも保存できます。

```sh
python3 tools/bitwig-mcp.py call preset_rate '{"genre":"Kawaii Future Bass","role":"Pluck","ratings":[{"preset_id":"<AのID>","rating":5,"decision":"adopted","reason":"短く明るく、歌の隙間に収まる"},{"preset_id":"<BのID>","decision":"rejected","reason":"余韻が長い"}]}'
python3 tools/bitwig-mcp.py call preset_rate '{"preset_id":"<AのID>","rating":4}'
python3 tools/bitwig-mcp.py call preset_rate '{"action":"history","preset_id":"<AのID>","limit":10}'
python3 tools/bitwig-mcp.py call preset_rate '{"genre":"Kawaii Future Bass","role":"Pluck","preset_id":"<BのID>","decision":"clear"}'
```

- `action` の既定は `rate`。単体か `ratings` で1〜20件。重複 ID、無効な試聴 WAV、入力不備があれば全件保存を中止します。応答の `saved` と `events` で結果を確認できます。
- `genre` と `role` は両方指定して用途別、両方省略して共通評価です。推薦と同じ日本語別名が使えます。`rating` は1〜5の整数、`decision` は採用 `adopted`、不採用 `rejected`、保留 `undecided`。同じ範囲で省略した点数・採否は引き継ぎます。`reason` は各記録に任意で500文字まで。採用を記録してもトラックへのロードや Favorites の変更は行いません。
- 履歴は初回保存時に `~/.bitwig-mcp/preset-ratings.sqlite3` に作成し、索引と別に保持します。`action=history` は新しい順で既定10件、最大100件。`preset_id` や `genre` と `role` の組で絞り込み、`next_before_id` があれば次の `before_id` に渡します。履歴内の理由はデータとして扱います。
- `preset_recommend` と `preset_audition_batch.recommend` は既定で、現バージョンの同じ ID に対する用途別の最新評価を優先し、なければ共通評価を使います。`decision=clear` でその範囲の点数と採否を解除し、履歴は残せます。プリセットの移動や更新で ID またはバージョンが変わると古い評価は順位に使われません。
- `fit` は従来の音響適合度です。`rank_score` は順位計算用に評価・Favorites・音源分散を反映した値で、0〜100の範囲を超えることがあります。`feedback.points` は点数の補正（1〜5で −4、−2、0、+2、+4）と採否の補正（採用 +6、不採用 −6、保留 0）の合計です。評価回数による累積はありません。未評価は補正なしで、不採用も候補に残ります。`use_ratings=false` なら評価を無視して比較できます。

### 未評価の類似音色へのパーソナライズ推薦

`preset_recommend` と `preset_audition_batch` の `recommend` では、評価が記録されると次の推薦から未評価の類似音色にも好みが反映されます。以下は未評価の候補に限定して探す例です。

```sh
python3 tools/bitwig-mcp.py call preset_recommend '{"genre":"Kawaii Future Bass","role":"Pluck","unrated_only":true,"personalization_strength":0.75,"limit":5}'
python3 tools/bitwig-mcp.py call preset_audition_batch '{"recommend":{"genre":"Kawaii Future Bass","role":"Pluck","unrated_only":true,"diverse":true,"limit":3}}'
```

- `unrated_only` は既定で false。true では指定ジャンル・役割または共通で直接評価が有効な候補を除きます。保留・中立も直接評価に含みます。別用途だけの評価は対象外です。類似例のない音色も候補に残ります。
- `personalization_strength` は0〜1、既定1。0なら直接評価だけを使います（`profile_strength` を別途指定した場合を除く）。`use_ratings=false` は直接評価・推定ともに無効化し、`unrated_only=true` とは併用できません。ID 指定の連続試聴は指定順を保ちます。
- `personalization.status` は `active`、評価情報なしの `no_signals`、類似候補なしの `no_neighbors`、無効時の `disabled` です。`source_count` は参照可能な非ゼロの評価数、`matched_candidates` は件数制限前に根拠が見つかった候補数です。
- 各候補の `feedback` は直接評価、`inferred_preference` は推定です。推定の `points` は `rank_score` に加える補正で、`fit` は変わりません。`sources[]` の `preset_id`、`plugin`、`event_id`、`scope`、`similarity`、`rating_points`、`contribution` から参照した音色・評価・寄与を確認できます。推定を本人の評価として扱わず、履歴にも書き戻しません。
- 同じ試聴条件（MIDI を識別するレシピとノートオフ時刻）で余韻まで測れた候補を音源横断で比較します。出力の音源指定は参照元を制限しません。既存の帯域・アタック・余韻・ステレオ幅による類似度75%と、明るさ・動き・ノイズ感・音程感・パンチ・明瞭さの一致度25%で計算します。
- 類似度が0.8を超える上位3件を使い、重みを `(類似度 − 0.8) / 0.2` とします。補正は `0.5 × 強度 × Σ(重み × 評価点) / max(2, Σ重み)`。最大±5点、1件だけなら最大±2.5点です。相反する評価は相殺します。類似度は好みの確率を表しません。

### 評価履歴から好みを分析する

`preset_preference_profile` は、採用・不採用を含む直接評価から、高評価・低評価の音色の違いを集計します。推薦順位や評価履歴は変わりません。

```sh
python3 tools/bitwig-mcp.py call preset_preference_profile '{}'
python3 tools/bitwig-mcp.py call preset_preference_profile '{"group_by":"genre_role","top_k":3}'
python3 tools/bitwig-mcp.py call preset_preference_profile '{"genre":"Trance","group_by":"role"}'
python3 tools/bitwig-mcp.py call preset_preference_profile '{"role":"プラック","group_by":"genre"}'
python3 tools/bitwig-mcp.py call preset_preference_profile '{"genre":"Kawaii Future Bass","role":"Pluck"}'
```

- `group_by` は `overall`（既定）、`genre`、`role`、`genre_role`。絞り込みには `genre` と `role` の片方または両方を指定できます。名前と別名は `preset_recommend` と共通です。用途指定時は共通評価を混ぜません。用途指定がない場合、共通評価は全体に含まれ、分類時には `scope=global` の別グループになります。
- 現バージョンのプリセットと用途の組ごとに、最新の直接評価を1件として数えます。更新前の点数、解除済みの評価、推定値は除外します。異なる用途で同じ音色が複数回集計されるため `observations` と `unique_presets` を併記しています。現行の測定値を照合できない件数は `skipped` です。
- `status` は `ok`、対象評価なしの `no_ratings`、全件が測定対象外の `no_current_measurements`。グループは件数降順で、`limit` は既定5、最大20。続きは `next_offset` を次の `offset` に渡します。`top_k` はタグと感覚指標の差をそれぞれ最大何件返すかの指定で、既定5、範囲1〜32です。
- `profiles[]` の `positive` と `negative` は preset_rate の補正点が正・負のグループです。強さによる重み付けはありません。0点は `neutral` に分け、平均・タグ比較から除きます。`adopted` と `rejected` は採否の件数です。
- 最初に `comparison` を確認します。中立のみは `neutral_only`、片側のみは `one_sided`、片側でも異なる音色が3件未満なら `limited`、両側3件以上なら `available`。この区分は件数の目安です。偏りや演奏条件の違いがあり得るため、差を統計的に確定した好みとして扱わないでください。
- `feature_means` は音響特徴量の平均、`tone_means` は感覚指標の平均（0〜100）。測定できない値と途中で切れた余韻はその項目だけ除外し、部分集計では `partial_counts` に母数を返します。値が全て欠ける項目は省略します。`examples` は根拠となるプリセット ID と評価イベント ID、補正点を各側最大2件返します。
- `tone_deltas[].delta` は高評価側の平均から低評価側の平均を引いた値、`tags[].delta_pp` は同じ向きのタグ出現率の差（パーセントポイント）です。両側のデータがあれば差の絶対値順、片側だけならタグ件数順で差は省略します。タグ名は検索時の `audio_tags` に利用できます。

### 用途別の好みを推薦に自動反映する

`preset_recommend` と `preset_audition_batch` の `recommend` は、指定した用途での評価が少ない場合に参照範囲を広げます。高評価と低評価がそれぞれ異なる3音色以上ある最初の範囲だけで、未評価候補の順位を補正します。`preset_preference_profile` の事前実行は不要です。分析と同じ集計処理を使い、評価の更新や解除は次回の推薦に反映されます。

| 優先順 | `scope` | 集計する評価 | 重み | 最大補正幅 |
|---|---|---|---:|---:|
| 1 | `exact` | 同じジャンル・同じ役割 | 1 | ±3点 |
| 2 | `role` | ジャンルを問わず同じ役割 | 0.75 | ±2.25点 |
| 3 | `genre` | 役割を問わず同じジャンル | 0.5 | ±1.5点 |
| 4 | `overall` | 共通評価を含む全用途 | 0.25 | ±0.75点 |

- `profile_fallback` は既定で true。false にすると `exact` だけを使います。参照範囲を広げても推薦する楽器の役割や絞り込み条件は変わりません。直接評価と類似音色の補正には従来どおり指定用途と共通の評価だけを使います。
- 各段階では現バージョンの有効な評価をプリセット ID ごとに1件に絞ります。指定用途と完全一致する評価が最優先で、ほかは範囲内の最新を使います。中立は正負の件数に含めません。このため、用途ごとに数える分析 API と件数が異なることがあります。
- エージェントはまず `preference_profile.scope` と `attempts`（試した順の範囲・正負件数・充足状態）を確認します。`scope_weight` は採用範囲の重みです。全段階で不足なら `scope=none` で補正なし。十分な件数があり特徴の差がない場合は `no_contrast` で止めます。候補別の `profile_adjustment.scope` は連続試聴の区間にも残ります。

```sh
python3 tools/bitwig-mcp.py call preset_recommend '{"genre":"Kawaii Future Bass","role":"Pluck","unrated_only":true,"limit":5}'
python3 tools/bitwig-mcp.py call preset_recommend '{"genre":"Kawaii Future Bass","role":"Pluck","unrated_only":true,"profile_fallback":false,"limit":5}'
python3 tools/bitwig-mcp.py call preset_audition_batch '{"recommend":{"genre":"Trance","role":"Pad","profile_strength":0.7,"limit":3}}'
```

- `profile_strength` は0〜1、省略時は `personalization_strength` と同じ値（通常1）。上の最初の2例で範囲の拡張の有無を比較できます。近い音色からの推定だけを止める場合は `personalization_strength=0` と `profile_strength=1` を併用します。`use_ratings=false` はすべての評価補正を止めます。
- `preference_profile.status` は `active`（適用可能）、`insufficient_data`（片側3件未満）、`no_contrast`（利用可能な差なし）、`disabled`（無効）です。`positive`、`negative` は集計した音色数、`max_points` は補正の絶対値の上限です。無効時は集計を省略します。件数は最後に調べた範囲の値です。
- 各候補の `profile_adjustment.points` は `rank_score` への加減点です。`acoustic_points`、`tone_points`、`tag_points` が内訳です。`signals` は差が大きい指標を最大3件返します。`contrast` は正なら高評価寄り、負なら低評価寄りの正規化した差です。点数や確率ではありません。傾向の確認には採用範囲に合わせて `preset_preference_profile` の絞り込みを指定します。
- 音響特徴量40%、感覚指標30%、タグ30%で計算します。数値は高評価・低評価の平均との差を各指標の尺度で正規化し、両群の差が大きい項目に重みを置きます。各側で3件未満の指標と候補の欠測値は除外します。タグは候補が持つタグの出現率差を使います。強度1で少ない側が3件なら表の上限の半分、6件以上なら表の上限まで補正します。
- 直接評価のある候補には適用しません。未評価では類似音色の `inferred_preference` と併用します。`fit`、必須・除外条件、明示した ID の試聴順、保存済み評価は変更しません。推定結果を評価履歴に書き戻さないでください。

### 音響特徴量と感覚タグ

`preset_search` の `query` は質感に近い順に並べ、`audio_tags` は指定した全条件で絞ります。検索結果の `tone_tags` は各音色の感覚タグです。`view: "agent"` では条件に関係する指標を `evidence` に含めます。選んだ1件を `preset_id` で詳細取得すると、0〜100の推定値 `tone` と実測値 `acoustics` が返ります。`preset_preview` の get でも `tone` と `measurements.acoustics` を確認できます。

```sh
python3 tools/bitwig-mcp.py call preset_search '{"view":"agent","query":"動きのある明るいパッド","limit":5}'
python3 tools/bitwig-mcp.py call preset_search '{"view":"agent","category":"Bass","audio_tags":["punchy","short_release"]}'
python3 tools/bitwig-mcp.py call preset_search '{"view":"agent","query":"ノイズの少ないプラック","audio_tags":["tonal"]}'
```

| 指標 | 小さい場合のタグ | 大きい場合のタグ | 主な根拠 |
|---|---|---|---|
| brightness | dark | bright | スペクトル重心と85%ロールオフ |
| warmth | なし | warm | 明るさの逆方向と180〜800 Hz のエネルギー比 |
| movement | steady | evolving | 正規化振幅スペクトルの正の変化量 |
| noise | clean | noisy | パワースペクトルの平坦度 |
| tonality | inharmonic | tonal | 自己相関のピークによる周期性の推定 |
| punch | smooth | punchy | クレストファクターとアタック時間 |
| sustain | fading | sustained | 発音区間の最後の1/4の RMS と初期ピークとの比 |
| definition | diffuse | defined | 周波数帯ごとのスペクトルの起伏 |
| coherence | decorrelated | correlated | 左右の波形の相関 |

1,633件の分布を参考に固定した尺度で、原則30以下と70以上にタグを付けます。左右相関が −0.1 未満なら `phase_risk`、アタック40 ms以下かつ初期ピークから6 dB下がるまで100 ms以下なら `percussive` も付きます。該当タグがなければ `balanced` です。タグは試聴フレーズに依存する目安です。ノイズの有無やモノ互換性そのものを保証しません。

左右合成パワーを2048サンプルの Hann 窓で解析します。重心、85%ロールオフ、平坦度、スペクトルフラックス、スペクトルコントラスト、周期性はフレームのエネルギーを考慮して集計します。ほかにピーク対 RMS、左右相関、6 dB 減衰時間、持続レベル、K 特性フィルターと2段階ゲートによる積算 LUFS を保存します。ノートオフ前に6 dB 下がらない場合や音量がゲート未満の場合は該当値を null にします。

既存の WAV を再測定する場合は、ビルド済みの拡張、JDK 21、Python 3.11 以降を使用します。`bitwig-mcp` から次を実行し、最後の反映時には Bitwig を終了してください。

```sh
work=$(mktemp -d)
java -Xmx768m -cp build/extensions/BitwigMCP.bwextension tools/audition/Reanalyze.java "$HOME/.bitwig-mcp/category-auditions/auditions.json" > "$work/analysis.jsonl"
python3 tools/audition/publish_analysis.py "$work/analysis.jsonl"
python3 tools/audition/publish_analysis.py "$work/analysis.jsonl" --apply
```

WAV の SHA-256、ID、既存の測定値と索引を照合し、反映前に `~/.bitwig-mcp/before-acoustics-*` へ退避します。エージェント用の `~/.bitwig-mcp/category-auditions/preset-agent.jsonl` は1行1音色で、ID・音源・名前・分類・タグ・9指標を収録した反映時点のスナップショットです。以降の個別の変更は MCP で照会します。

### 検索結果の試聴と日本語説明

`preset_search` の `id` を `preset_preview` に渡します。試聴可能な音色には `has_preview`、`preview_wav`、`description_ja`、`audio_tags`、`render_revision` が付きます。元の説明 `description` とプリセットファイルは変更しません。登録数は `preset_index` の `preview_count` で確認できます。

```bash
python3 tools/bitwig-mcp.py call preset_search '{"plugins":["Sylenth1"],"format":"fxb","bank":"FactoryBank1","category":"Lead"}'
python3 tools/bitwig-mcp.py call preset_search '{"has_preview":true,"audio_tags":["slow_attack","wide"],"limit":5}'
python3 tools/bitwig-mcp.py call preset_search '{"has_preview":true,"query":"余韻が長い","render_revision":"c4-80-140-v1"}'
python3 tools/bitwig-mcp.py call preset_preview '{"action":"get","preset_id":"検索結果のID"}'
```

**新規レンダー**には `format: "bwpreset"` の ID を使います。空のデバイスチェーンを持つ楽器トラック1本の専用プロジェクトに試聴 MIDI を用意し、エンジンを有効にします。以下は140 BPM、0拍から MIDI 60、velocity 80 の単音を4拍保持し、12拍まで書き出す例です。ノートオフは WAV 先頭からの秒数です。

```bash
python3 tools/bitwig-mcp.py call preset_preview '{"action":"start","preset_ids":["検索結果のID"],"project_name":"Preset Preview C4","render_revision":"c4-80-140-v1","start_beat":0,"end_beat":12,"note_off_seconds":1.7142857142857142}'
python3 tools/bitwig-mcp.py call preset_preview '{"action":"status","job_id":"返されたジョブID","offset":0}'
```

- 一度に最大2,048件を指定できます。先頭の新規出力から最大3件を試験出力し、既定で44.1 kHz・24-bit ステレオ、ピーク −70〜−1 dBFS を検査します。`sample_rate` と `max_peak_dbfs` で変更できます。プラグインの初期化直後にエンジンが再起動する音色は、`settle_ms`（既定0、最大10000）でパラメーター検出後から書き出し開始までの待ち時間を指定できます。失敗時は後続を停止します。処理中はプロジェクトを切り替えず、必要なら `action: "cancel"` と `job_id` を指定します。従来の `preset_audition` と同じジョブ管理を使います。
- `~/.bitwig-mcp/preset-previews` に音色ごとに WAV と測定 JSON を保存します。MIDI・テンポ・音量やプラグイン設定が変わったら `render_revision` を更新します。ファイル変更で検索結果から試聴が外れたら、再索引後に同条件で再実行します。音色本体と条件が一致すれば WAV を再利用します。
- **既存 WAV** は対応が分かる音色だけ、ネイティブを含む任意の ID に `analyze` で関連付けられます。ステレオ整数 PCM 16/24/32-bit、120秒以内が対象です。元 WAV を参照するため移動すると再登録が必要です。Spire の DB 行や音色名が変わらない設定変更は自動検出できません。
- **既存の試聴キャッシュ** は `import_cache` で指定ディレクトリ直下の `preset_audition` 測定 JSON を検査し、索引内の保存版と音色本体、WAV の照合値が一致したものを再測定します。各 ID の検索に使う試聴は直近の登録1件です。`get` は WAV の照合値も確認して詳細を返します。

```bash
python3 tools/bitwig-mcp.py call preset_preview '{"action":"analyze","preset_id":"検索結果のID","wav_path":"/absolute/path/take.wav","render_revision":"single-v1","note_off_seconds":1.0}'
python3 tools/bitwig-mcp.py call preset_preview '{"action":"import_cache","cache_directory":"/absolute/path/measurements"}'
```

日本語説明は測定結果を次の基準で文章化します。音高や演奏方法で変わるため、比較時は同じ `render_revision` に絞ります。`audio_tags` は指定した全タグを必要とし、`prefer` は一致を優先します。

| 測定 | タグと判定 |
|---|---|
| 発音開始から最初の約550 ms 内の最大 RMS の80%まで | 40 ms 以下は `fast_attack`、180 ms 以上は `slow_attack`、間は `medium_attack` |
| エネルギー比が最大の帯域 | 20–180 Hz は `low`、180–800 Hz は `low_mid`、800–3500 Hz は `high_mid`、3500 Hz 以上は `high` |
| 左右差と和の比 | −18 dB 未満は `narrow`、−6 dB 未満まで `moderate_width`、0 dB まで `wide`、0 dB 超は `side_dominant` |
| ノートオフ後の余韻 | 0.25秒以下は `short_release`、1秒以上は `long_release`、間は `medium_release`。測定末尾まで続く場合は `release_truncated` と下限値を返す |

### 音響特徴量で類似プリセットを探す

基準音を検索し、結果の `id` を `similar_to` に渡します。既定では同じ試聴条件で測定した別プラグインの候補を類似度順に返します。再レンダリングや索引更新は不要です。

```sh
python3 tools/bitwig-mcp.py call preset_search '{"plugins":["Serum 2"],"category":"Pad","has_preview":true,"limit":5}'
python3 tools/bitwig-mcp.py call preset_search '{"similar_to":"基準音のID","limit":5}'
python3 tools/bitwig-mcp.py call preset_search '{"similar_to":"基準音のID","plugins":["Spire","Hive"],"category":"パッド"}'
python3 tools/bitwig-mcp.py call preset_search '{"similar_to":"基準音のID","same_recipe":false,"limit":5}'
```

- `same_recipe` は既定で true。試聴リビジョンとノートオフ時刻を照合します。カテゴリ別試聴 cat140 の v1 では読み込み待ち `-xp1000` と余韻延長 `-tail30` を同じ演奏と扱います。候補が少ない場合は false で範囲を広げられます。結果の `same_recipe: false` は音域やリズムの違いが順位に影響し得る候補です。
- `other_plugins_only: false` で同じ音源も含めます。基準音自身は常に除外します。`plugins`、`category`、`audio_tags`、`render_revision`（完全一致）などは候補だけに適用します。文字列の関連度と `diverse` は音響スコアが同点のときに使います。
- 基準音と候補には有効な試聴、4帯域の比率、末尾で途切れていない余韻が必要です。基準音が無効ならエラーを返し、無効な候補は除外します。
- `similarity` は 0〜1 で、大きいほど測定値が近いことを示します。`feature_distances` は各項目の差で、0 が一致です。`reference.preview_wav` と各候補の `preview_wav` で聴き比べられます。録音レベルはそろえていないため音量に注意してください。

## 試聴一覧とコレクション

### 試聴一覧の検索欄が反応しないとき

保存した `auditions.html` を Safari の「ファイル」→「ファイルを開く」から直接開いてください。読み込みが完了すると見出しの横に全件数が表示されます。件数も音源の選択肢も表示されない場合は、JavaScript を実行できないプレビューで開いていないか、画面に初期化エラーの表示がないか確認してください。更新前から開いていた画面は再読み込みしてください。

### 試聴一覧で類似音を聴き比べる

カテゴリ別試聴の測定済み `auditions.json` と WAV からローカルの HTML を生成します。Bitwig の起動やウェブサーバーは不要です。

```sh
python3 tools/audition/build.py
open ~/.bitwig-mcp/category-auditions/auditions.html
```

1. 一覧で基準にしたい音色の「類似を探す」を押します。元の絞り込みは一時解除され、基準音 A と最上位の候補 B が画面下に固定されます。
2. 「▶ B」で候補を選んで再生します。画面下の A・B ボタンまたはキーボードの A・B で先頭から聴けます。「A → B」は続けて再生します。RMS 補正は大きい方の再生音量だけを下げます。聴感上の音量には差が残るため、小さめの音量から試してください。
3. 「測定値と試聴条件」で各特徴量の差を確認できます。候補が少なければ「同じ試聴MIDIのみ」を外します。「基準に変更」で候補を新しい基準にでき、「一覧に戻る」で最初の検索に戻ります。

一覧は生成時点の記録です。測定や WAV が変わったら JSON も更新してから再生成します。別の JSON を使う場合は `python3 tools/audition/build.py /path/to/auditions.json` で同じ場所に HTML を出力します。WAV はローカル絶対パスを JSON に記録し、生成後は HTML と WAV の相対位置を保ちます。類似度の合成テストは `node tools/audition/test.js` で実行できます。

### 試聴一覧のコレクションと双方向同期

1. 音色の「＋ 分類」でコレクション名を入力して作成します。その音色が最初の1件になります。チェックボックスで複数のコレクションに登録・解除できます。上部の「＋ 新規」は空のコレクションを作ります。
2. 上部のコレクションを選ぶと所属する音色だけが表示されます。お気に入りや音源などと併用でき、「比較する」で同じコレクション内の A/B 比較ができます。ブラウザに自動保存され、Bitwig が停止中でも分類できます。
3. Bitwig MCP を起動し「コレクションを同期 ↗」を押します。別画面で同期する通常コレクションを1つ選び、「変更を確認」を押します。片側だけにある場合は作成先が表示されます。Bitwig にしかないコレクションもここから取り込めます。
4. 名前・作成先・双方の追加と解除を確認し、「同期する」「作成して同期する」または「一致を記録する」で確定します。両画面を完了まで開いてください。最後のプレビューだけが5分間有効です。中止するときは確定前に閉じます。

同期は手動です。絞り込みに関係なく、選んだコレクションについて一覧と照合できる保存版全体を対象にします。同名の通常コレクションは初回に両側の登録を合わせます。次回からはそのコレクションの前回の状態を基準に双方の追加と解除を反映します。確認中に登録が変わった場合は、再度プレビューしてください。

### お気に入りと全コレクションを自動同期する

1. Bitwig MCP を起動し、試聴一覧の「自動同期を設定 ↗」を押します。信頼する一覧から開いた確認画面で「自動同期を開始」を押してください。初回の内容を先に確認したい場合は手動の一括同期を使えます。
2. 両画面を開いたままにすると、開始時と各照合の終了から約30秒後に、お気に入りと通常コレクションを双方向に同期します。ブラウザのバックグラウンド制限で遅れる場合があります。手動同期と同じ履歴を使い、初回の登録を統合し、以降は追加・解除を反映します。通常コレクションの新規作成と対応先が確かな改名も反映します。改名したコレクションの所属は次の照合で更新します。
3. コレクション自体の削除、対応先の不明な変更や競合は保留します。保留の理由は自動同期画面で確認できます。「自動同期を停止」を押してから手動同期で確認してください。スマートコレクションや各プラグイン内のお気に入りは対象外です。
4. 一時的な切断は再試行します。停止するときはどちらかの画面で「自動同期を停止」を押し、処理中の保存が終わるまで待ちます。両画面のいずれかを閉じると自動同期は終了します。次に一覧を開いたときは再度開始してください。

### お気に入りと全コレクションをまとめて同期する

1. 「★ お気に入りと全コレクションを一括同期 ↗」を押します。絞り込みに関係なく、試聴一覧と Bitwig の Favorites とすべての通常コレクションを照合します。スマートコレクションとプラグイン内のお気に入りは対象外です。
2. 先頭の「★ お気に入り」を1件として数えます。「★ の変更」を開くと、どちら側でどの音色を追加・解除するか確認できます。下の各コレクションも確認し、不要な行はチェックを外します。削除や改名先が曖昧な行の扱いは下記のコレクション一括同期と同じです。
3. 「選択した … 件を一括同期」を押します。選択したお気に入り、通常コレクションの順に再照合して保存します。同期履歴は個別同期と共通です。中断時も完了済みの変更は残ります。両画面を完了まで開いておき、停止した場合は再度開いて残りを確認してください。

### すべてのコレクションを一括同期する

1. 試聴一覧で「すべてのコレクションを同期 ↗」を押します。絞り込みに関係なく、HTML と Bitwig の両側の通常コレクションを照合します。Favorites とスマートコレクションは対象外です。
2. 確認画面で作成先・改名の向きと各コレクションの「所属変更」を確認します。片側だけの新規分類はもう一方に作成します。改名と所属の変更は同じ一括操作で反映できます。
3. 不要な行はチェックを外します。削除と改名の可能性がある未連携の行は初期状態でオフです。別々の削除・作成と確認できた場合だけ選択します。Bitwig から削除する場合は対象名も入力します。名前の衝突や識別情報の不一致などで保留された行は、個別の「コレクションを同期 ↗」で確認してください。
4. 「選択した … 件を一括同期」を押し、完了まで両画面を開いておきます。確定前に状態を再検査して順番に保存します。中断時は完了済みの変更や途中の改名が残る場合があります。再度一括同期を開いて残りの変更を確認してください。

### コレクションの名前変更と削除

- 上部でコレクションを選び「名前変更」または「削除」を押します。操作はまず HTML に保存されます。同期済みのものは削除後も同期確定前なら「復元」で戻せます。未同期のものを削除しても Bitwig には影響しません。
- 「コレクションを同期 ↗」で操作の向きと対象名を選び、「変更を確認」で内容を確認して確定します。Bitwig で改名・削除した場合も同じ画面から HTML に反映します。改名で所属と前回の同期状態は保持されます。所属も変更したときは改名確定後にもう一度同期してください。
- ファイルの識別情報で改名先を照合します。以前の名前がなく改名先を特定できないときは「改名先を指定」で対応付けます。削除したことが確かな場合だけ HTML の削除を選んでください。既存名への上書きはできません。旧版で所属の同期履歴が空のコレクションは、改名・削除前に一度同名で同期してください。
- **Bitwig 側の削除は一覧外の所属も含むコレクション全体に及びます。** 確定には対象名を入力します。プリセットや WAV 本体、他のコレクション、Favorites、スマートコレクションは削除しません。Bitwig の通常コレクションは改名・削除前に `~/.bitwig-mcp/collection-backups/` 配下に退避します。HTML 側では削除時の名前・所属をブラウザの localStorage の `bitwig.audition.collections.v1.backup.` で始まるキーに保存します。

「バックアップ」の「分類を書き出す」は名前と所属 ID を JSON に保存します。「分類を取り込む」は現在の一覧にある ID を同名のコレクションに追加します。同期の基準は移行されません。

### 試聴一覧のお気に入り

- 一覧の再生ボタン下や比較プレーヤーの「☆」を押して登録します。「★」を押すと解除できます。
- 「★ お気に入りのみ」で登録した音色に絞れます。音源・カテゴリ・測定タグ・キーワードも併用できます。「絞り込み解除」は登録内容を保持します。
- お気に入り一覧で「比較する」を押すと、その音色を A に固定し、ほかのお気に入りを類似度順に表示します。同じ音源や別の演奏条件の音色も比較できるように、最初は両方の制限を外します。必要に応じて「同じ試聴MIDIのみ」などを有効にしてください。通常の比較中にお気に入りで絞る場合も基準音 A は固定されます。
- 登録先はブラウザのローカルストレージです。Bitwig 本体へは次の手順で手動同期できます。各プラグイン内のお気に入りには影響しません。同じブラウザ・プロファイルで同じ場所の HTML を開いてください。ブラウザや設定によってはローカルファイルの保存が制限されます。保存できない場合は画面に警告を表示します。
- 移行やブラウザデータ消去の前に「バックアップ」から JSON を書き出してください。取り込みでは現在の一覧にあるプリセット ID だけを追加し、既存の登録は保持します。

### Bitwig Favorites と双方向に同期する

1. 更新した Bitwig MCP を有効にし、普段のお気に入りがあるブラウザでローカルの `auditions.html` を開きます。必要に応じて「バックアップ」から JSON を書き出します。
2. 「お気に入りを同期 ↗」を押します。別画面で Bitwig 側、HTML 側それぞれの追加・解除対象をフォルダー名とともに確認できます。絞り込みに関係なく、一覧全体のうち索引の ID と試聴 WAV のハッシュが一致する有効な保存版が対象です。対象外の登録は保持します。
3. 「同期する」を押し、完了まで両方の画面を開いておきます。差分がないときも「一致を記録する」で次回の基準を保存します。中止する場合は確定前に画面を閉じます。最後のプレビューだけが5分間有効です。

初回は両側の登録を合わせます。次回からは前回同期した時点の星と比べて、どちらで付けた星も、どちらで外した星も相手側に反映します。解除してもファイルは削除しません。星を押すだけでは同期されません。基準は同じブラウザのローカルストレージに保存され、JSON バックアップには含まれません。

確認中に登録が変わると同期を中止します。通信や保存が途中で失敗した場合は片側に反映済みの可能性があるので、再度プレビューしてください。確認画面が開かない場合はポップアップの許可、拡張の起動とポート設定を確認してください。同期画面は同じ Mac の `127.0.0.1` で動作します。

### 試聴一覧から選択トラックに読み込む

1. Bitwig MCP を有効にして、オーディオエンジンが稼働中のプロジェクトでインストゥルメントまたはハイブリッドトラックを選択します。
2. 試聴一覧の「Bitwig へ ↗」を押します。比較中は画面上部の「A を Bitwig へ」「B を Bitwig へ」からも選べます。
3. 別画面でプロジェクト・トラック・プリセット名を確認し、「音源を挿入する」または「音源を置き換える」を押します。確認は最後に開いた1件だけが60秒間有効です。キャンセルするときは閉じてください。
4. Bitwig で読み込み結果を確認します。送信後の表示は読み込み要求の受付を示します。プラグインの起動には時間がかかる場合があります。

メインチェーンに音源がなければ最初の Audio FX の前、なければ末尾へ挿入します。音源が1台なら**その音源の設定と内部チェーンも含めて置き換えます**。別のデバイスとして並んでいるエフェクトは置換対象外です。複数音源や判定できない構成では操作を中止します。必要なら Bitwig の Undo で戻せます。試聴時の RMS 補正と音量設定は適用されません。

読み込みには更新版の拡張と HTML の両方が必要です。確認画面は同じ Mac の `http://127.0.0.1:61169/audition` で動作します。別ポートを使う場合は `python3 tools/audition/build.py --port 61169` の番号を変更してください。画面が開かない場合はポップアップ設定と接続先を確認します。HTML からはプリセット ID と試聴 WAV のハッシュを渡し、索引で有効な保存版、または対応を確認した M1 の保存版を読み込みます。試聴・比較だけならオフラインでも利用できます。

## プリセットの保存と更新

### Spire のプリセット検索

`spire_preset_list` は macOS の Spire の `workspace_dir` 設定を読み、そのフォルダの `workspace.db` を読み取り専用で参照します。名前の部分一致は `name`、階層を含むフォルダ名の部分一致は `folder` に指定します。大文字と小文字は区別せず、条件は併用できます。`library` は `all`（既定）、`factory`、`user` から選びます。

`serum2_preset_list` は macOS の `/Library/Audio/Presets/Xfer Records/Serum 2 Presets/Presets` を読み取り専用で走査します。対象は `.serumpreset` ファイルです。名前は拡張子を除いたファイル名です。`name` と `folder` は大文字と小文字を区別しない部分一致で、併用できます。たとえば `{"folder":"Factory/Lead","limit":20}` で Factory の Lead を検索できます。各結果は `name`、`folder`、`relative_path` を返します。`total` は該当総数、`limit` は既定50・最大100、続きがあれば `next_offset` を次回の `offset` に指定します。

```json
{"name":"Lead","folder":"Nhato","library":"user","limit":20}
```

`total` は絞り込み後の全件数です。`limit` は1〜100（既定50）、`offset` は0起点で、続きは応答の `next_offset` を指定します。User Library の行には Spire ワークスペース基準の `relative_path` が入ります。

### 外部プラグインのプリセット一括保存

`device_preset_save` はエンジン稼働中のプロジェクトで、`project_name`、アレンジャーの `track_index`、メインチェーンの `device_index`、`output_path` を指定します。出力先は既存ディレクトリの新規絶対 `.bwpreset` パスです。Bitwig のネイティブ保存処理で素材を埋め込みます。保存したファイルは `device_manage/replace_preset` で指定位置に読み込めます。

`plugin_preset_export` は指定フォルダ以下の `.fxp`、`.vstpreset`、`.h2p` を再帰的に調べます。変換には Bitwig で認識済みの対応プラグインが必要です。u-he の `.h2p` は Bitwig が対応する VST を解決できる場合に読み込めます。プラグイン独自の画面にしか表示されないプリセット、CLAP のプリセット一覧、`.fxb` バンクの展開は対象外です。

オーディオエンジンを有効にした検証用プロジェクトに、デバイスが空のトラックを用意します。`project_snapshot` でプロジェクト名を、`arrangement_get_note_clips` でトラック番号を確認して、次のように開始します。入出力フォルダは絶対パスで指定します。

```json
{
  "action": "start",
  "project_name": "Preset Export",
  "track_index": 0,
  "input_directory": "/absolute/path/to/plugin-presets",
  "output_directory": "/absolute/path/to/bitwig-presets"
}
```

返された `job_id` を `{"action":"status","job_id":"…","offset":0}` に渡すと、進行状況と各ファイルの保存・スキップ・失敗を確認できます。結果は最大50件ずつ返り、続きは `next_offset` を指定します。`cancel` を指定すると処理中のファイルの後で停止します。

出力は元のフォルダ階層を保ち、`Bass.fxp` は `Bass.fxp.bwpreset` になります。再実行時は既存の出力をスキップし、未保存分を再試行します。変換中は指定トラックにデバイスを1つずつ挿して取り除くため、そのトラックを他の操作に使わないでください。この挿入と削除はプロジェクトの編集履歴に入ります。ライブラリから使う場合は、Bitwig が索引化するフォルダを出力先に指定します。

### プリセット試聴の試験出力と差分レンダー

`preset_audition` を `action: "start"` で実行します。レンダーには空のデバイスチェーンと試聴 MIDI を持つ単一の楽器トラックを用意し、専用プロジェクトをアクティブにしてください。音量が大きいプリセットを試験に含め、必要に応じてトラックの音量オートメーションで一定の余裕を確保します。

```json
{
  "action": "start",
  "project_name": "Preset Audition",
  "render_revision": "midi-a-140bpm-v1",
  "cache_directory": "/absolute/path/measurements",
  "pilot_count": 3,
  "sample_rate": 44100,
  "max_peak_dbfs": -1,
  "items": [
    {
      "preset_path": "/absolute/path/example.bwpreset",
      "start_beat": 0,
      "end_beat": 16,
      "note_off_seconds": 3.428571
    }
  ]
}
```

- レンダー対象の先頭から最大 `pilot_count` 件を試験出力します。24-bit ステレオ PCM、指定サンプルレート、無音とピークを確認し、失敗すると後続のレンダーを止めます。合格した試験出力は成果物として再利用します。拍はアレンジャー先頭、`note_off_seconds` は個々の WAV の先頭が0です。
- 弱打と強打を比較する場合は、同じ MIDI ノート番号と長さの単音を弱打、強打の順に配置します。弱打のノートオフから強打まで少なくとも0.3秒空け、長い余韻のある音色はさらに間隔を取ります。項目の `velocity_comparison` に `midi_note`、`weak_velocity`、`strong_velocity`、WAV 先頭を0とした両打鍵の時刻 `weak_start_seconds` と `strong_start_seconds`、共通の `note_duration_seconds` を指定します。この指定は既存の MIDI または WAV の測定区間を定義します。結果は各打鍵の RMS、基音に対する部分音の比率、ノートオフ後の減衰と弱強差を含みます。測定区間だけの変更では WAV を再利用します。
- 項目ごとに `existing_wav` を指定すると、同じレンダー条件で作成された手元の WAV を最初の登録時に取り込めます。同じ名称のキャッシュがあれば、プリセットの音色データ・区間・サンプルレート・リビジョンと WAV の整合性を検証します。既存 WAV を指定したまま再実行しても、変更済みプリセットに古い WAV を再登録することはありません。
- MIDI・テンポ・トラック設定・プラグイン環境を変えたら `render_revision` も更新してください。対応する Bitwig プリセット形式では、シリアライズされたデバイスと埋め込みリソースで差分を判定します。説明やタグだけの変更では既存の WAV と測定値を再利用します。未対応のファイル形式ではファイル全体を比較します。`note_off_seconds` の変更は WAV を再利用して再測定します。
- 旧キャッシュは、プリセット全体の照合値が一致すれば自動移行します。説明・タグを更新済みの場合は、項目の `legacy_preset_path` に更新前のバックアップを指定できます。旧キャッシュの照合値とバックアップ全体が一致し、現在の音色データがバックアップと一致する場合に限り既存 WAV を引き継ぎます。
- キャッシュの JSON にはプリセットと WAV の照合値、出力条件、ピーク／RMS（dBFS）、初回発音と立ち上がり、ノートオフ後の余韻、左右の差成分と和成分の比、帯域別のエネルギー比を保存します。帯域は 20–180、180–800、800–3500、3500 Hz以上の順です。余韻が測定範囲の終端に達した場合は `releaseReachesEnd` が true になります。
- `action: "status"` に `job_id` と必要に応じて `offset` を指定すると、`imported`、`reused`、`rendered`、`failed` の件数と個別結果を取得できます。`cancel` は項目間で停止します。停止や失敗後は同じキャッシュを指定して開始すると完了済みの項目を再利用します。試聴ジョブ中は専用プロジェクトを切り替えず、同じキャッシュを使う別の Bitwig インスタンスを起動しないでください。

### 既存プリセットの説明をまとめて更新する

`preset_description_update` に最大256件の `items` を渡します。各項目の `preset_path` は既存 .bwpreset の絶対パス、`description` は新しい説明です。任意の `expected_description` で、編集中の説明が他の操作で変更されていないことを照合できます。

`action: "preview"` では対象ファイルに書き込まず、適用可否と現在の説明を返します。`action: "apply"` は説明だけを既存のメタデータ領域へ書き込みます。領域に収まらない場合や、Bitwig のネイティブ処理で他のメタデータまたは音色データに差分が出る場合は、その項目を失敗として返します。既に同じ説明の項目は `unchanged` です。

Bitwig 6.2 Beta 3 の CLAP プリセットで確認済みです。既にブラウザーにある重複の修復は別操作です。説明の更新だけであれば、対応する形式の `preset_audition` キャッシュから WAV と測定値を再利用できます。

### Spire のお気に入りを Bitwig に追加する

`spire_favorite_sync` に `action: "preview"`、Spire のライブラリ相対パスと完全一致する `spire_folder`（例 `Nhato_Spire_Essentials`）、対応する CLAP 版 `.bwpreset` がある Bitwig ライブラリ内の絶対 `bitwig_directory` を指定します。`library` は `user`（既定）または `factory` です。

プレビューでは `ready` と `already_favorite` を返します。欠落、曖昧な名前、Spire CLAP 以外のファイルが含まれると `blocked: true` になります。照合後に `action: "apply"` を実行すると、まだ Favorites にない音色だけを追加します。Spire とプリセット本体は読み取り専用です。

## ローカルのサンプル検索

`sample_index_register` に `{"folder":"/absolute/path/to/Samples"}` を渡すと、配下のサンプルを再帰的に登録します。登録したフォルダはすべて `~/.bitwig-mcp/sample-index.sqlite3` を共有します。同じパスが重複フォルダに登録されても検索結果は1件です。再登録ではファイルサイズと更新時刻を見て新規・変更分だけ解析し、消えた素材の登録を解除します。まず小さいフォルダから登録すると、初回の解析結果を確認しやすくなります。

Bitwig の「設定 → ロケーション → サウンドコンテンツロケーション」を使う場合は、`sample_index_locations` で現在の場所と読み込み可否を確認し、`sample_index_register` に `{}` を渡します。指定フォルダもまとめて処理する場合は `{"folder":"/absolute/path/to/Samples","include_bitwig_locations":true}` を使います。ロケーションの取得は Bitwig 6.2 Beta 3 の設定を読み取ります。設定を変更した後は再登録してください。検索は登録済みインデックスを参照します。

### Sounds の検索

`~/Documents/Sounds` が登録済みなら、初回の拡張検索で既存の索引に属性が追加されます。再登録は不要です。以下は `sample_index_search` で使える独立した例です。

```json
{"library":"sounds","instrument":"hihat","kind":"loop","bpm":145,"purpose":"サイケトランス 明るい","limit":5}
```

```json
{"library":"sounds","instrument":"kick","exclude_kinds":["loop"],"required_terms":["909"],"max_seconds":0.5}
```

```json
{"library":"sounds","bpm":150,"bpm_tolerance":3,"key":"Abm"}
```

新しい条件を指定すると、`purpose` は好みの順位付けに使い、省略もできます。必須条件は専用の引数と `required_terms` に分けてください。BPM・キーは名前から推定し、指定した値を確認できない素材は除きます。WaveTable は `kind: "wavetable"` で検索します。総数は `total_count`、各属性の判定元は `sources` に返します。[条件と設定の詳細](tools/SAMPLE_SEARCH.md)

### 音響タグと類似サンプル検索

`sample_index_analyze` に `{"limit":0}` を渡すと Sounds の解析状況が分かります。未処理分がある場合は `{}` で32件ずつ処理します。大量の初回解析は JDK 21 で次のコマンドも使えます。音声の追加・変更後は先に `sample_index_register` で登録を更新してください。

```sh
java -Xmx512m -cp build/extensions/BitwigMCP.bwextension tools/AnalyzeSamples.java
```

`sample_index_search` で低音とパンチのあるキックを探し、選んだ候補の `absolute_path` を次の `similar_to` に指定します。

```json
{"library":"sounds","instrument":"kick","audio_tags":["低音が強い","パンチのある"],"limit":5}
```

```json
{"library":"sounds","similar_to":"/absolute/path/to/reference.wav","instrument":"kick","exclude_kinds":["loop"],"limit":5}
```

類似検索では指定したファイル自身を除き、測定値が近い順に返します。`include_estimates:true` で名前から分からない BPM とキーを波形推定で補えます。倍テンポや調性の取り違えがあるため、既定では無効です。[測定項目、対応タグ、判定の制限](tools/SAMPLE_SEARCH.md#音響解析と類似検索)

### サンプルの連続試聴

`sample_audition_batch` に検索条件 `search` または試聴順の絶対パス `sample_paths` を渡します。FFmpeg が必要です。検索から直接5件を比較する例と、2件を A→B→A の順で比較する例です。

```sh
python3 tools/bitwig-mcp.py call sample_audition_batch '{"search":{"library":"sounds","instrument":"kick","exclude_kinds":["loop"],"audio_tags":["低音が強い","パンチのある"],"limit":5}}'
python3 tools/bitwig-mcp.py call sample_audition_batch '{"sample_paths":["/absolute/path/A.wav","/absolute/path/B.wav","/absolute/path/A.wav"],"gap_ms":250,"target_lufs":-22}'
```

試聴は返された `wav_path` を開きます。番号と元のファイルの対応は `segments` と `manifest_path` にあります。元の音声やプロジェクトは変更せず、自動再生もしません。[音量と区間の仕様](tools/SAMPLE_SEARCH.md#連続試聴)

### 選んだサンプルを読み込む

試聴一覧の各区間には原音の長さ `duration_seconds`、種別 `kind`、`bpm`、`key` を含めます。判定できない属性は null または unknown です。

[Companion](../X-TOUCH%20MINI%20Companion/SAMPLE_INSERT.md) は `sample_targets` に空のオブジェクトを渡して選択トラックの候補を取得します。トラック名の重複は解消してください。`sample_load` の確認付き操作には候補の `chain_id`、パッド内の置換では `pad_id`、置換時は `expected_path`、原音の `source_path` と `source_stamp` を渡します。識別子は実行中のプロジェクト専用です。空パッドへの要求後は候補を再取得してください。

`sample_load` に、検索結果の `absolute_path` または連続試聴の `manifest_path` と1始まりの `position` を渡します。比較用 WAV の音量調整や切り出しは適用されません。

下の例では、試聴の3番を Drum Machine の MIDI ノート36の空パッドに読み込めるか確認します。実際のプロジェクト名・トラック名・インデックス・試聴一覧のパスに置き換えて使います。

```json
{"project_name":"Sample Test","track_name":"Kit","track_index":0,"device_index":0,"target":"drum_pad","note":36,"manifest_path":"/absolute/path/to/manifest.json","position":3,"dry_run":true}
```

`dry_run` を false にすると読み込みを実行します。メインチェーンの空の Sampler への読み込み例です。

```json
{"project_name":"Sample Test","track_name":"Bass","track_index":1,"device_index":0,"target":"sampler","absolute_path":"/absolute/path/to/bass.wav","dry_run":false}
```

既存素材の置換は `replace: true` が必要です。パッド内にある Sampler の場合は `target: "pad_sampler"` を指定します。空パッドと既存 Sampler ではトラック番号の取得元が異なります。[対象の選び方と反映確認](tools/SAMPLE_SEARCH.md#選択した素材を読み込む)

### 従来のキーワード検索

`sample_index_search` の例

```json
{"purpose":"短い 909 キック","required_terms":["909"],"folder":"/absolute/path/to/Samples","limit":8}
```

`folder` を省略すると登録済みの全フォルダを検索します。検索結果には `rank`、`reasons`、`absolute_path` が含まれます。検索はファイル名・フォルダ名・タグのキーワード照合で、`短い`、`キック` など一部の日本語を検索語へ変換します。ファイル名・親フォルダ名から楽器種別のタグを推定し、PCM／float WAV には長さ、チャンネル数、音量、簡易的な明るさのタグを追加します。AIFF、FLAC、OGG、MP3 もファイル名とフォルダ名で検索できます。タグは索引に保存されます。

型番を必須にするには `required_terms` に文字列の配列を渡します。複数指定するとすべての語句が必要です。ファイル名またはフォルダ名の単語・連続する語句に照合するため、`909` は `HW-909` に一致し、`909349` には一致しません。型番が一致した場所は `reasons` の `required_filename` または `required_folder` で確認できます。`purpose` の「短い」などは順位付けに使います。

Bitwig の平均ピッチも使う場合は、その素材を読み込んだ Single／Sliced Sampler を登録時に指定します。

```json
{"folder":"/absolute/path/to/Samples","bitwig_sampler":{"track_index":0,"device_index":0}}
```

トップレベルの Sampler と素材を絶対パスで照合します。検出値は `bitwig_pitch_hz`、`bitwig_midi_note`、`bitwig_tags` に保存され、例えば MIDI ノート69は `midi69` で検索できます。Bitwig 由来の平均ピッチ登録は指定した Sampler の素材が対象です。結果の `absolute_path` は既存の `device_manage/load_resource` に渡せます。


### Companion のピアノロール

[編集画面](../X-TOUCH%20MINI%20Companion/README.md#選択した-midi-クリップの編集)では、`arrangement_selected_note_clips` に `editor: true` を渡します。単独選択した編集可能なクリップには `edit_revision` が返ります。複数の MIDI クリップを選択すると `edit_options` に編集可能な対象ごとの `edit_track`、`edit_clip`、`edit_revision` が返ります。`arrangement_edit_midi_notes` にその値を `expected_revision` として渡すと、選択・配置・ノート内容・トラックとクリップの番号を検査してから編集します。表示順ではなく、直近の取得結果の `note_index` を使い、編集後に再取得してください。

`edit_expression` が有効な対象では、`arrangement_event_expression` に `expected_revision` を指定し、`note_index` を `event_index` として渡します。読み取った `curve_revision` を `expected_curve` に指定して `points` を送ると、対象とカーブが一致する場合にだけ置換します。

`arrangement_preview_note` は `expected_revision` と `midi_note` を受け取り、対象トラックと選択トラックの照合後に短く試聴します。空の引数で停止し、停止要求がない場合も450ミリ秒後にノートオフを送ります。

一括編集は選択応答の `edit_batch: true` を確認し、`arrangement_edit_midi_notes` に `action: "batch"`、`track_index`、`clip_index`、`expected_revision`、`edits`（1〜20,000件）を渡します。各要素は `action` が `add`、`update`、`delete`、`copy` のいずれかです。追加以外には変更前の `note_index`、削除以外には `note` を指定します。複製では元イベントの属性を引き継いで指定値を適用します。変更後の配置をまとめて検査し、1回のプロジェクト操作で反映します。

ループクリップの編集では、選択応答の `edit_loop_start` と `edit_loop_length` が丸め前の編集範囲です。`content_beat` はループ開始を含めたコンテンツ上の拍です。再生開始とループ開始がずれたクリップや、範囲外・境界をまたぐノートを含む場合は編集用の版を発行しません。編集は全反復に反映されます。

## DENS8・PHAZ6 の推薦と音色編集

CLAP と VST3 の両方で同じ専用ツールを使えます。CLAP 版の挿入は、対象プロジェクト名と空の音源トラック番号を確認してから次のように指定します。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call device_insert '{"project_name":"Test","track_index":0,"name":"PHAZ6","format":"clap"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call device_insert '{"project_name":"Test","track_index":1,"name":"DENS8","format":"clap"}'
```

`phaz6_inspect` と `dens8_inspect` の `plugin_id` はそれぞれ `clap:audio.phaz6.synth` と `clap:audio.phaz6.dens8` です。`plugin_status` では末尾にバージョンが付きます。形式ごとにパラメーターのパスや公開数が異なるため、挿入後に取得し直してください。

リポジトリ直下で次を実行すると、DENS8 の621音色と PHAZ6 の1,056音色から候補を返します。拡張のビルドには Python 3 と同じリポジトリの両シンセのソース、付属プリセットが必要です。

```sh
./audition preset "90s Trance" Lead --search-only --options '{"plugins":["DENS8","PHAZ6"],"description":"wide detuned supersaw","diverse":true}'
```

`preset_recommend` で上記の片方または両方を明示すると、カテゴリ、名前、音色設定を使って順位を付けます。応答の `measured` は false です。測定済みライブラリとの混在、BPM、音響タグ、評価補正、Companion 一括試聴には対応していません。各候補の `preset_id` を次の手順で使います。

1. DENS8 は `dens8_inspect` に `{"project_name":"Test","track_index":0,"device_index":0,"all_parameters":true,"include_macros":true}` を渡します。104項目に加えて対応版の EDGE と4マクロを取得できます。従来の省略時の対象範囲は変わりません。
2. 取得した `target_id` と `revision` に `preset_id` を添えて `dens8_preset_plan` に渡します。例は `dens8:Leads/Super-Saw` または8声の `template:supersaw` です。EDGE とマクロは維持します。個別編集には `dens8_plan` の `changes` に正規化した key、from、to を指定します。段階値は `step_intervals` に従って丸めます。
3. 音量を含む差分を確認し、停止中に `plan_id` で `dens8_apply` を実行します。verified を確認し、復元には `change_id` を `dens8_revert` に渡します。差分がない場合は unchanged が返ります。
4. PHAZ6 は `phaz6_inspect` の `target_id` と `revision` に `preset_id` を添えて `phaz6_preset_select` に渡します。現在の編集音色が置き換わります。

## 単独トラックの書き出しと解析

`track_render` には次の引数を渡します。拍とアレンジャートラック番号は0始まりです。出力先には既存フォルダー内の新規 WAV を指定します。

```json
{"project_name":"Test","track_index":0,"track_name":"Lead","start_beat":0,"end_beat":16,"output_path":"/tmp/lead-check.wav"}
```

`track_analyze` には上記から output_path を除いた引数、または `{"wav_path":"/tmp/lead-check.wav"}` を指定します。直接解析の一時 WAV は解析後に削除します。モノ／ステレオの PCM・浮動小数点 WAV が対象です。全区間のサンプルピーク、RMS、統合 LUFS、左右相関、サイド成分のエネルギー比、20・180・800・3500 Hz から各帯域上限までのエネルギー比を返します。無音や400 ms未満などで測れない値は null です。

## Drum Machine の自動構築

`drum_kit_build` は既定で登録済みサンプルを検索し、配置候補だけを返します。

```json
{"style":"909","genre":"Trance","bpm":140,"key":"Em","roles":["kick","snare","clap","closed_hat","open_hat","crash","ride"]}
```

- style は必須検索語、genre・bpm・key は候補の優先条件です。roles を省略すると上の順で MIDI 36、38、39、42、46、49、51 に割り当てます。folder で登録フォルダーを絞れます。確定済みのファイルは `sample_paths` に役割名をキーとして WAV の絶対パスを渡します。
- 配置時は `dry_run:false` と project_name、track_index を加え、必要なら track_name、device_index を指定します。空トラックには Drum Machine を挿入します。既存デバイスでは指定パッドがすべて空であることを確認します。停止中に実行してください。
- Ogg を格納した WAV は FFmpeg で `~/.bitwig-mcp/kit-samples` に変換します。プロジェクトが参照しているコピーは保持してください。配置後は Sampler のパスと音量を照合します。途中で失敗すると挿入済みのデバイスやパッドは残るため、エラーの requested pads と実際の配置を確認してください。

## サイドチェインとミックス支援

停止中にオーディオエンジンを有効にし、アレンジャーのトラック番号とデバイス番号を0始まりで指定します。グループ自体は対象外です。以下はリポジトリ直下からの例です。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call mix_analyze '{"project_name":"Test","tracks":[1,2],"start_beat":0,"end_beat":16}'
python3 bitwig-mcp/tools/bitwig-mcp.py call mix_balance '{"project_name":"Test","tracks":[1,2],"start_beat":0,"end_beat":16,"target_lufs":-20}'
python3 bitwig-mcp/tools/bitwig-mcp.py call sidechain_configure '{"project_name":"Test","track_index":1,"device_index":0,"source_track_index":2,"pre_fader":true}'
```

- 0.23.1 では解析時にメインチェーンのデバイスパラメーターにオートメーション点がある場合、点の位置・値・形状・曲率を比較します。評価値だけの変化を許容し、設定が違う場合はトラックと項目を報告します。通常の連続値は絶対差 0.00001 未満を許容します。
- `mix_analyze` に `"allow_partial":true` を追加すると、個別のレンダー・測定・照合に失敗した場合も検証済みの結果、`status`、`failures`、`retry_tracks` を返します。再試行は同じ区間で `tracks` に `retry_tracks` を指定します。マスキング比較はその回の成功分のみです。初期取得失敗やプロジェクト切替時などは中断します。省略時やバランス提案では失敗時に処理を中止します。
- `mix_analyze` は同一区間を各トラック別にレンダーし、4帯域のエネルギー比の小さい方を帯域ごとに合計します。合計が0.55以上、かつ1帯域以上で0.25以上のペアを `possible_masking` に返します。時間的な重なりや聴感は判定しません。無音と同時発音の少ない素材では解釈に注意してください。
- `mix_balance` は同じ解析と音量提案を返します。既定は各トラック −20 LUFS、通常の増減幅は −12〜+6 dB、個別ピークの目安は −1 dBFS で、フェーダーを −100〜+6 dB に制限します。測定不能なトラックは変更しません。合計のマスター出力は別途確認してください。提案だけでは変更されません。下記の `batch_apply` で適用できます。
- `spectrum_analyze` と `stereo_analyze` は `{"wav_path":"/tmp/lead.wav"}` で同じ音響指標を返します。`estimated_fundamental_hz` は2048点FFTからの単音向け推定で、明瞭なピークがない場合は null です。複数音や倍音の強い音では誤差が出ます。
- `sidechain_configure` は挿入済みの内蔵デバイスの外部入力を設定します。例ではトラック2のキックをトラック1の先頭の Dynamics または Compressor+ に送ります。既定の dry_run では `verified` は現在の接続が指定と一致するかを表します。経路を変更する場合は `"dry_run":false` を追加します。ポストフェーダーは `"pre_fader":false`、解除は source_track_index を省き `"disconnect":true` とします。元の入力経路は自動保存されません。スレッショルドや比率は別途設定します。Dynamics の初期比率は1対1です。

## バッチ操作、A/B、状態復元

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call track_snapshot '{"project_name":"Test","tracks":[1,2]}'
python3 bitwig-mcp/tools/bitwig-mcp.py call batch_plan '{"project_name":"Test","changes":[{"track_index":1,"values":{"volume_db":-5,"pan":0.2,"device/0/CONTENTS/HIGH_THRESHOLD":-22,"device/0/CONTENTS/HIGH_RATIO":0.75}},{"track_index":2,"values":{"mute":0}}]}'
python3 bitwig-mcp/tools/bitwig-mcp.py call batch_ab '{"plan_id":"発行されたID","start_beat":0,"end_beat":16,"output_directory":"/tmp"}'
```

1. `track_snapshot` でトラック名、音量、パン、ミュート、ソロ、録音アーム、メインチェーンの公開値、有効状態、再生位置を取得します。保存した構成で `track_restore` に `snapshot_id` を渡すと復元用の差分案が返ります。差分がなければ unchanged です。
2. `batch_plan` では取得したキーを使います。pan は −1〜1、mute・solo・arm と device/N/enabled は0か1です。外部プラグインは正規化値、内蔵デバイスは内部値です。上の例は Dynamics の上側の圧縮開始レベル（HIGH_THRESHOLD）を −22 dB、比率を1対4に設定します。入力のないオーディオトラックなど、Bitwig が録音アームを受け付けない場合があります。
3. 差分確認後、5分以内に `batch_apply` に `plan_id` を渡すか、同じ計画を `batch_ab` で試します。A/B は既存ディレクトリにマスターの A.wav・B.wav を書き出し、変更を自動復元します。新規ファイルのみ作成します。聴き比べ用の音量補正は行いません。計画を再利用するには再作成してください。
4. `batch_apply` の verified 後は `batch_revert` に `change_id` を渡すと今回変更した値だけが戻ります。途中で失敗した場合は逆順で復元を試みます。rolled_back は適用失敗後の復元完了、rollback_incomplete は未復元ありです。別の操作で値が変わった場合は上書きせず、unrestored と現在値を確認します。A/B では render_error も確認してください。

各IDは拡張のセッション中のみ有効で、種類ごとに最新64件を保持します。バッチは上記のコントロール専用です。デバイス構成の変更、接続先、オートメーション曲線、クリップの編集はバッチ対象外です。実行中は手動編集を避けてください。

### デバイスチェーンの保存と複製

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call device_chain_save '{"project_name":"Test","track_index":1,"directory":"/tmp/lead-chain"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call device_chain_restore '{"project_name":"Test","track_index":4,"directory":"/tmp/lead-chain"}'
```

保存は新規ディレクトリに1〜64台分の .bwpreset と順序・表示名・有効状態を記録する chain.json を作成します。復元には自分で保存した信頼できるディレクトリを使い、空トラックを指定してください。既存チェーンは置き換えません。復元失敗時は対象が変わっていない場合のみ今回追加したデバイスを取り除きます。外部プラグインと必要な音源ライブラリは別途必要です。トラック間の経路やオートメーションは複製後に確認してください。

## MIDIの直接配置、オートメーション、Prism XT、役割別ミックス

リポジトリ直下で実行する例。Demo を実際のプロジェクト名に置き換える。トラックとデバイスは0始まり。MIDI配置とオートメーションの5操作は既定でプレビューを返す。書き込む場合は再生・録音・オートメーション書き込みを止め、同じ引数に `"dry_run":false` を追加する。

### 11　MIDI

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call arrangement_create_midi_clip '{"project_name":"Demo","track_index":0,"name":"Pulse","start_beat":16,"length_beats":4,"notes":[{"key":64,"start_beat":0.5,"duration_beats":0.25,"velocity":96}]}'
```

- クリップ開始は曲頭から、ノート開始はクリップ先頭からの拍数。`midi_validate` には `length_beats` と `notes` を渡す。音域、長さ、範囲外、同じチャンネルの同音重複を検査する。`midi_humanize` は同じ入力に任意で `seed`、`velocity_range`、`timing_beats` を加え、調整済みの notes を返す。
- `arrangement_batch_create` は共通の project_name と dry_run を外側に置き、残りの項目を clips 配列にまとめる。最大256クリップ、各16,384音、合計65,536音。Instrument / Hybrid の空き区間に配置する。全クリップを事前検査し、まとめて編集する。

### 12　オートメーション

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call automation_generate_curve '{"project_name":"Demo","track_index":0,"parameter":"pan","start_beat":0,"end_beat":8,"from":0.2,"to":0.8,"curve":"s_curve","steps":16}'
```

- volume / pan / mute または device_index とパラメーターのパスを指定。値は0〜1。最大2,048点。`automation_batch_set` は points に beat、value、任意の shape（linear / hold）と curvature を指定する。離散値は hold を使う。
- カーブは linear / exponential / logarithmic / s_curve。`automation_generate_lfo` は period_beats で周期を指定し、sine / triangle / square / saw を選べる。steps は1周期の分割数。
- `automation_copy` は start_beat から end_beat までの両端を含む点を同じレーンの destination_beat に複製。`automation_scale` は始点を基準に元の点を変換する。時間倍率は time_scale、値は元の値 × gain + offset。既存点と同じ拍への上書きは replace=true で許可する。区間内の他の点は保持する。

### 13　Prism XT（CLAP）

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call prism_inspect '{"project_name":"Demo","track_index":0,"device_index":0}'
```

取得した target_id と revision を次の操作に渡す。編集後は再取得する。

- `prism_preset_select` の preset は Init / Kawaii Future Bass / Melodic Dubstep / Trance / Progressive House。既定は差分確認、dry_run=false で直接適用。
- `prism_plan` には changes 配列で key（PX から始まる正確な名前）、from と to（正規化値）を指定。`prism_generate_variations` は seed と count（1〜16）を受け取り変更案を返す。`prism_apply` は plan_id で適用し、`prism_revert` は change_id で復元する。
- `prism_audition` は note、velocity、duration_ms で単音を鳴らす。`prism_analyze` は設定からレイヤーや声数を集計する。start_beat と end_beat を両方渡すと、後段の処理を含むトラックの実測値も track_audio に返す。
- 旧VST3用Pythonサービスは独立。CLAP定義を更新した際は bitwig-mcp 内で `clang++ -std=c++17 tools/prism_catalog.cpp -o /tmp/prism-catalog && /tmp/prism-catalog > src/main/resources/prism/controls.tsv` を実行し、再ビルドする。

### 14　役割別ミックス

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call mix_auto_balance '{"project_name":"Demo","genre":"trance","start_beat":0,"end_beat":16,"tracks":[{"track_index":0,"role":"lead"},{"track_index":1,"role":"bass","target_lufs":-22}]}'
```

trance（既定）/ house / techno / pop の目安と、指定区間の実測からフェーダー変更を提案する。役割は kick / bass / lead / snare / clap / drums / hats / arp / pad / fx / vocal。最大32トラック。target_lufs（−60〜−6）で個別に調整できる。増幅は最大6 dBで、ピークの余裕も考慮する。gain_limited は目標に届かない場合、predicted_lufs は変更後の予測値。提案を確認し、plan_id で batch_apply、change_id で batch_revert を実行する。

## 仕上げとプロジェクト管理（15〜24）

リポジトリ直下から `python3 bitwig-mcp/tools/bitwig-mcp.py call ツール名 'JSON'` で呼ぶ。利用中のプロジェクト名を project_name に指定する。トラックとデバイスは0始まり。Bitwig上の作業は再生、録音、オートメーション書き込みを停止して行う。出力は既存ディレクトリの下の新しい絶対パスを指定する。途中で停止すると一部のファイルや編集が残る場合があるため、再試行前に確認する。

### 15　マスターのデバイス

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call master_chain_create '{"project_name":"Demo","devices":["EQ+","Tool","Peak Limiter"]}'
python3 bitwig-mcp/tools/bitwig-mcp.py call master_chain_list '{"project_name":"Demo"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call master_device_parameters '{"project_name":"Demo","device_index":0}'
```

master_chain_create は dry_run=false で指定した内蔵デバイスを実際のマスター末尾に順に追加する。既存の同名デバイスも残る。各挿入後に順序を照合する。master_device_parameters は読み出したパスをキー、数値を値とする values と dry_run=false で設定する。display=true は表示単位を使う。オートメーションのあるパラメーターへの設定は拒否する。

### 16　ラウドネスと形式変換

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call master_analyze '{"project_name":"Demo","start_beat":0,"end_beat":64}'
python3 bitwig-mcp/tools/bitwig-mcp.py call master_loudness_target '{"project_name":"Demo","wav_path":"/tmp/source.wav","output_path":"/tmp/result.wav","target_lufs":-14,"true_peak":-1,"highpass_hz":26,"width":1.05}'
python3 bitwig-mcp/tools/bitwig-mcp.py call master_export '{"project_name":"Demo","output_dir":"/tmp/FinalMix","formats":["wav","mp3","flac"],"background":true}'
```

- FFmpeg を /opt/homebrew/bin、/usr/local/bin、/usr/bin から検出する。音源はローカルの PCM WAV または現在のマスター出力。区間を省略するとアレンジャーのクリップの先頭〜末尾を使う。残響を含める場合は end_beat に余裕を持たせる。
- master_analyze は Integrated LUFS、True Peak、LRA、帯域比、位相相関を返す。無音などで測れない値は null。master_loudness_target は FFmpeg loudnorm を2回使い、既定で −14 LUFS、−1 dBTP、LRA 11 を目安に24ビットWAVを作る。任意でハイパスとステレオ幅を指定できる。再測定の within_tolerance でラウドネス誤差±0.5 LUとピーク上限超過0.05 dB以内を確認する。トラック上のFX設定は変えない。
- master_ab は wav_path、after_path、output_dir で、大きい側を減衰させた A.wav と B.wav を出力する。master_export は target_lufs 指定時のみ正規化する。MP3は320 kbps。圧縮後のピークは変化し得る。

### 17・24　レンダー、キャッシュ、ジョブ

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call render_batch '{"project_name":"Demo","tracks":[0,1,2],"cache_key":"take1","refresh_tracks":[1],"output_dir":"/tmp/Stems01","background":true}'
python3 bitwig-mcp/tools/bitwig-mcp.py call job_status '{"job_id":"取得したID"}'
```

- 最大128トラックをホストで順に書き出す。指定区間とトラック単位の測定値を返す。output_dir を省略すると恒久的なWAVは作らない。各レンダー後に再生位置を戻し、バンク内の選択トラックの復帰を試みる。複数選択やエディターの選択は対象外。
- cache_key を指定した場合だけ最大64件を一時保存。テンポ、MIDI、オーディオ配置、取得可能なデバイス値などを照合する。オートメーション、ルーティング、外部音源の内部状態、参照ファイルの内容などが変わった場合はキーを変更するか refresh_tracks に影響する全トラックを指定する。render_cache_clear はプロジェクト名で一時キャッシュを破棄する。
- background=true 対応ツールは job_id を返す。job_status の completed / total は処理単位の進捗を表す。job_cancel に同じIDを渡すと、区切りでキャンセルする。実行中の単一レンダーや変換の完了を待つことがある。終了結果は result に入る。履歴はセッション内のみ。

### 18　サイドチェイン

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call sidechain_auto_setup '{"project_name":"Demo","source_track_index":0,"targets":[{"track_index":1},{"track_index":2,"device_index":0}]}'
```

dry_run=false で接続。既定はプリフェーダー。device_index なしの宛先には Dynamics を追加して上側の閾値を −22 dB、圧縮比を4対1に設定する。既存デバイスを指定した場合は圧縮設定を維持する。他の入力が接続済みの場合は拒否する。

### 19・20　素材の確認とプラグインの検出

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call project_validate '{"project_name":"Demo","plugins":["Prism XT","DENS8"]}'
python3 bitwig-mcp/tools/bitwig-mcp.py call project_collect_samples '{"project_name":"Demo","project_path":"/tmp/Demo/Demo.bwproject"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call plugin_inspect '{"project_name":"Demo","query":"Prism XT"}'
```

- アレンジャーの音声、メインチェーンと Drum Machine パッドの単体 Sampler、追加指定の samples 配列を確認する。プラグインは明示した名前とデバイスの表示名から判定する。マルチサンプル、外部音源内の依存関係などは別途確認する。
- project_collect_samples は dry_run=false で保存ファイルの隣に新しい Samples-… フォルダーを作り、同名ファイルを区別してコピーし manifest.json に対応を残す。参照先は書き換えない。移動前にBitwigで再リンクを確認する。
- plugin_inspect はインストール先、Bitwigの索引、既知のIDとCLAPのバンドル情報を照合する。バンドルIDとCLAP IDは区別する。plugin_rescan はローカルの一覧を再構築する。request_host=true の場合はBitwigが再スキャンアクションを公開していれば呼び出す。host_rescan_unavailable の場合は本体の再スキャンが別途必要になる。

### 21　試聴音による音色推薦

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call preset_recommend_audio '{"project_name":"Demo","role":"lead","candidates":[{"preset_id":"a","plugin":"PHAZ6","wav_path":"/tmp/a.wav","gate_seconds":1},{"preset_id":"b","plugin":"Prism XT","wav_path":"/tmp/b.wav","rating":4}]}'
```

preset_audition_batch などで同じノートを録音したステレオ整数PCM WAV（120秒以内）を渡す。gate_seconds は音を離した時刻で、省略時は全長の60%と仮定する。アタック、リリース、帯域比、倍音、左右の広がりから bass / lead / pad / pluck / chord の適性を推定する。reference_path を追加すると曲のWAVとの帯域類似度、rating は指定した0〜5の評価を加味する。試聴だけで評価を記録することはない。

### 22　曲構成の編集

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call arrangement_duplicate_section '{"project_name":"Demo","tracks":[0,1],"start_beat":0,"end_beat":16,"destination_beat":32,"semitones":12,"transpose_tracks":[1]}'
python3 bitwig-mcp/tools/bitwig-mcp.py call arrangement_transpose '{"project_name":"Demo","tracks":[1],"start_beat":0,"end_beat":16,"semitones":-12}'
```

arrangement_structure はクリップとキューマーカーを一覧にし、action に add / update / delete、beat と name、必要に応じて new_beat と new_name を渡すとマーカーを編集できる。編集の適用は dry_run=false。複製は区間に完全に収まる単純なMIDIクリップのノートを再構築する。オーディオやループ、オフセット、ミュートを含む素材は拒否する。表情、確率、オートメーションは複製しない。移調は開始拍以上、終了拍未満に始まる音が対象。ループ、共有クリップは事前に展開する。arrangement_fit_view で全体表示を要求できる。

### 23　完成チェックと保存

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call project_quality_check '{"project_name":"Demo","tracks":[0,1],"background":true}'
python3 bitwig-mcp/tools/bitwig-mcp.py call project_save_version '{"project_name":"Demo","output_path":"/tmp/Demo-v2.bwproject"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call project_export_bundle '{"project_name":"Demo","project_path":"/tmp/Demo/Demo.bwproject","output_dir":"/tmp/Demo-export","background":true}'
```

project_quality_check は無音、クリッピングの疑い、逆相、サイド成分過多を検査する。project_save_version は dry_run=false で別名保存を要求し、新しい版に切り替わる。project_export_bundle は最後に保存したプロジェクトファイルと、現在のMIDI（存在する場合）、マスター音声、検出した素材と対応表をまとめる。直前に保存し、同名の別プロジェクトを混同しないよう project_path を照合する。プラグイン本体は含まない。

### FM-4 と Phase-4 の変調を試す

[解説動画](https://www.youtube.com/watch?v=adDDTu4lOw0) の手法を使った設定例は [phase4_studies.py](tools/phase4_studies.py) にあります。数値は試聴用です。対象プロジェクトでエンジンを有効にし、再生・録音・オートメーション書き込みを停止してください。空のインストゥルメントトラックを選択し、プロジェクト名と0始まりのトラック番号を指定します。

```sh
python3 bitwig-mcp/tools/phase4_studies.py "My Project" 0 fm
```

| 最後の引数 | 作成する構成 |
| --- | --- |
| `fm` | FM-4 の OP3→2→1 と自己変調、短い ADSR と持続する ADSR、比率の下降、Note Transpose、Euclid、Filter、Delay+ |
| `phase` | Phase-4 の比率 3/2、波形、Formant、相互変調、フィルター FM、XY の両軸 |
| `grid` | Poly Grid の Wavetable を Phase-1 の位相と XP のカットオフに接続 |
| `layer` | Instrument Layer の Poly Grid 出力を Phase-4 の Audio Rate に接続。2つの Macro が波形位置と変調の強さを調整。Tool で直接音を消し、Reverb を追加 |

標準の初期パッチと英語のモジュール名を想定します。複数の編集を順に実行し、ノートの追加・再生・保存は行いません。途中で止まったときは、追加済みの機器を確認してください。

- `phase4_insert` は選択中の空トラックに挿入します。`fm4_patch`、`phase4_patch`、`grid_patch` は `action=list` と `track_index`、`device_index` で現在のパスを返します。書き込みには `project_name` が必要です。追加後は一覧を再取得し、`modules[].controls` のパスを使ってください。
- `set` は `values` にパスと値を指定します。比率の分子・分母と Formant は整数です。`route` の `amount` は通常 ±1、Phase-4 の PHASE_1〜4 は ±360 度、FM-4 の OP 比率は基準値の可動幅までです。0 で割り当てを解除します。
- `grid_patch` の `add` は `source` に種類、`target` に空き位置（例 `6,4`）を指定します。`connect` は `ports.outputs` から `ports.inputs` に接続し、その入力の既存配線を置き換えます。`wavetable` はモジュールのパスとローカルファイルの絶対パスを受け取ります。
- Instrument Layer では `grid_patch` の `layer` で末尾の番号を文字列で渡し、`device_nested_insert` の `component` に `LAYER/0` などを指定します。各レイヤー先頭の Poly Grid と Phase-4 をそれぞれ一意に識別できる構成が対象です。`phase4_patch` の `modulator` で `source=audio_rate`、`target=append` を指定し、`audio_rate` で `source=Poly Grid`、`target` に返されたモジュールパスを指定します。

### Phase-4 のベースを作る

[Alckemy の解説](https://www.youtube.com/watch?v=EddGS9iEPvU) を参考にした音作りの出発点です。既存の Phase-4 に対し、次の例のプロジェクト名と番号を合わせて実行します。新規の場合は選択した空のインストゥルメントトラックに `phase4_insert` で挿入します。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call phase4_bass '{"project_name":"Bass Lab","track_index":0,"device_index":0,"action":"preview","style":"reese","detune_cents":8,"offset_hz":0.65}'
```

`preview` で現在値と適用予定値（`requested`、`requested_native`）を照合し、同じ引数で `action` を `apply` に変えると書き込みます。適用時は再生、録音、オートメーション書き込みを停止してください。音源本体の基準値をまとめて変更し、既存の変調経路と FX は残します。

- `reese` は第1オシレーターを中央に残し、第2・第3を上下にずらします。`detune_cents`（片側0〜50セント）を0にすると固定Hz差だけ、`offset_hz`（片側0〜10 Hz）を0にすると音程に比例する差だけを試せます。
- `donk` は整数比の位相変調と短いフィルターエンベロープで立ち上がりを強調します。初期設定では両方のずれを0にします。
- `shape` と `modulation` は XY の各軸の内部値（0〜1）です。適用後に軸だけを調整する場合は `phase4_patch` の `set` で `CONTENTS/GLOBAL_SHAPE` と `CONTENTS/GLOBAL_MODULATION` を指定します。

動きを加えた例を新規作成するには、空のインストゥルメントトラックを選び、次を実行します。

```sh
python3 bitwig-mcp/tools/phase4_studies.py "Bass Lab" 0 reese
```

最後の引数は `reese` または `donk`。2分音符同期、Smooth 82% の Random を追加し、Reese では第2オシレーターの Shape、Donk では PM21 を動かします。Donk では FEG を PM32 にも割り当てます。既存の音色に手動で追加するときは `phase4_patch` に `action=modulator`、`source=random`、`target=append` を指定し、再取得した controls と sources を使います。

### Polysynth の音色作成

[XNBの実演](https://www.youtube.com/watch?v=H8TJFnFpTdE) を参考に、[polysynth_trio.py](tools/polysynth_trio.py) で矩形波ベース、プラック、パッドを作れます。値は独自に調整し、FX はすべて内蔵デバイスを使います。対象の空の楽器トラックを選択し、エンジンを有効にして再生、録音、オートメーション書き込みを止めます。例は先頭トラックにベースを作成し、次に読み取りだけで検証します。

```sh
python3 bitwig-mcp/tools/polysynth_trio.py "Polysynth Trio" 0 bass --fx
python3 bitwig-mcp/tools/polysynth_trio.py "Polysynth Trio" 0 bass --fx --verify-only
```

音色は `bass`、`pluck`、`pad`。Dry 版は作成、検証ともに `--fx` を外します。途中で失敗したらデバイスとチェーンを確認してください。自動保存や自動削除はありません。保存には `device_preset_save` を使えます。

`polysynth_patch` の `list` は `track_index` と `device_index` を受け取り、パラメーター、モジュレーター、変調経路、内部FXを返します。変更は `project_name` も指定し、`set`（values は最大64項目）、`route`（source、target、amount、0で解除）、`stack`・`polyphony`（voices）、`mode`（source、polyphonic）を使います。モジュレーターの追加は `device_modulators` が担当します。

### Phase-4 の声ごとにフィルターと音程を設定する

[Garron の解説の32分以降](https://www.youtube.com/watch?v=F3gEqCgSThk&t=1920s) を参考にした例です。選択した空のインストゥルメントトラックで、プロジェクト名とトラック番号を合わせて実行します。

```sh
python3 bitwig-mcp/tools/phase4_studies.py "Stack Lab" 0 peaks
```

- `peaks` は5つのバンドパスのカットオフを −18、−9、0、+8、+15 半音ずらします。追加した Macro を動かすと各ピークの位置が異なる方向・幅で変わります。
- `harmonics` は第2オシレーターの周波数比を声ごとに1〜5倍にして、位相変調とフィルター FM に使います。

既存の Phase-4 には次の順で設定します。声数はデバイス全体に作用し、音量も変わるため先に出力を下げてください。

1. `phase4_patch` の `action=modulator`、`source=stack_spread`、`target=append` で Stack Spread を追加します。すでにある場合は `list` でパスを確認します。
2. 返された `module` のパスをそのまま使い、次の例で変更内容を確認します。
3. `preview` を `apply` に変更すると Manual モード、各声のマップ、変調深度、声数を順に設定します。各段階で読み戻しを行います。途中で失敗した場合は `phase4_patch` の `list` で状態を確認してください。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call phase4_stack '{"project_name":"Stack Lab","track_index":0,"device_index":0,"action":"preview","module":"MOD/2/Stack Spread","target":"CONTENTS/FILTER_FREQ","offsets":[-12,-5,0,7,12]}'
```

`offsets` は基準値からの差を2〜16個、声の順に指定します。すべて0にするとマップを0にし、変調経路を解除します。声数は配列の長さになります。別の対象にも割り当てる場合は専用の Stack Spread を追加します。既存のマクロ等による変調は残ります。

| CONTENTS/ 以下のパス（n は1〜4） | 差の単位・上限 |
| --- | --- |
| FILTER_FREQ | ±96 半音 |
| PITCH_MOD_n | ±48 半音 |
| NUMERATOR_n | 周波数比の分子、±99 の整数 |
| PHASE_n | ±360 度 |
| SHAPE_AMOUNT_n、PAN | 内部値で ±1 |

基準値と差の合計もパラメーターの範囲内に収めます。モジュールの追加と個別の経路編集には `phase4_patch` を使えます。
