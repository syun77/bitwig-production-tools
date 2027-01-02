# Bitwig MCP 0.26.0 制作ツール

## 起動方法

Bitwigの拡張は localhost の61169番で動作する。Python 3.9以降のCLIが既存ツールと51個の複合操作をまとめて公開する。新しい処理はリポジトリの `tools/studio/` にある。追加のPythonパッケージは不要。WAV処理にはFFmpegを使用する。

リポジトリ直下から次を実行する。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py doctor
python3 bitwig-mcp/tools/bitwig-mcp.py list --schema
```

MCPクライアントで51件を使う場合は以下のstdioサーバーを登録する。実際の絶対パスを指定し、Bitwigでコントローラー拡張を有効にしてから接続する。拡張への直接HTTP接続ではJava側のツールだけが見える。stdioは既存ツールも転送する。

```json
{
  "mcpServers": {
    "bitwig-studio": {
      "command": "python3",
      "args": ["/absolute/path/to/bitwig-production-tools/bitwig-mcp/tools/bitwig-mcp.py", "stdio"]
    }
  }
}
```

0.25.0が稼働中でも、既存APIで動く複合操作は利用できる。新しいPolymerのレーン、PAD内部のエフェクト、ドラムの公開センド、マスターの有効スイッチには0.26.0が必要。未保存の曲を保存してからBitwig本体を再起動し、doctorで稼働版と配置一致を確認する。Companionの新しい画面もアプリを再起動してから使う。

## 共通の操作

- 下の例ではプロジェクト名を Lab とした。トラック、デバイス、拍は0起点、小節は1起点。4/4での1小節は4拍。
- `dry_run` のある操作は既定でプレビュー。対象、既存の設定と出力先を確認してから `false` を指定する。分析や読み取りだけの処理でも一時レンダーやスナップショットの取得を伴うことがある。
- 編集前に再生、録音、オートメーション書き込みを停止する。複数呼び出し中にプロジェクトを切り替えない。元曲を保持する場合は最初に `project_clone` を使う。
- バンク復元、モジュール交換、デバイス挿入、ファイル生成は途中まで完了した状態で止まることがある。新規デバイスや出力ファイルを自動削除しない。失敗時は結果と実際の状態を照合する。

## 1　標準シンセ

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call native_synth_inspect '{"project_name":"Lab","track_index":1}'
python3 bitwig-mcp/tools/bitwig-mcp.py call native_synth_initialize '{"project_name":"Lab","track_index":1,"recipe_name":"classic_offbeat_bass"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call native_synth_set '{"project_name":"Lab","track_index":1,"instrument":"Polymer","filter":{"cutoff_hz":220,"resonance_percent":18},"amp_envelope":{"attack_ms":1,"decay_ms":185,"sustain_percent":22,"release_ms":45}}'
```

| 音源 | recipe_name |
|---|---|
| Polymer | classic_offbeat_bass、deep_sub、acid_303、classic_supersaw |
| Polysynth | trance_anthem、gated_pluck、analog_strings |
| FM-4 | dream_keys、glass_bell、metallic_percussion |
| Phase-4 | cosmic_sequence、digital_choir |

`init` は主要な公開パラメーターを初期化する。既存の変調経路やFXは残る。レシピは音色の出発点で、楽曲のFXやミキサーを含む完全なプリセットはバンクで保存する。Polymerのモジュール交換時は新規の絶対パス `backup_dir` が必要。PolysynthとFM-4のエンベロープは `attack_percent` 等で指定する。既存のオートメーションがある値への上書きを拒否する。

- `native_synth_validate` は `wav_path` と `expected_pitch`、または先頭に単音がある検証用の `project_name` と `track_index` を受け取る。和音のピッチや発音数の検証には使用しない。
- `native_synth_compare` は `track_index` と `other_track_index` の公開値、変調経路等を比較する。
- `native_synth_bank_save` と `native_synth_bank_restore` は `tracks` と `directory` を指定。各トラック先頭に対応音源があること。後続FXを含むチェーンを指定順に保存し、信頼できるバンクを同数の空チェーンに復元する。

