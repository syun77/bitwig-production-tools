# MORPH 0.1.0

macOS 用のウェーブテーブルシンセです。2基のオシレーター、サブ、ノイズ、フィルター、LFO とエフェクトを備えています。[SocaLabs Wavetable の固定版](https://github.com/FigBug/Wavetable/tree/841805a1e28a001f7531c777086463697ad4fd8e) の音源と画面を使い、MORPH 専用の CLAP としてビルドします。

## ビルドと導入

Xcode Command Line Tools、CMake 3.22 以上、Git、Python 3 が必要です。リポジトリ直下から実行します。

```sh
vst/morph/build.sh
vst/common/test-clap.sh morph
```

初回は setup.sh が GitHub から上流ソースと依存ライブラリを取得します。ビルドは現在の Mac のアーキテクチャ向けです。並列数は `JOBS=4 vst/morph/build.sh` のように調整できます。

1. `vst/morph/build/MORPH_artefacts/Release/CLAP/MORPH.clap` を `~/Library/Audio/Plug-Ins/CLAP/` にコピーします。既存版がある場合は先に退避します。
2. MCP で操作する場合は、このリポジトリの [Bitwig MCP をビルドして導入](../../bitwig-mcp/README.md#ビルドと導入)します。
3. Bitwig を再起動し、ブラウザーで MORPH を選びます。MCP から挿入する場合は `device_insert` に `name="MORPH"` と `format="clap"` を指定します。

CLAP ID と Bundle ID は `audio.phaz6.morph` です。ユーザープリセットは `~/Library/Audio/Presets/PHAZ6 Audio/MORPH/Presets/` に保存します。初期波形とファクトリープリセットは CLAP 内の Resources から読みます。元製品の設定移行とクラッシュ報告アプリの起動処理は除外しています。

## Bitwig MCP で音を作る

まず OSC1 を有効にした音色で、`Osc1Pos` を変えて波形を聴き比べます。専用ツールは [31項目](controls.txt) を扱います。波形ファイルの選択、OSC のオン・オフ、変調の割り当ては音源画面で行います。

| 操作 | 手順 |
| --- | --- |
| 取得 | `morph_inspect` に `project_name`、0始まりの `track_index` と `device_index` を渡します。`editable` が false なら `unsupported` を確認します。 |
| 計画 | `morph_plan` に取得した `target_id`、`revision`、`changes` を渡します。例は `[{"key":"Osc1Pos","from":0.0,"to":0.65}]` です。from は必ず最新の `values.Osc1Pos.normalized` に合わせます。値は0〜1です。 |
| 適用 | 再生、録音、オートメーション書き込みを止め、5分以内に `morph_apply` に `plan_id` を渡します。`status` が verified なら `change_id` を控えます。 |
| 試聴 | `morph_audition` に最新の `target_id`、`revision`、`note=60`、`velocity=80`、`duration_ms=600` を渡します。 |
| 復元 | `morph_revert` に `change_id` を渡します。手動変更と競合した値は上書きしません。`conflicts` と `unrestored` を確認し、再取得します。 |

履歴は拡張内の一時記憶です。操作中はプロジェクトを切り替えず、拡張の再起動前に必要な復元を済ませます。

## 検証と保守

- `vst/common/test-clap.sh morph` はビルド形式、署名、識別子、31項目の名前と値の変更・復元、44.1/48 kHz での発音を調べます。
- Bitwig では `python3 bitwig-mcp/tools/check_synth.py morph "New 1" 0` で読み取ります。プロジェクト名とトラック番号は実際の対象に合わせます。停止中の検証用トラックで `--round-trip --audition` を加えると、4項目を一時変更して前後を試聴し、復元後の全公開値を照合します。
- `processor.py` は上流を直接変更せず、ビルド先に加工したソースを生成します。リバーブの Decay と区別するためアンプの ADSR に AMP を付け、プリセット用の内部 ID は維持します。
- 上流本体は [BSD-3-Clause](https://github.com/FigBug/Wavetable/blob/841805a1e28a001f7531c777086463697ad4fd8e/LICENSE) です。外部配布前に JUCE、Gin、同梱波形、プリセット等の個別条件を確認してください。
