# PHAZ6 を Codex から操作する

Bitwig MCP は PHAZ6 の CLAP と VST3 に対応する。CLAP 版では `phaz6_inspect` の `plugin_id` が `clap:audio.phaz6.synth` になる。v0.5 で取得・計画、v0.6 で適用・復元、v0.7 で単音試聴・プリセット保存を拡張側に実装した。連続試聴の復元修正は VST3 0.8.1 と対応する拡張の両方に含まれる。「打鍵の瞬間だけもう少し明るく。音量設定はそのまま」といった依頼に対して、現在の音色を読み、変更箇所を絞って聴き比べ、元に戻せる。

## PLUCK の編集

`phaz6_inspect` の `values.pluck` は PHAZ6 Pluck の基準値です。対応版では従来の86項目に加えて表示します。`phaz6_plan` には整数で `{"key":"pluck","from":0,"to":35}` のように渡します。from は取得した値に合わせます。0 は OFF、1〜100 は減衰の長さです。FX 全体または Pluck のバイパス中は音に反映されません。ファクトリー音色の読み込みで値が変わるため、選択後は値を再確認します。

## 表示モード（v0.9.4）

`phaz6_inspect` に project_name と0始まりの track_index、device_index を渡し、`view_available` と `view` を確認する。以下の ID は返された target_id に置き換える。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call phaz6_get_view '{"target_id":"ID"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call phaz6_set_view '{"target_id":"ID","view":"expert"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call phaz6_set_view '{"target_id":"ID","view":"fm_lab"}'
```

切り替えはオーディオエンジンを有効にし、再生・録音・オートメーション書き込みを停止して行う。対象の表示パラメーターにアレンジャーのオートメーションがある場合は変更しない。手動のボタンと同じ値を読み書きし、変更後はホストの値を再取得する。ウィンドウは自動で開かず、ブラウザーで試聴中なら閉じた後に指定した画面が見える。表示は音色の revision に含めない。マクロ適用後も同じ target_id で切り替えられ、復元には従来の change_id を使える。

更新後は Bitwig を再起動し、検証用の PHAZ6 で `python3 vst/phaz6/tests/check_bitwig_view.py "プロジェクト名" 0` を実行する。表示を往復し、他の公開パラメーターが一致することを確認する。

## 内蔵マクロ（v0.9）

`phaz6_inspect` の `macros_available` を確認する。挿入直後に values が空なら読み込みを待ち、再取得する。基準値86項目と別に、`macros` に4ノブ、各8接続、実効値を返す。[変更例と対象一覧](macros.md)を参照。plan → apply → audition → revert の順で操作し、複数の change_id は新しい順に戻す。

実機試験は未割り当ての PHAZ6 を検証用トラックの先頭に置いて選択し、停止状態で行う。次のコマンドは音を3回鳴らし、同梱音色を選択・復元し、最後に編集前と全公開値を照合する。

```sh
python3 vst/phaz6/tests/check_bitwig_macros.py 'New 1' 0 --play-and-revert
```

## 使い方

Bitwig の設定 → コントローラーで **syun77 → Bitwig MCP Server** を有効にする。拡張の更新後は Bitwig を再起動する。アレンジャーのメインチェーンに PHAZ6 を置く。プリセット読み込みでデバイスが置き換わったら、改めて音色を取得する。再生を止め、Codex に例えば次の順で依頼する。

1. 「先頭トラックの PHAZ6 を取得して、どの OP がキャリアか教えて」
2. 「OP2 の出力を少し下げる変更案だけ見せて」
3. 「その案を適用して。元に戻せるように change_id を残して」
4. 「変更後を MIDI 60、ベロシティ80で600ミリ秒鳴らして」
5. 「今の音を Bitwig のユーザープリセットに Glass Keys という名前で保存して」
6. 「トラックの音色は元に戻して」

`phaz6_inspect` の `unsupported` が空であることを確認し、`values` の値を `from` に渡す。適用結果は `status` が `verified` のときだけ成功。通信断で結果が分からない場合は同じ `plan_id` で再照会する。`rolled_back` は適用失敗後の復元完了、`rollback_incomplete` は未復元あり。復元で `incomplete` が返ったら `conflicts` と `unrestored` を確認する。復元後の次の編集は再取得から始める。

## 同梱プリセットの検索・選択・試聴（v0.8）

例として「PHAZ6 のベルを5件探して、2番目を試聴。聴き終えたら元の音に戻して」と依頼できる。

1. `phaz6_preset_search` に `{"query":"bell","limit":5}` を渡す。検索だけでは音色に触れない。引数なしで全件を対象にする。`query` は英字の大小を区別せず、空白区切りの全語を音色名・バンク名・カテゴリから部分一致で探す。`bank` は Dexed_01、SynprezFM_01〜SynprezFM_32 の完全一致。`category` は UI と同じ名前による推定分類で Bass、Bell、Brass、Keys、Lead、Pad、Pluck、Strings、FX、Percussion、Other。`limit` は1〜100（既定20）、`offset` は0始まり。`total` と `has_more` で続きを確認する。
2. `phaz6_inspect` で対象を取得する。`factory_available` が false の場合はプラグインの版と再スキャンを確認する。再生・録音とオートメーション書き込みを止める。
3. `phaz6_preset_select` に `target_id`、`revision`、検索結果の `preset_id` をそのまま渡す。例えば `SynprezFM_32.syx#31` は最終バンクの32番。表示用の `slot` は1始まり。選択するとそのインスタンスのバンクと編集音色が入れ替わる。元ファイルへの書き込みはない。
4. `status` が `verified` なら、返された新しい `target_id` と `revision` で `phaz6_audition` を呼ぶ。採用する場合はそのまま使える。保存は明示的に依頼されたときだけ行う。
5. 元に戻すには選択結果の `target_id`、`revision`、`restore_id` を `phaz6_preset_restore` に渡す。履歴はインスタンスごとに直前の選択1回分のみ。候補を聴き比べる場合は毎回復元してから次を選ぶ。後から変更した場合は復元を拒否する。履歴はプロジェクトに保存されない。

対象は両方のビルドに同梱する `assets/builtin_pgm.zip`。ユーザーが Cartridges に追加・上書きした SYX、Favorites、Recent は検索に含まれない。両形式の `PHAZ6 Factory Request` は一時的な制御用パラメーターで、自動化には使わない。選択時はメッセージスレッドでバンクを読み、Bitwig から86項目を再取得して照合する。

### 連続試聴と復元（v0.8.1）

選択直後に同じ音色を再指定した場合、編集がなければ同じ復元 ID を返す。両形式とも同じ選択の重複で元音色の控えを上書きせず、復元要求が重なっても同じ控えを使う。MCP は処理中の一時的な一致を除外するため、制御値が0で全公開値が360ミリ秒以上安定したことを確認する。復元時は選択前の全公開値と誤差 0.000001 未満で照合し、編集対象の86項目は整数で完全一致を求める。

結果が戻らない場合、要求前の全公開値と完全一致し安定した場合に限って最大1回再送する。4秒以内に確認できなければ試聴を止め、再取得する。状態が不明なまま次の音色を選ぶと、1段階分の復元先が入れ替わる。編集した音を長く保持したい場合は事前に別名で保存する。

## 試聴と保存（v0.7）

どちらも直近の `phaz6_inspect` または `phaz6_apply` が返した `target_id` と `revision` を使う。UI での変更や復元後は再取得する。音色を比較するときは、編集前と編集後にそれぞれの ID で同じ試聴条件を指定する。

```json
{"target_id":"<target_id>","revision":"<revision>","note":60,"velocity":80,"duration_ms":600}
```

`phaz6_audition` は MIDI ノート 0〜127、ベロシティ 1〜127、長さ 50〜5000 ミリ秒を受け取る。再生・録音・オートメーション書き込みを止め、エンジンを有効にする。トラックはミュートを解除し、PHAZ6 を先頭に置くと確実。既存のトラック経路で鳴るため後段のエフェクトやミキサー設定も反映される。クリップの作成、ソロ、選択変更、WAV 出力は行わない。`note_off_sent` はノートオフを送ったことを示す。選択トラックの `track_meter_peak` は試聴中の左チャンネルのメーター値で、他の入力や余韻も含み得る。

```json
{"target_id":"<target_id>","revision":"<revision>","output_path":"/absolute/path/Glass Keys.bwpreset"}
```

`phaz6_save_preset` は既存フォルダー内の新しい絶対パスに、現在の PHAZ6 デバイス単体を Bitwig 形式で保存する。ユーザーライブラリに表示する場合は Bitwig で設定したプリセットフォルダーを選ぶ。拡張子は `.bwpreset`。同名ファイルは上書きせず、キャプチャ前後で公開値が変化した場合も保存しない。成功時の `path` は保存先を示す。プロジェクトの保存、トラック上の他のデバイスの保存、SysEx バンクへの書き込みは行わない。

## 制御経路

```text
Codex ──→ Bitwig MCP 拡張の PHAZ6 専用ツール
              ├─ プロジェクト・対象照合、変更計画、履歴
              └─ Bitwig のプラグインパラメーター
                    ↕ CLAP / VST3
                 JUCE APVTS ──→ FM LAB / EXPERT / 音源 / 保存状態
```

音色の現在値は既存の APVTS とホストを正本とする。VST に HTTP サーバーを持たせず、ウィンドウが閉じていてもホスト経由で操作する。音声処理スレッドでは通信、ファイル操作、JSON 解析を行わない。製品 ID、パラメーター ID・順序・範囲、状態形式を維持する。v0.8 は既存のパラメーターの末尾に選択要求用の1項目を追加する。

## 既存機能と実機確認

- [Bitwig MCP](../../../bitwig-mcp/README.md) の `project_snapshot` と `device_chain_list` でプロジェクトとアレンジャーのメインチェーンを確認する。インデックスは 0 始まり。グループ行の扱いが異なる一覧から番号を流用しない。
- [plugin_parameters](../../../bitwig-mcp/src/main/java/io/github/march7/bitwigmcp/mcp/tool/ExternalDeviceTool.java) は一覧、単独読み取り、単独設定ができる。返却行の `parameter` がホスト用パス。`name` は名前、`value` は 0〜1。パスを指定すると表示値や選択肢を要求できる。`display_values` は最大16件。設定にプロジェクト名や変更前値を渡す欄はない。
- [実装](../../../bitwig-mcp/src/main/java/io/github/march7/bitwigmcp/bitwig/BitwigPluginParameters.java) はメインチェーン用。ネスト内、未ロード、空の一覧は初版の対象外。直接設定では Bitwig の Undo が効かない場合がある。
- 0.4.1 のローカル VST3 を Pedalboard で読むと187項目。初版の編集対象は [定義ファイル](mcp-parameters.json) の86項目。表示名、値域、刻みを照合済み。Bitwig 6.2 Beta 3 では185項目が公開され、86項目すべてを照合できた。

## パラメーターの契約

Codex は音色上の値を渡す。定義の `{n}` は画面上の OP 1〜6、`{s}` は EG 1〜4。6 OP × 14項目に Algorithm と Feedback を加える。内部での処理順 OP6→1 と混同しない。

| 操作キー | 実値 | 意味 |
|---|---|---|
| `algorithm` / `feedback` | 1〜32 / 0〜7 | 接続とフィードバック |
| `op2.enabled` / `op2.mode` | 0, 1 | OFF / ON、Ratio / Fixed |
| `op2.level` | 0〜99 | OP 出力。役割はアルゴリズムに依存 |
| `op2.coarse` / `op2.fine` | 0〜31 / 0〜99 | 周波数設定。Ratio の coarse 0 は 0.5 倍 |
| `op2.detune` | −7〜7 | 中央は 0 |
| `op2.rate2` / `op2.eg_level2` | 0〜99 | 移動速度と到達点。秒数や dB に置き換えない |

整数値 x は `(x−min)/(max−min)` に変換する。例として ALGO 05 は 4/31、LEVEL 72 は 72/99、DETUNE 0 は 0.5。逆変換は最近整数へ丸め、読み戻した実値の一致を判定する。範囲外、小数、重複キー、未知キーは全件適用前に拒否する。

[JUCE ID](../source/parameter/MetaParameter.h) と VST3 の表示名、Bitwig のパスを区別する。ホストから毎回一覧を取得し、表示名の一意一致と正規化値が整数の刻みに合うことを確認してバインドする。名称変換や重複があれば推測で書かない。ホスト側で確認した対応表をバージョン別に追加する。全187件の表示順を固定アドレスにしない。

## MCP ツール

| ツール | 入力 | 結果 |
|---|---|---|
| `phaz6_inspect` | project_name、track_index、device_index | target_id、revision、利用可能なキー、現在値、各 OP の役割と接続先 |
| `phaz6_plan` | target_id、revision、changes | plan_id、実値の前後差分、警告。音は変えない |
| `phaz6_apply` | plan_id | change_id、新 revision、再取得した実値、適用結果 |
| `phaz6_revert` | change_id | 復元済み・競合・未復元のキーと現在値 |
| `phaz6_preset_search` | query、bank、category、offset、limit（全て任意） | results、total、has_more |
| `phaz6_preset_select` | target_id、revision、preset_id | preset、新 revision、restore_id、values |
| `phaz6_preset_restore` | target_id、revision、restore_id | 復元した values、新 revision |
| `phaz6_audition` | target_id、revision、note、velocity、duration_ms | 単音を再生しノートオフを送る |
| `phaz6_save_preset` | target_id、revision、output_path | 保存した .bwpreset の path |

対象は拡張側で、開いているプロジェクトとトラック・デバイスの実体に結び付けた一時ハンドルで管理する。現行のチェーン一覧は名前と位置だけなので、専用実装では同じドキュメント内で対象オブジェクトを照合し、外部プラグイン種別、PHAZ6 の CLAP ID または VST3 クラス ID、86項目の対応を確認する。Bitwig でプリセット名がデバイス名として表示されるため、製品の判定には表示名を使わない。実体の同一性を確認できない場合は読み取りだけにする。デバイス移動、差し替え、プロジェクト変更、拡張再起動でハンドルを失効させる。

revision は読み取り時の全公開パス・名前・正規化値に対応する一時 ID。変更計画は5分間有効で単回使用。各履歴は最大128件。過去の応答が不明な場合は同じ plan_id の処理結果を照会し、二重適用しない。変更履歴はセッション内に限定し、保存が必要ならユーザーの指示で別名のプリセットにする。

### 例　ALGO 05 で打鍵の瞬間を明るくする

[FM LAB の接続判定](../source/ui/FmLab.h) と同じ規則で [32種類の接続](../source/msfa/fm_core.cc) を読み、途中バスへの加算をキャリアと取り違えない。ビルド時にこの表から接続情報を出力し、拡張側で読む。ALGO 05 は OP2→1、OP4→3、OP6→5。OP1、2 が有効で、OP2 の L1 が高く L2 が低い場合の例を示す。

```json
{
  "target_id": "current-instance",
  "revision": "r17",
  "changes": [
    {"key":"op2.level", "from":64, "to":70},
    {"key":"op2.rate2", "from":52, "to":62}
  ]
}
```

OP2 の変調を深くし、L2 へ早く移動させる。キャリアの LEVEL とマスター音量には触れない。聴感音量や余韻も変わり得るので、試聴で確認する。全キャリアの ALGO 32 なら同じ提案を適用しない。ユーザーが音作りの提案だけを求めた場合は plan までにとどめる。

## 書き込みと復元

1. 対象、revision、全キー、現在値、操作範囲を再確認する。再生・録音・Arranger または Launcher のオートメーション書き込みが有効な場合、対象に Arranger のオートメーション点がある場合は書き込まない。Launcher クリップ内の個別の変調は検査しない。ライブ演奏中の大量変更は初版の対象外。
2. 対象キーの変更前値を記録する。拡張内で照合と設定を同じドキュメント処理にまとめる。現行ツールを順に呼ぶだけでは原子性はない。アルゴリズム変更を伴う場合は変更後の接続で計画し、明示的な指定なしに構造を変更しない。
3. ホストの応答待ちはドキュメント処理の外で行い、変更後に別の読み取りで検証する。全件一致のみ verified とする。部分失敗時は適用済みのうち現在値が今回の書き込み値と一致する項目だけを逆順に戻し、再照合する。対象が失効した場合は書かない。
4. revert も同じ競合検査を行う。ユーザーの後続編集を上書きしない。復元範囲は記録したパラメーターに限る。SYX バンク、音色名、チューニング、CC マップを含む [完全な状態](../source/parameter/State.cpp) は別扱い。

## 検証と今後の範囲

1. **読み取り**　検証用プロジェクトに同名2台を置く。UI を閉じて各台を識別し、86項目のパスと表示を照合する。不足は未対応として返す。全32アルゴリズムで FM LAB と役割を比較する。
2. **編集と復元**　単一 OP、複数 OP、最小・中央・最大、ON/OFF、負の Detune を確認する。計画後の手動編集、対象交換、途中失敗、切断を再現し、別インスタンスと後続編集が変わらないことを確認する。専用の検証コピーで保存・再読込を確認する。
3. **試聴と保存**　同じ単音・ベロシティ・時間で A/B を比較する。`phaz6_audition` で現在の音色を試聴する。保存依頼時は `phaz6_save_preset` で新規 .bwpreset を作る。プロジェクト保存は別操作。
4. **バンク対応**　Program は現在の32スロットだけを指す。全1,056音色の選択はバンク識別子とスロットの組で扱い、別途ロード経路と復元を検証する。UI のマウス操作、MIDI CC の固定割り当て、VST 内の新規通信ポートには依存しない。

定義の変更後は PHAZ6 直下で `build/testenv/bin/python tests/check_mcp_parameters.py` を実行する。別ホストによる名称・範囲・刻みの検査であり、Bitwig の公開パス確認は別途必要。

### 実機テスト

リポジトリ直下で次を実行する。デフォルトは取得のみ。2行目は検証専用プロジェクトで先頭トラックの先頭デバイスを一時変更し、復元する。別トラックの同名デバイスが変更されないことも検査する。さらに Feedback を2回編集し、先の変更の復元が後の変更を上書きしないことを確認してから、逆順で戻す。プロジェクトは保存しない。

```sh
python3 vst/phaz6/tests/check_bitwig_mcp.py 'New 1' 0 0
python3 vst/phaz6/tests/check_bitwig_mcp.py 'New 1' 0 0 --edit-and-revert --other-track 1
```

VST3 から読み込んだ値と、同じ整数値から再計算した正規化値は浮動小数の精度で異なることがある。復元は読み取った元の正規化値をそのまま書く。実機テストは音色の整数値に加えて全公開パラメーターの正規化値を比較する。

### v0.7 の実機テスト

検証専用の2トラックに PHAZ6 を1台ずつ先頭に置き、トラック名を別々にして試聴元を選択する。次の例はトラック1（0始まり）のデバイスを保存したプリセットで**置き換える**。元のトラック0は編集後に復元する。一時フォルダーに保存し、再読み込み時の正規化値を誤差 0.000001 未満で比較する。86項目の整数値は完全一致を確認し、再読み込みした音色も試聴する。

```sh
python3 vst/phaz6/tests/check_bitwig_preview.py 'New 1' 0 --replace-scratch-track 1
```


### v0.8 の実機テスト

専用プロジェクトで選択済みの PHAZ6 を指定する。既定では全件検索と対象の確認だけを行う。`--select-and-play` で一時編集、バンク境界、先頭・末尾の選択、試聴と復元も検証する。

```sh
python3 vst/phaz6/tests/check_bitwig_factory.py 'New 1' 0 --select-and-play
```


### v0.8.1 連続復元テスト

停止中の検証用プロジェクトで選択中のトラックを指定する。glassbell、Glockensp、TineChimes、Lunar.Bell、Space*bell の順に試聴し、各回で元の編集音色への復元を確認する。最後にテスト用の編集自体も取り消す。

```sh
python3 vst/phaz6/tests/check_bitwig_factory.py 'New 1' 0 --bells
```