## 2　オートメーション

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call automation_resolve_parameter '{"project_name":"Lab","track_index":3,"device_index":0,"parameter":"filter.cutoff"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call automation_curve '{"project_name":"Lab","track_index":3,"device_index":0,"parameter":"filter.cutoff","unit":"Hz","points":[{"bar":129,"value":300},{"bar":137,"value":1800},{"bar":145,"value":8000}]}'
python3 bitwig-mcp/tools/bitwig-mcp.py call arrangement_duplicate_with_automation '{"project_name":"Lab","tracks":[3],"start_beat":0,"end_beat":64,"destination_beat":576,"lanes":[{"track_index":3,"device_index":0,"parameter":"filter.cutoff"}]}'
```

`available` と実際のパスを確認する。直接解決できない場合にMacroを勝手に追加しない。既知の変換に限定し、Hz、kHz、note、%、st、cent、dB、pan、対数時間のs・ms・beatsとnormalizedを扱う。beatsは現在のBPMで換算する。ミキサーの直接指定はnormalizedを使う。

`automation_curve` のpointsはbeatまたはbarとvalueを持つ。preset、low、high、start_beat、end_beatでカーブも生成できる。trance_build、acid_sweep、filter_opening、filter_closing、sidechain_pumping、reverb_throw、delay_throw、snare_roll_crescendo、breakdown_fade、dj_outro_fadeに対応。

`automation_snapshot` はpointsなしで取得し、戻す場合は同じ対象に非空のpointsを指定する。復元時は一覧外の点を削除する。`automation_validate` は急変等を報告する。`automation_repeat` は追加回数repeat、`automation_stretch` はtime_scale、`automation_transform` はgain、offset、invertに対応する。伸縮と変換は既存のautomation_scaleに従い終点を含む。

`arrangement_move_with_automation` と複製は各トラックに指定区間と一致するクリップ1つが必要。列挙したレーンの開始拍以上、終了拍未満の点だけを移す。移動先は空き区間を指定する。曲線の途中に境界点を自動生成しない。

## 3　MIDIと構成

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call arrangement_build_song '{"project_name":"Lab","source":{"start_bar":1,"bars":16},"roles":{"drums":[0],"bass":[1,2],"lead":[5]},"sections":[{"name":"Groove","bars":32,"roles":["drums","bass"],"energy":0.6},{"name":"Anthem","bars":32,"roles":["all"],"energy":1,"rest_beats":1}],"seed":7}'
python3 bitwig-mcp/tools/bitwig-mcp.py call midi_drum_pattern '{"pattern":"snare_build","bars":16,"note_number":38,"rest_before_drop_beats":1}'
python3 bitwig-mcp/tools/bitwig-mcp.py call arrangement_validate_song '{"project_name":"Lab","bars":224}'
```

展開元は残し、既定では直後へ配置する。各区間の長さは原型の整数倍とする。energyは強さの初期値を決める。density、velocity_scale、semitones、rest_beatsで調整できる。1回あたり256クリップ、65,536音まで。検査時は1クリップ2,000音まで。クリップ内の時刻で検査するため、ループやオフセットがあるときは別途確認する。低域の発音数は音響的な問題を確定するものではない。ドラムは自動判定またはdrum_tracksで除外する。

音符配列は `[{"key":60,"velocity":90,"start_beat":0,"duration_beats":1}]` 形式。midi_variation、midi_note_density、midi_velocity_curve、midi_octave_layer、midi_gate_pattern、midi_arpeggiate、midi_voice_leadingで加工し、midi_chord_detect、midi_scale_validateで検査する。midi_humanizeは拡張の既存仕様を使う。midi_drum_patternのほかの候補はclassic_909、progressive、rolling_bass、offbeat_bass、hats、ride、break_fill、dj_intro、dj_outro。生成結果は確認後にarrangement_batch_create等に渡す。

