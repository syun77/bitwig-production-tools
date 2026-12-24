# Bitwig MCP で VPS Avenger のパートを操作する

Avenger のソロ、ミュート、有効／無効を求められたら、GUI を開かずに `avenger.py` を使う。Python 3 と、ローカルで稼働中の Bitwig MCP が必要。対象のプロジェクト名、アレンジャートラック番号、メインチェーンのデバイス番号を MCP で照合する。トラックとデバイスの番号は 0 起点。

リポジトリのルートで、以下の例のプロジェクト名と番号を実際の対象に置き換える。

```bash
avenger() {
  python3 bitwig-mcp/tools/avenger.py --project '検証用プロジェクト' --track 0 --device 0 "$@"
}

avenger status
avenger solo drum ./drum-solo.json
avenger restore ./drum-solo.json
avenger mute osc ./osc-mute.json
avenger restore ./osc-mute.json
avenger disable arp1 ./arp1-disable.json
avenger restore ./arp1-disable.json
```

| コマンド | 対象 | 動作 |
| --- | --- | --- |
| `status` | 指定した Avenger | セクション音量とシーケンサーの有効状態を取得 |
| `solo <part> <record>` | `osc`、`drum` | 反対側のセクション音量を 0 にする |
| `mute <part> <record>` | `osc`、`drum` | 指定したセクション音量を 0 にする |
| `enable <part> <record>`、`disable <part> <record>` | `arp1`〜`arp8`、`drumsq` | シーケンサーの有効状態を切り替える |
| `restore <record>` | 記録した変更 | 同じプロジェクト・位置で元の値に戻す |

変更前に新規 JSON ファイルへ元の値を書き、設定後に独立した読み取りで確認する。変更がない場合は記録を作らない。ミュート解除とソロ解除にはその操作の記録を使う。ソロ対象の音量が 0 の場合は、復元してからソロにする。録音やプロジェクト保存が必要な場合は別途 MCP で実行する。

「ARP をソロ」は、ARP が鳴るようルーティングされたプリセットで `solo osc` を使う。この操作は Avenger の OSC セクション全体を対象とする。個々の ARP の音声分離と Avenger 内部の Solo／Mute は公開パラメーターの一覧に見当たらない。`disable arp1` で ARP を止めても、OSC へルーティングされた入力ノートは発音し得る。再生時にオートメーションがあるパラメーターでは、その値が適用される。

Avenger 2.5.3 VST3 の検証用コピーで、両セクションのソロ、OSC ミュート、ARP1 の無効化／有効化、DrumSQ の有効化／復元を値の読み戻しで確認済み。

## ドラムのワンショット書き出し

ドラムキットを読み込み済みで、対象スロットの MIDI ノート番号とチャンネルが分かる Avenger を使う。書き出し対象は Avenger だけを載せた1本の楽器トラックとする。再生を停止し、既存クリップや残響のない拍範囲を選ぶ。

```bash
avenger render-hit ./kick.wav --note 36 --velocity 110 --channel 1 --start-beat 320
```

`--note 36` は指定方法の例。Avenger のキックのスロット名やピッチクラスだけで MIDI ノート番号を決めない。コマンドは必要に応じて OSC Volume と DrumSQ Enabled を 0 にし、0.25拍の余白のあとに MIDI ノートを1回だけ置く。既定の書き出し範囲は4拍。長い音は `--length-beats` で延長できる。音量や有効化のオートメーションがある範囲では、OSC と DrumSQ が 0、DRM Volume が一定で正であることを確認する。

MCP からレンダーし、一時クリップを削除して一時変更を戻す。ピークが約 −90 dBFS 未満、またはフルスケールに達する場合は WAV を出力先に残さない。Avenger 2.5.3 VST3 の既存検証用インスタンスでは、DrumSQ を無効にしてチャンネル1の MIDI 0〜127 を試した結果、全サンプルが無音だった。ワンショットコマンドの無音拒否と一時クリップ削除は実機で確認済み。実キックの出力はキットが発音するインスタンスで要検証。

## ワンショットを Drum Machine に一括登録する

Bitwig で空の Drum Machine を対象にし、番号付き WAV のフォルダーを指定する。例えば `01 BD.wav` は開始ノート、`02 RS.wav` はその次のノートに配置する。`--preview` で割り当てと使用済みパッドを確認し、実行時は `--preview` を外す。

```bash
python3 -B bitwig-mcp/tools/drum-kit-import.py '/path/to/HardStyle X VOL 0.5' \
  --project 'HardStyle X Drum Kit Test' --track 0 --device 0 --start-note 0 --preview
```

実行時は対象パッドがすべて空いていることを確認し、1件ずつ WAV をロードしてパッド名とデバイスの反映を読み戻す。途中で停止した場合は、エラーに表示された確認済みパッドと停止したパッドの状態を先に照合する。
