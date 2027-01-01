# Bitwig MCP 0.23.0 の制作ツール

拡張を配置し、Bitwig本体の再起動後にリポジトリ直下で `python3 bitwig-mcp/tools/bitwig-mcp.py doctor` を実行します。`running_version`、`missing`、`default_install_matches_build` を確認してください。以下の例では `project_name`、絶対パス、パラメーターを実際の環境に合わせます。書き出し先は既存ディレクトリ直下の新しい名前を指定します。

## Phase 4　音の重なりとマスター

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call mix_analyze_masking '{"project_name":"Demo","tracks":[0,1,3],"ranges":[{"name":"Drop","start_beat":128,"end_beat":160}],"background":true}'
```

- 停止中のプロジェクトで2〜12トラックを比較します。範囲省略時はキューマーカーで区切ります。合計96レンダーまで。長い処理では返された `job_id` で `job_status` を確認し、必要なら `job_cancel` を使います。
- WAVを使う場合はプロジェクトとトラックの代わりに `{"stems":[{"name":"Kick","wav_path":"/tmp/kick.wav"},{"name":"Bass","wav_path":"/tmp/bass.wav"}]}` を渡します。開始位置、長さ、サンプルレートを揃えた24〜192 kHzのモノまたはステレオが対象です。
- 20 / 60 / 120 / 350 / 2000 / 5000 / 12000 Hzを境界とする6帯域で、Hann窓、50%オーバーラップのFFTを使います。左右のパワーを平均し、両者が `floor_dbfs`（既定 −48）以上、差が `gap_db`（既定9 dB）以内の窓の割合を `overlap_fraction` に返します。該当ゼロの組は省略します。弱い方のレベルが最大になる時刻が区間先頭からの `strongest_seconds`、その窓の両レベルが `levels_dbfs` です。重なりが意図的な場合もあります。EQ調整の要否は試聴で判断してください。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call master_finalize '{"project_name":"Demo","wav_path":"/tmp/mix.wav","output_path":"/tmp/master.wav","comparison_dir":"/tmp/compare","target_lufs":-14,"true_peak":-1}'
```

- 新しい `comparison_dir` を指定すると、合格した出力の最大サンプルピークを中心に最大12秒を切り出し、処理前と処理後を音量合わせして `AB.wav` に連結します。比較には1秒以上の有音素材が必要です。測定には `crest_db`、`peak_seconds`、`mono_fold_db`（モノ平均後のパワー変化、完全相殺時はnull）が加わります。
- [既存のBitwigリミッターモード](STUDIO_WORKFLOW.md) で `apply_to_bitwig:true`、`limiter_index` と `peak_probe:true` を指定すると、16拍を超える範囲では再試行前に前回のピーク付近を16拍レンダーします。拍位置は時間比による推定でテンポ変化時はずれます。超過時は天井を下げます。合否は毎回、対象全体のLUFSとTrue Peakで判定します。処理前は初回のリミッター設定での出力です。反復の詳細は `iterations` と `next_probe` を確認します。

## Phase 5　音色バンクとドラム

対象はPHAZ6、DENS8、Prism XT、MORPHのCLAP版です。`synth_bank_generate` に次の形式で2つの設定を渡します。元の音色は手元の単一音源の .bwpreset を使います。例のラベルは実機の `plugin_parameters` にある一意の名前またはパスに置き換えます。

```json
{
  "name":"Sweep","count":6,
  "patches":[
    {"name":"Dark","synth":"DENS8","preset_path":"/tmp/base.bwpreset","values":{"FilterCutoff":0.22}},
    {"name":"Bright","synth":"DENS8","preset_path":"/tmp/base.bwpreset","values":{"FilterCutoff":0.81}}
  ]
}
```

1. 同一音源、同一ファイル、同一キーの連続値を0〜1で指定します。生成は両端を含む2〜64段階の線形補間です。`synth_bank_morph` では `count` を `amount`（0〜1）に替えると1設定を返します。スイッチ、経路、列挙値の補間には使わないでください。
2. 専用プロジェクトを開き、アレンジャーは空のデバイスチェーンを持つ楽器トラック1本だけにします。エンジンを有効にして停止します。保存・検証・試聴は既定の `dry_run:true` で入力と環境を確認します。実際のロードと値の確認は `dry_run:false` で行います。処理中はプロジェクトや選択を変更しないでください。
3. `synth_bank_save` に `project_name`、生成結果の `patches`、新規 `output_dir` を渡します。各設定で元ファイルをロードし直し、指定値を書き込み、読み戻して個別に保存します。保存先にBitwigライブラリ内の新規フォルダーも指定できます。失敗時はそれまでに保存されたファイルが残ります。
4. 先頭にループ・オフセットなしのMIDIクリップを1つ置き、0拍から単音を1音だけ入れます。`synth_bank_validate` に保存結果の `patches` と `project_name` を渡すと各ファイルを再ロードし、指定値を照合して発音を検査します。`end_beat` は既定8拍です。`synth_bank_audition` はさらに新規 `output_dir` を指定して同じ演奏のWAVを残します。いずれも一時デバイスを処理ごとに取り外します。
5. `synth_bank_normalize` に `previews`（各要素は `wav_path` のみ）と新規 `output_dir` を渡します。既定 −18 LUFS、全候補で約1.1 dBのピーク余裕を取れる共通目標に抑え、ゲインだけで試聴WAVの音量を合わせて再測定します。音源の出力設定は保持されます。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call midi_generate_drums '{"bars":4,"lanes":[{"key":36,"steps":"X...x...x...x..."},{"key":42,"steps":"..x?..x?..x?..x?","fill_steps":"..x...x...x.xxxx"}],"fill_every":4,"variation":0.5,"seed":7,"swing":0.1}'
```

4拍を16分割します。`.` は休符、`x` は通常、`X` はアクセント、`?` は確率的な弱打です。`variation` は弱打の発生確率とベロシティの揺れ、`swing` は裏の16分音符を遅らせる割合（0〜0.49）です。`fill_every` 小節ごとに指定レーンの `fill_steps` が使われます。返った `notes` と `length_beats` を `arrangement_batch_create` のクリップに渡すと編集可能なMIDIになります。

## Phase 6　曲構成の確認

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call arrangement_map '{"project_name":"Demo","beats_per_bar":4,"output_path":"/tmp/arrangement.html"}'
```

`output_path` 省略時はJSONのみを返します。`start_beat` と `end_beat` で対象範囲を絞れます。ローカルHTMLでは区間選択、横幅変更、トラック名検索ができます。小節、クリップ、区間を選ぶと `mix_analyze_sections` に渡せるJSONが表示されます。構成の変更には `arrangement_structure`、`arrangement_expand`、`arrangement_duplicate_section` を使い、変更後に再出力してください。

密度は配置のあるトラック数です。ミュートされたMIDIクリップは除外し、オーディオは配置を数えます。1024列を超える場合は複数小節をまとめます。MIDIのノート数はループ元の内容です。HTMLには曲名とトラック名が入るため、曲側のフォルダーに保存してください。
