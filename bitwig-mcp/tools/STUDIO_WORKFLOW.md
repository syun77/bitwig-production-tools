# ループから全曲の確認まで

0.21.0 で追加した制作機能。以下はリポジトリ直下で実行する。プロジェクトを操作するときは Bitwig の再生・録音・オートメーション書き込みを止め、Demo を実際のプロジェクト名に置き換える。出力先には既存フォルダー内の未使用の絶対パスを指定する。

## 8小節を192小節に展開する

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call arrangement_expand '{
  "project_name":"Demo","source":{"start_bar":1,"bars":8},
  "use_source":true,"create_cue_markers":true,"dry_run":true,
  "sections":[
    {"name":"Intro","bars":16,"tracks":[0,1]},
    {"name":"Groove","bars":48,"tracks":[0,1,2]},
    {"name":"Main","bars":16,"tracks":[0,1,2,3]},
    {"name":"Break","bars":16,"tracks":[3]},
    {"name":"Return","bars":64,"tracks":[0,1,2,3]},
    {"name":"Outro","bars":32,"tracks":[0,1]}
  ]}'
```

- 小節は1始まり、トラックと拍は0始まり。1拍は四分音符。一定拍子が対象で、beats_per_bar は既定4、3/4なら3。区間の長さは元の小節数の整数倍。各トラックの範囲内の全クリップと空白を繰り返す。元の境界をまたぐクリップや既存クリップとの重複は書き込み前に拒否する。
- 既定は元の直後へ追加。destination_beat で空き位置を指定できる。use_source=true は元の位置から開始し、初回が後のセクションになるトラックでは元クリップをそこへ移す。どのセクションにも指定しないトラックは変更しない。必要なら事前に project_save_version で別名保存する。
- sections、source_moves、clip_count、end_beat を確認し、同じ指定で dry_run=false にすると1回の編集で反映する。反映後は arrangement_structure で確認。既定は独立コピー。alias=true は同一パターンを共有する。create_cue_markers=true は各セクションの先頭にマーカーを追加する。既存マーカーと同じ拍は拒否する。トラックのオートメーションは複製しない。配置数は最大4096。

## 単位を指定して設定する

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call native_device_parameters '{"action":"set","project_name":"Demo","track_index":2,"device_index":1,"values":{"CONTENTS/RELEASE":"94 ms","CONTENTS/HIGH_THRESHOLD":"-13 dB"}}'
python3 bitwig-mcp/tools/bitwig-mcp.py call master_device_parameters '{"project_name":"Demo","device_index":0,"values":{"CONTENTS/FREQ1":"1.2 kHz"},"dry_run":true}'
python3 bitwig-mcp/tools/bitwig-mcp.py call track_control '{"project_name":"Demo","track_index":2,"action":"volume","value":"-6 dB"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call track_control '{"project_name":"Demo","track_index":1,"action":"pan","value":"12% R"}'
```

パスは必ず対象デバイスで列挙する。内蔵デバイスとマスターの連続値は数値の既存規則に加え、ms、s、Hz、kHz、dB、%、ct、st、比率の文字列に対応する。文字列は現在の表示単位と照合して Bitwig の入力変換に渡す。切替・列挙値は従来どおり数値。マスターは既定の dry_run=true で requested_native を確認できる。track_control は通常トラックの -100〜+6 dB と左右100%までのパンを指定できる。数値のみの場合は従来の正規化値。外部プラグイン固有のパラメーターは対象外。

## 試聴とセクション比較

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call music_preview '{"project_name":"Demo","start_beat":0,"end_beat":32,"tracks":[0,2],"output_dir":"/tmp/Preview01"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call mix_analyze_sections '{"project_name":"Demo","ranges":[{"name":"Main","start_beat":256,"end_beat":320},{"name":"Break","start_beat":320,"end_beat":384}],"background":true}'
```

music_preview はマスターと任意の個別トラックを WAV に書き出す。after_path に同じ長さの別 WAV を渡すと、大きい方だけを減衰させた AB/A.wav と AB/B.wav も生成する。inline_audio=true は同期実行時に6 MiB以内の Preview.wav を MCP 音声として添付する。大きい場合は embedded=false と保存先を返す。CLI は添付を Base64 で表示するため通常は省略する。

mix_analyze_sections は ranges を省略すると曲の範囲をキューマーカーで区切る。指定する場合は時間順で重複のない範囲を渡す。tracks に指定したトラックも個別に測定する。LUFS、前区間とのマスター音量差 delta_lu、トゥルーピーク、LRA、4帯域比、位相相関、警告を返す。無音や短い区間では一部の値を取得できない。各区間は個別レンダーなので、前区間の残響などは通し再生と異なる場合がある。

## マスターを再測定する

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call master_finalize '{"project_name":"Demo","output_path":"/tmp/Final01.wav","target_lufs":-13.5,"true_peak":-1.2,"tolerance_lu":0.5,"max_iterations":3,"background":true}'
```

- 既定は全編をレンダーし、元の WAV から毎回 FFmpeg の2パス処理を行う。wav_path で既存 WAV 全体を使うこともできる。ライブ入力は start_beat と end_beat を両方指定して範囲を限定できる。既定は -14 LUFS、-1 dBTP、許容差0.5 LU、最大3回（1〜6回）。
- Bitwig に反映する場合は master_chain_list で位置を確認し、apply_to_bitwig=true と limiter_index を指定する。末尾の Peak Limiter（直後に Tool が1台あってもよい）のゲインと天井を調整する。初回は現状の測定。wav_path、width、highpass_hz、lra は併用できない。成功時は変更を残し、プロジェクトの保存は行わない。未達・中止時は開始値への復元を試みる。途中で対象や設定が変わった場合は上書きを避けて停止するため、作業中の編集は避ける。
- iterations に各回の実測値を返す。within_tolerance=true のときだけ指定先に WAV を作る。ピークの上限超過は許容しない。
- 音声処理には FFmpeg が必要。長い処理は background=true で開始し、返された job_id を job_status または job_cancel に渡す。キャンセルは処理単位の間に反映する。
