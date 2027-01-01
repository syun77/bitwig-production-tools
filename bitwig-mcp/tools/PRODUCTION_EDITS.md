# 制作中の編集と比較（0.22.1）

## 稼働確認

リポジトリ直下で `python3 bitwig-mcp/tools/bitwig-mcp.py doctor` を実行する。ツール一覧の全ページを取得し、FinishingTool の定義名と照合する。稼働版または対象ツールが不一致なら終了値1。標準配置とローカルビルドのバイト比較は別判定で、ファイルがない場合は null。配置済みで稼働版が古い場合は、編集中の曲を保存して Bitwig を再起動し、もう一度確認する。

## リズムを作る

以下の5ツールは曲に書き込まない。入力は `length_beats` と `notes`。時間は四分音符単位で、音高は MIDI 0〜127、velocity は1〜127。出力の notes は一括作成・差し替えに渡せる。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call midi_generate_polyrhythm '{
  "length_beats":16,"interval_beats":0.75,"origin_beat":16,
  "breaks":[{"start_beat":4,"end_beat":8}],
  "notes":[{"start_beat":0,"key":65,"duration_beats":0.16,"velocity":108},
           {"start_beat":0.5,"key":72,"duration_beats":0.16,"velocity":88}]}'
```

- `midi_generate_polyrhythm` は入力音を開始順に巡回する。origin_beat は曲頭からのクリップ位置。休止区間はクリップ内の拍を指定する。休止後や次のクリップでも位相が続く。全休止なら空配列になる。
- `midi_regularize_rhythm` は最初の発音を固定し、和音をまとめて interval_beats ごとに並べる。発音間隔が break_beats 以上ならその位置から再開する。収まらない場合はエラー。
- `midi_repeat_motif` は motif_beats ごとに反復する。末尾の音は指定長まで。
- `midi_generate_variation` は scale に音名の番号を指定する（C=0、B=11）。keep_beats 未満の発音は維持し、それ以降は隣接するスケール音へ移す。seed は既定0。同音衝突時は拒否。
- `midi_analyze_rhythm` は発音位置、和音内の最大強度、間隔、2回以上繰り返す間隔パターンの周期を返す。周期を確認できない場合は0。

## 既存の複数クリップに反映

停止したテスト曲 Demo で `arrangement_get_note_clips` の番号と曲頭からの開始拍を確認する。以下は手元の検証用クリップ名と位置に合わせて使う。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call arrangement_batch_replace '{
 "project_name":"Demo","clips":[
 {"track_index":0,"clip_index":0,"name":"A","start_beat":0,
  "range_start_beat":0,"range_end_beat":1,
  "notes":[{"key":60,"start_beat":0,"duration_beats":0.25}]},
 {"track_index":0,"clip_index":1,"name":"B","start_beat":4,
  "notes":[{"key":65,"start_beat":0.5,"duration_beats":0.25}]}]}'
```

既定はプレビュー。前後の件数を確認し、同じ入力の最上位に `"dry_run":false,"expected_revision":"返されたrevision"` を足して再送する。番号は0始まり。range と各ノートの開始はクリップ先頭基準。範囲省略時はクリップ全体を差し替える。範囲内の音は新規作成するため、元の音の個別表現や確率は引き継がない。境界をまたぐ音、同音衝突、ループ、頭をトリムしたクリップ、アレンジャー内の共有内容、重複指定を拒否する。最大128クリップ、元と新の合計65,536音。1回の編集にまとめ、失敗時は反映途中を含め逆順に復元を試みる。復元不完全のエラーなら再実行前に編集履歴を確認する。

実機検証ではプレビュー後に対象音を変更し古い revision で拒否されること、再取得後に2クリップとも更新されること、範囲外の音が残り1回の Undo で戻ることを確認する。

## ミックスを保存して復元

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call mix_snapshot '{
 "project_name":"Demo","project_path":"/absolute/Demo.bwproject","action":"save","name":"A"}'
```

**最後にディスクに保存した曲全体**が対象。先に曲を保存し、書き込み完了を確認する。未保存の変更や外部サンプル本体は含まない。センド、音源、マスター、オートメーションのほか配置も保存時点に戻る。既定はプレビュー。dry_run=false で同じフォルダーに新規保存。action=list は版名を列挙。action=restore は同じ name と同じフォルダー内の未使用の output_path（.bwproject）を指定し、dry_run=false で版の作業コピーを開く。既存ファイルは上書きしない。開いた後は project_snapshot で曲名を再確認する。audio_engine_active が false なら、復元先の曲名を指定し project_manage の activate_engine を実行してから track_snapshot を取得する。

## 区間を交互に聴く

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call mix_compare_sections '{
 "wav_path":"/absolute/A.wav","after_path":"/absolute/B.wav",
 "output_dir":"/absolute/new-comparison","monitor":"stereo",
 "excerpts":[{"name":"Intro","start_seconds":0,"duration_seconds":8},
             {"name":"Peak","start_seconds":32,"duration_seconds":8}]}'
```

Bitwig 同梱の Java に対応した 0.22.1 以降を使う。FFmpeg と同一サンプルレートの2つのWAVを使用。1〜30秒の区間を最大16個まで指定する。monitor は stereo、mono、bass（150Hz以下）、high（4kHz以上）。区間ごとに大きい方だけを減衰して比較し、端に短いフェードをかける。出力は個別WAVと指定順の A→B を連結した AB.wav。無音や尺不足の場合は区間を見直し、新しい出力先を指定する。background=true は job_status で確認。同期時の inline_audio=true は6MiB以下の連結音声を添付する。
