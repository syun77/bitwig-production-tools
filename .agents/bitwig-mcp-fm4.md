# Bitwig MCP で FM-4 の音色を作る

Bitwig の編集・試聴・確認は MCP で行う。検証には専用プロジェクトかコピーを使用する。以下は Bitwig Studio 6.2 Beta 3 で確認した操作に基づく。引数の詳細は [Bitwig MCP の README](../bitwig-mcp/README.md) を参照する。

## FM-4 の挿入と基本設定

1. `project_snapshot` でプロジェクト名と対象トラックを照合する。試聴や保存にエンジンが必要な場合は、対象タブで `project_manage` の `activate_engine` を実行し、`audio_engine_active: true` を確認する。
2. 空のインストゥルメントトラックを選択した状態で `fm4_insert` を使う。FM-4 の UUID は `7a0a94df-3aa4-4bb5-8e24-2511999871ad`。成功応答の `verified: true` と `device_chain_list` の先頭を確認する。タイムアウト時は再試行前にチェーンを読む。
3. `fm4_parameters` の `list` でパスと単位を確認し、基準値を `set` でまとめて設定する。比率は倍率、周波数オフセットは Hz。 `fm4_matrix` は変調元から変調先への交点を扱う。例として OP2→OP1 を指定し、値は0〜1で入力する。オペレーターの Mod 基準値、マトリクスの交点、モジュレーターによる深さを個別に読み戻す。

## エレピとベルの設計

- 弱打を柔らかく、強打を明るくするには、`device_modulators` で `expressions` を追加し、`fm4_velocity` で Velocity を変調元オペレーターの Mod に割り当てる。Velvet Tines では OP2／OP4 の Mod へのルートを検証した。強弱の違いはレベルに加えて立ち上がりの部分音対基音比で確認する。
- ベルの金属的な立ち上がりには、整数倍から外れた周波数比の変調元を使える。Glass Bell では OP2→OP1 と OP4→OP3 を使用した。金属的な成分を振幅の余韻とは別に減衰させたい場合は、`device_modulators` で `adsr` を追加し、`fm4_adsr` の `configure` と `set` で短いアタック・減衰と低いサステインを変調元の Mod に割り当てる。振幅の余韻は FM-4 本体の AEG で調整する。ADSR の値は `list` の単位で指定する。
- Velocity と ADSR は、同型が複数ある場合に `modulator_index` を指定する。深さ0は経路を解除する。変更後は対象 OP、深さ、有効状態を照合する。

## Reverb、Delay、デバイスページ

- 音色と一緒に FX を保存する場合は、FM-4 の `FX` コンポーネントへ `device_nested_insert` で挿入し、`device_nested_parameters` で基準値を調整する。トラック・FM-4・子チェーン内の位置は `device_chain_list` で確認する。
- Velvet Tines の確認値は Reverb（`5a1cb339-1c4a-4cc7-9cae-bd7a2058153d`）の `CONTENTS/MIX=0.14`、Delay-1（`2a7a7328-3f7a-4afb-95eb-5230c298bb90`）の Mix 9% と270 ms。Delay-1 の非同期設定は `CONTENTS/SYNC=0`、時間は `CONTENTS/TIME` に秒で指定する。
- `device_preset_page_create` で音色と FX の操作を親のプリセットページへ割り当てる。既存ページは `device_preset_page_list` で確認し、`device_preset_page_edit` で必要なスロットを更新する。子 FX を割り当てる場合は子デバイスとパラメーターパスも照合する。Mix をプリセットに持たせる場合は基準値を設定する。オートメーション経由で基準値を検証した際は `automation_write:false` を使用した。

## 試聴・保存・再適用

1. 弱打と強打の比較には専用プロジェクトの単一楽器トラックと空のデバイスチェーンを用意し、同じ音高・長さの単音を弱打→強打の順に置く。Glass Bell の確認条件は C4、ベロシティ24／112。弱打のノートオフから強打まで0.3秒以上空け、余韻に応じて間隔を伸ばす。
2. `preset_audition` の `velocity_comparison` に配置済みの単音情報を指定する。打鍵時刻は WAV の先頭が0。無音やピークの異常がないことを確認し、立ち上がりの部分音対基音比とノートオフ後の減衰を比較する。試聴 MIDI・テンポ・トラック設定を変えたら `render_revision` を更新する。測定窓だけの変更には既存 WAV を再利用できる。
3. `device_preset_save` で .bwpreset を保存し、検証用デバイス位置で `device_manage` の `replace_preset` を実行する。基準値、マトリクス、Velocity／ADSR の経路、FX の Mix、ページの割り当てを独立に読み戻して照合する。
