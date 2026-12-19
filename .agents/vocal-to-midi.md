# ボーカルトラックの MIDI 化

Bitwig のボーカルをパート単位で採譜し、指定のインストゥルメントトラックに配置する作業では、Bitwig MCP と NeuralNote CLI を使う。ユーザーが事前調査を依頼した場合は、読み取りと一時ファイルでの検証までにとどめる。

1. **対象を確認する。** `project_snapshot` でプロジェクト名とオーディオエンジンの状態を照合する。`arrangement_get_cue_markers`、`arrangement_get_audio_clips`、`arrangement_get_note_clips` でパートの境界、ボーカル素材、配置先の空きを確認する。マーカー名の前後空白は照合時に考慮する。間奏・Break・配置済みパートの扱いは依頼に従い、同名トラックはアレンジャー上の位置とインデックスで区別する。
2. **パートごとの WAV を用意する。** 範囲と素材を確認できる既存 WAV は再利用できる。必要な境界だけを `arrangement_split_audio_clip` で分割し、単一クリップの開始・終了拍を `arrangement_bounce_audio_in_place` に指定する。バウンス・イン・プレイスは元トラックの対象クリップを差し替える。エラーやタイムアウトの直後は、同一範囲のクリップの WAV 参照とファイルの長さを確認してから再試行を判断する。
3. **NeuralNote CLI で採譜する。** `neuralnote transcribe INPUT.wav --bpm BPM --instrument voice --output PART.mid` を使う。一定テンポの区間にはその BPM を指定し、曲中でテンポが変わる場合は実際のテンポに合わせて区間を切るか、拍位置への変換を別途検証する。生成した MIDI のノート数と終端が対象区間に収まるか確認する。
4. **ノートを配置する。** `arrangement_import_midi_notes` に MIDI の絶対パス、配置先の `track_index`、各パートの `start_beat` を渡す。拍は0起点の四分音符単位。既存クリップの上書きはユーザーの依頼があり、対象の開始拍・トラック・名前が一致する場合に `replace_clip_name` で行う。元クリップが長いと差し替え後もその範囲を保持する。
5. **読み戻して保存する。** `arrangement_get_note_clips` で配置先、開始拍、ノート数を各 MIDI と照合し、`project_save` にプロジェクト名を指定する。`save_requested: true` の後にプロジェクトファイルの更新や保存ログを確認する。書き込みが確認できない場合は、Bitwig の保存操作で確認し、どの方法で保存したかを報告する。

変換結果と楽曲素材は楽曲側またはローカルの作業フォルダに置く。具体的なツールの導入方法は [Bitwig MCP](../bitwig-mcp/README.md) と [NeuralNote CLI](../neuralnote-cli/README.md) を参照。
