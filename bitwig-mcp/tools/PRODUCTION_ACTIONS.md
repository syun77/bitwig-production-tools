# 0.25.0 で8音色から曲を展開する

Bitwig 本体の再起動後、リポジトリ直下で `python3 bitwig-mcp/tools/bitwig-mcp.py doctor` を実行し、稼働版と配置版を確認する。以下は検証用コピー「Lab」の独立した例。実際のプロジェクト名、0起点のトラック・デバイス番号、絶対パスに置き換える。再生と録音、オートメーション書き込みを停止する。

## 音源を用意する

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call production_template '{"genre":"Uplifting Trance"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call track_batch_create '{"project_name":"Lab","genre":"Uplifting Trance","dry_run":true}'
python3 bitwig-mcp/tools/bitwig-mcp.py call synth_initialize '{"project_name":"Lab","track_index":0,"profile":"bass_mono","dry_run":true}'
```

- テンプレートは138 BPM、F♯ minor、224小節、8トラックの提案。ほかに Kawaii Future Bass、Melodic Dubstep、Progressive House、Synthwave、Liquid Drum & Bass、J-Core に対応する。作成時にテンポ、キー、構成、マスター設定は変更しない。
- 作成内容を確認してから `dry_run:false` で実行する。個別指定は genre を外し、`"channels":[{"name":"Pluck","instrument":"PHAZ6","profile":"pluck","volume_db":-12}]` を渡す。PHAZ6、DENS8、Prism XT、MORPH の CLAP 版が対象。Prism XT は profile の代わりに preset も使える。
- 初期化は init、bass_mono、bass_stereo、lead、chord、pluck、pad、arp に対応。変更する公開パラメーターと `unavailable` を確認する。内部状態の完全リセットは行わない。プレビューの plan_id を batch_apply に渡す。復元時は change_id を batch_revert に渡す。

## 音を調べて再利用する

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call synth_validate_sound '{"wav_path":"/tmp/note.wav","expected_pitch":45,"gate_seconds":1,"role":"bass"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call synth_bank_capture '{"project_name":"Lab","name":"Trance","tracks":[0,1,2,3,4,5,6,7],"output_dir":"/tmp/trance-bank","include_fx":true,"dry_run":true}'
python3 bitwig-mcp/tools/bitwig-mcp.py call synth_bank_restore '{"project_name":"Lab","tracks":[8,9,10,11,12,13,14,15],"directory":"/tmp/trance-bank","dry_run":true}'
```

単音の音程、左右差、位相、音量、エンベロープを検査する。和音や強い変調では音程推定が不安定になる。WAV の代わりに project_name と track_index を指定する場合は、先頭拍に単音を置いた検証用トラックを用意する。

保存先には新規ディレクトリを指定する。既定は各トラックの先頭シンセのみ。include_fx で後続デバイスも含める。信頼できるバンクを同数の空チェーンへ指定順に復元する。一括作成や復元の途中で失敗したら完了分と停止先を確認する。作成済みトラックを自動削除しない。

## 16小節を変奏する

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call arrangement_compose_sections '{"project_name":"Lab","source":{"start_bar":1,"bars":16},"parts":[{"name":"Build","bars":16,"tracks":[0,2],"density":0.75,"rest_beats":1},{"name":"Anthem","bars":32,"tracks":[0,1,2,3],"velocity_scale":1.05}],"seed":7,"dry_run":true}'
```

各トラックに指定区間と一致するオフセットなし・ループなしのMIDIクリップが必要。既定では元の直後の空き範囲へ展開する。同時発音をまとめて間引く。各区間の長さは原型の整数倍。移調は semitones で指定する。1回の上限は256クリップ、65,536音。

automation_batch_set の points には beat または bar を指定する。beat は0起点、bar は1起点。beats_per_bar の既定は4。automation_generate_curve は smooth、automation_generate_lfo は pumping に対応する。

## ミックスと比較

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call drum_pad_mixer '{"project_name":"Lab","track_index":8,"pads":[{"role":"kick","volume":0.7,"pan":0.5},{"note":42,"mute":false}],"dry_run":true}'
python3 bitwig-mcp/tools/bitwig-mcp.py call eq_set '{"project_name":"Lab","track_index":3,"device_index":1,"bands":[{"type":"highpass","frequency_hz":110,"slope":24},{"type":"bell","frequency_hz":320,"q":1.2,"gain_db":-2}],"dry_run":true}'
python3 bitwig-mcp/tools/bitwig-mcp.py call reference_compare '{"wav_path":"/tmp/mix.wav","reference_path":"/tmp/reference.wav"}'
```

- パッドは volume と pan が0〜1。中央は0.5。標準配置と異なるキットでは pads を省略して一覧を取得し、note で指定する。
- EQ+ は最大8バンド。ほかの内蔵エフェクトは effect_set で device_name と values を指定し、対応するパラメーターに単位付き文字列を使える。
- sidechain_trigger は非ループのMIDIからキック（既定36）を取り出す。出力先は音源を挿した空の専用トラックでフェーダーを−100 dBにしておく。sidechain_auto_setup でそのトラックをプリフェーダー接続する。attack_ms、release_ms、threshold_db、ratio を指定できる。
- reference_compare は同じサンプルレートのWAVを使う。差はリファレンスから現ミックスを引いた値。帯域差は相対エネルギー比のdB差。
- [mix_compare_sections](PRODUCTION_EDITS.md) は区間別の音量をそろえて AB.wav と compare.html を出力する。WAVを同じフォルダーに置いてブラウザーで開く。A/Bキーで再生位置を引き継ぎ、区間変更で先頭に戻る。
