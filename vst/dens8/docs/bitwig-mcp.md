# DENS8 v0.7 の音色編集・試聴・復元

リポジトリ直下で、開いているプロジェクト名と0始まりのアレンジャートラック番号、メインチェーンのデバイス番号を指定する。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call dens8_inspect '{"project_name":"New 2","track_index":0,"device_index":0}'
```

DENS8 の CLAP ID または VST3 クラス ID で照合する。CLAP 版では `plugin_id` が `clap:audio.phaz6.dens8` になる。デバイスの表示名を変えても検出できる。取得時に音色は変わらない。返された target_id と revision を次の操作で使う。対象プロジェクトやクラスが異なると失敗する。

| values のキー | display_value の単位 |
|---|---|
| Osc2Detune | cents |
| Dens8Edge（v0.7以降） | % |
| FilterCutoff | Hz |
| FilterResonance、FilterEnvAmount | % |
| FilterEnvAttack、FilterEnvDecay、FilterEnvRelease | ms |
| AmpEnvAttack、AmpEnvDecay、AmpEnvRelease | ms |
| FilterEnvSustain、AmpEnvSustain | % |

各項目には Bitwig の公開名 name、パラメーターパス path、0〜1 の normalized、換算した数値 display_value と unit がある。画面の kHz や秒は Hz や ms に統一する。非公開、名前が重複、値が範囲外の項目は values から除き unsupported に列挙する。読み込み直後に不足した場合はロード完了後に再取得する。既定では13項目（旧版は12項目）が揃えば editable は true になる。実際の書き込みには停止状態と自動化の確認も必要。

## マクロのノブ位置を含める

更新済みの Bitwig MCP と DENS8 v0.5 以降で利用できる。表示切替と経路取得には v0.6.3 以降の本体とホスト側のパラメーター公開が必要。CLAP 版では Bitwig で表示3モードの切替と32枠の経路取得を確認済み。

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call dens8_inspect '{"project_name":"New 2","track_index":0,"device_index":0,"include_macros":true}'
```

values は従来の12項目に v0.7 で Dens8Edge を追加。edge_available が true なら changes に `{"key":"Dens8Edge","from":0,"to":0.4}` などを渡せる。from は実際の取得値を使う。macros.M1〜M4 の normalized がノブ位置（0〜1）、display_value が百分率。macros_available と editable がともに true のときだけ、同じ target_id と revision で基準値とノブをまとめて計画できる。たとえば M1 が0なら changes に `{"key":"M1","from":0,"to":0.5}` を加える。取得時の指定を省いた場合は M1〜M4 の計画を拒否する。旧音色や未割り当てのノブでは位置を変えても音が変わらないことがある。

## v0.6.2　診断と対象固定

`plugin_status` に同じ project_name、track_index、device_index を指定すると、エンジン、書き込み制限、プラグインID、パラメーターの有無を確認できる。GUI の操作権限は別途確認する。単一項目を変更する場合は parameter に対象パスも渡し、返された target_id と正確な value を `plugin_set_checked` の target_id と from に使う。ID は5分間、1回限り。対象や値が変わったら再取得する。以下の製品別ツールでは `dens8_inspect` の ID を使う。

## v0.6.3　画面切替とマクロ経路

```sh
python3 bitwig-mcp/tools/bitwig-mcp.py call dens8_get_view '{"target_id":"取得したID"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call dens8_set_view '{"target_id":"取得したID","view":"analog_lab"}'
python3 bitwig-mcp/tools/bitwig-mcp.py call dens8_get_routes '{"target_id":"取得したID"}'
```