## 4　ミックス

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call mix_analyze_low_end '{"project_name":"Lab","kick_track":0,"kick_note":36,"bass_tracks":[1,2],"start_beat":576,"end_beat":640}'
python3 bitwig-mcp/tools/bitwig-mcp.py call compressor_set '{"project_name":"Lab","master":true,"device_index":1,"threshold_db":-17.5,"ratio":1.47,"attack_ms":23.4,"release_ms":123,"makeup_db":1.15}'
```

- mix_spectrumはWAVの最大120秒から窓を抜き出し、FFTの13帯域比率を推定する。mix_analyze_low_endは30秒以内のキックとベースを低域に絞り、重なり・相関と合成時の変化を測定する。
- drum_pad_render、drum_pad_analyzeは対象以外を一時ミュートし、トラックのFX込みで書き出し、ミュートとソロを戻す。drum_pad_balanceはvolumesにノート番号と正規化音量の辞書を指定。drum_pad_sendは公開されたsend_indexの範囲だけを扱う。
- drum_pad_eqはbandsにfrequency_hz・gain_db・qを持つベルを指定。drum_pad_compressorはcompressionにDynamics設定を指定。既存のEQ+かDynamicsを探し、なければ該当パッドに追加する。ゲインリダクションの実測は未対応。
- mix_planはtracks、start_beat、end_beat、任意のtargets（トラック番号からLUFSへの辞書）を使って提案する。mix_transactionはbatch_plan形式のchangesを適用して再測定し、失敗・ピーク超過時に復元する。restore_afterで試行後に戻せる。手動で戻す場合はbatch_revertにchange_idを渡す。

## 5　マスター

- master_chain_templateは空のマスターかEQ+、Dynamics、Tool、Peak Limiterの順のチェーンに適用する。既定の入力ゲインは0 dB。
- master_analyze_sectionsはキューマーカーまたはrangesで分割する。master_optimizeは新規output_dirへ各試行のWAVとJSONを保存。probesとsectionsは開始拍・終了拍、sectionsはさらにmin_lufsとmax_lufsを持つ。最良結果を反映するにはapply_bestを有効にする。許容差、True Peak、最小LRA、区間制約を満たさなければ元に戻す。全曲の判定には曲全体の拍範囲を渡す。A/Bにはproduction_auditionを使う。
- master_bypass_renderは対応する内蔵マスターの有効状態を退避して書き出す。0.25.0では既知4機種のニュートラル設定に限定し、0 dBFS以上ではリミッターが作用する。復元時に競合があれば停止し、未復元を報告する。

## 6　保存と復元

project_cloneは現在の曲を新しいoutput_pathへ別名保存して切り替える。project_checkpointは最後に保存したproject_pathの複製をname付きで作成する。project_versionsで一覧を確認し、project_restoreで別ファイルに復元する。project_verifyでtracksと新規output_pathを指定してJSONを保存し、project_diffでbefore_pathとafter_pathを比較する。比較対象はMIDI、キュー、ミキサーと公開パラメーター。サンプルは外部参照が残る。

## 7　試聴と納品

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call production_audition '{"wav_path":"/tmp/Mix.wav","after_path":"/tmp/Master.wav","output_dir":"/tmp/Listen","excerpts":[{"name":"Anthem","start_seconds":251,"duration_seconds":12}],"dry_run":false}' --open-companion
```

ステレオ、モノ、低域のA/Bを音量補正して生成する。1区間1〜30秒、最大16区間。stemsに名前と先頭の揃ったWAVの辞書を指定すると、ステレオ区間でソロ・ミュートを試せる。Companionはproduction.jsonと同じフォルダー内の音声を開く。各モードのcompare.htmlはブラウザーでも利用できる。

project_delivery_exportはproject_path、output_dir、start_beat、end_beat、tracksを指定。保存済みプロジェクト、サンプル、MIDI、WAV、ステム、先頭30秒の試聴、検査JSONを新規フォルダーに出力する。premasterとpreset_tracksを指定すれば処理前WAVと内蔵音源バンクも追加する。事前に曲を保存し、実行中は編集を避ける。