- view は expert、analog_lab、macros。editor_state はエディター側の状態を示す。preview、editing（深さの確定待ちを含む）の間は切替を拒否する。停止中に切り替え、表示と音色の保持を再照合する。閉じている場合は selected_while_closed を返し、次回開く画面だけを選ぶ。macOS のウィンドウは開閉しない。
- routes は M1〜M4 各8行。slot は1始まり。assigned が true の行に target と符号付き depth（−100〜+100）がある。macro_levels は0〜1。effective_values の base と now は正規化値。例として BASE 0.35 に M1 0.50、深さ +40 が加わると NOW は0.55。全寄与を合算してから0〜1に収める。NOW は平滑化後の目標値で、瞬間的な音声測定値ではない。
- include_macros=true の inspect でも経路を返す。旧版や項目の欠落・重複・不正時は routes_available=false とし、ノブ名から推測しない。経路は読み取り専用。画面変更は revision 判定から除き、公開された経路が変わった場合は古い計画の適用や復元を止める。経路通知は15 Hzなので、編集直後は読み直して実画面と照合する。
- [共通チェック](../../../bitwig-mcp/README.md#外部プラグインの診断と検証) で表示状態と割り当て済みの行を確認できる。

### 4ノブの動作確認

Bitwig 再起動後、停止中の検証専用トラックに DENS8 を置いて選択する。下の例では New 2 の先頭トラック、先頭デバイスを使う。1行目は読み取りのみ。2行目は4ノブを一時変更して前後の音を鳴らし、全公開値を比較して元に戻す。経路の有無は LAB の MACROS で別途確認する。

```sh
python3 bitwig-mcp/tools/check_synth.py dens8 "New 2" 0
python3 bitwig-mcp/tools/check_synth.py dens8 "New 2" 0 --round-trip --audition
```

ready が true で、applied と restored の added、missing、changed がすべて空なら公開値の検証は成功。試聴用の音が出ない場合も復元を試みる。途中でプロジェクトや選択が変わると書き込みを停止するため、元の対象を照合してから記録された change_id で復元する。

## 余韻だけ短くして比較する

1. 再生・録音とオートメーション書き込みを止め、エンジンを有効にする。対象トラックを選択し、dens8_inspect で取得する。
2. dens8_plan に下のように渡す。from は取得した values.AmpEnvRelease.normalized と置き換える。to も0〜1の正規化値。既定は1回に1〜13項目。マクロを含める場合は最大17項目。changes の from_display と to_display はこの例では ms。計画だけでは書き込まない。
3. dens8_audition に取得時の target_id、revision と note=60、velocity=80、duration_ms=600 を渡して元の音を聴く。
4. dens8_apply に plan_id を渡し、status が verified であることを確かめる。試聴には返された新しい revision と target_id を使う。復元用に change_id を保持する。
5. dens8_revert に change_id を渡す。複数回の編集は新しい順に戻す。復元後は再取得する。

```json
{
  "target_id": "<target_id>",
  "revision": "<revision>",
  "changes": [{"key": "AmpEnvRelease", "from": 0.40643998980522156, "to": 0.26419}]
}
```

計画の期限は5分。履歴は音源別、種類ごとに直近128件までで、MCP再起動後は使えない。通信断で適用結果が不明なときは同じ plan_id で再照会する。適用中の失敗では送信した項目だけを逆順に戻す。rolled_back は復元済み。rollback_incomplete または incomplete の場合は conflicts、unrestored、error を確認する。手動で変更された項目は上書きしない。

試聴は有効なトラックの既存経路で行う。note_off_sent は停止要求の送信完了を示す。リリースの余韻は残る。対象トラックが選択中なら track_meter_peak も返る。

## 実機試験

MCP 拡張の更新後は `python3 bitwig-mcp/tools/bitwig-mcp.py list` に dens8_get_view、dens8_set_view、dens8_get_routes、dens8_inspect、dens8_plan、dens8_apply、dens8_audition、dens8_revert があるか確認する。旧版が動いていればプロジェクトを保全して Bitwig を再起動する。DENS8 を読み込み、オートメーションなどで値が変動しない状態で次を実行する。

```sh
python3 vst/dens8/scripts/check_bitwig_inspect.py 'New 2' 0 --device 0
```

全基準値を plugin_parameters のパス・正規化値・ホスト表示と照合し、実行前後の全公開値の一致を確認する。音色や再生状態を変更しない。

検証用の選択トラックで次を実行すると、元音と変更音を1回ずつ鳴らす。AmpEnvRelease のみを変更し、同じ計画の再送、復元、全公開値の一致を検査する。試験中は値を手動操作しない。

```sh
python3 vst/dens8/scripts/check_bitwig_edits.py 'New 1' 0 --play-and-revert
```
